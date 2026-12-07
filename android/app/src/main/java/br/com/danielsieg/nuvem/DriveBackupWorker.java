package br.com.danielsieg.nuvem;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/** Resumable, paged backup of all MediaStore images and videos visible to the app. */
public final class DriveBackupWorker extends Worker {
    private static final String DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file";
    private static final int MAX_UPLOADS_PER_RUN = 2;
    private static final String CONTINUATION_WORK = "camera-photo-backup-continuation";
    private static final ReentrantLock RUN_LOCK = new ReentrantLock();

    public DriveBackupWorker(@NonNull Context context, @NonNull WorkerParameters params) { super(context, params); }

    @NonNull @Override public Result doWork() {
        if (!RUN_LOCK.tryLock()) return Result.retry();
        try { return doWorkLocked(); } finally { RUN_LOCK.unlock(); }
    }

    private Result doWorkLocked() {
        Context context = getApplicationContext();
        SharedPreferences prefs = BackupPrefs.get(context);
        if (!prefs.getBoolean(BackupPrefs.ENABLED, false)) return Result.success();
        if (!hasFullMediaPermission(context)) {
            saveStatus(prefs, "Acesso completo a fotos e vídeos necessário; acesso parcial não cobre todo o backup. Abra o app e permita ambos.", 0);
            return Result.success();
        }
        if (prefs.getBoolean(BackupPrefs.WIFI_ONLY, true) && !isWifiConnected(context)) {
            saveStatus(prefs, "Aguardando Wi-Fi para enviar fotos e vídeos.", 0);
            return Result.retry();
        }

        String token = null;
        try {
            saveStatus(prefs, "Verificando fotos e vídeos do dispositivo…", 0);
            AuthorizationRequest request = AuthorizationRequest.builder()
                    .setRequestedScopes(Collections.singletonList(new Scope(DRIVE_FILE_SCOPE))).build();
            AuthorizationResult auth = Tasks.await(Identity.getAuthorizationClient(context).authorize(request), 45, TimeUnit.SECONDS);
            if (auth.hasResolution()) {
                saveStatus(prefs, "Autorização do Drive pendente: abra o app e toque em Autorizar / reconectar Google Drive.", 0);
                return Result.success();
            }
            if (auth.getAccessToken() == null) {
                saveStatus(prefs, "Nenhum acesso ao Drive foi concedido; abra o app e autorize ou reconecte.", 0);
                return Result.success();
            }
            token = auth.getAccessToken(); // Memory only; never persist or log OAuth tokens.
            DriveApiClient drive = new DriveApiClient(token);
            String folderId = prefs.getString(BackupPrefs.FOLDER_ID, null);
            if (folderId == null) {
                folderId = drive.findOrCreateFolder();
                prefs.edit().putString(BackupPrefs.FOLDER_ID, folderId).commit();
            }

            int uploaded = 0;
            boolean more = false;
            // Reserve an upload slot for each collection on every run; a large photo library
            // must not indefinitely consume the whole batch before videos are examined.
            int perCollectionBudget = MediaCandidatePolicy.perTypeUploadBudget(MAX_UPLOADS_PER_RUN, 2);
            PageResult images = uploadPage(context, prefs, drive, folderId, false, perCollectionBudget);
            uploaded += images.uploaded;
            more |= images.more;
            PageResult videos = uploadPage(context, prefs, drive, folderId, true, perCollectionBudget);
            uploaded += videos.uploaded;
            more |= videos.more;

            if (more) {
                enqueueContinuation(context, prefs);
                saveStatus(prefs, "Lote de " + uploaded + " mídia(s) concluído; continuação agendada.", uploaded);
            } else {
                saveStatus(prefs, uploaded == 0 ? "Em dia: todas as mídias acessíveis já estão no Drive." :
                        "Concluído: " + uploaded + " mídia(s) enviada(s).", uploaded);
            }
            return Result.success();
        } catch (DriveApiException e) {
            if (e.code == 401 && token != null) {
                try { Tasks.await(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()), 20, TimeUnit.SECONDS); }
                catch (Exception ignored) { }
                saveStatus(prefs, "A autorização expirou; abra o app para reconectar o Drive.", 0);
                return Result.success();
            }
            if (e.code == 403 && DriveErrorPolicy.isRateLimitReason(e.reason)) {
                saveStatus(prefs, "Limite temporário de solicitações do Drive; nova tentativa agendada.", 0); return Result.retry();
            }
            if (e.code == 403 && DriveErrorPolicy.isQuotaReason(e.reason)) {
                saveStatus(prefs, "Cota ou armazenamento do Google Drive atingido; libere espaço ou aguarde o limite.", 0); return Result.failure();
            }
            if (e.code == 403) { saveStatus(prefs, "Acesso ao Google Drive negado; abra o app e confira a autorização.", 0); return Result.failure(); }
            if (e.code == 404) {
                prefs.edit().remove(BackupPrefs.FOLDER_ID).commit();
                saveStatus(prefs, "A pasta de backup não foi encontrada; tentando recriá-la.", 0); return Result.retry();
            }
            if (DriveErrorPolicy.isRetryableHttpCode(e.code)) {
                saveStatus(prefs, "Drive temporariamente indisponível; nova tentativa agendada.", 0); return Result.retry();
            }
            saveStatus(prefs, "Falha no Drive (HTTP " + e.code + "); toque em Sincronizar para tentar novamente.", 0); return Result.failure();
        } catch (SecurityException e) {
            saveStatus(prefs, "Permissão de fotos ou vídeos ausente ou parcial; abra o app para revisar.", 0); return Result.success();
        } catch (ApiException | ExecutionException e) {
            saveStatus(prefs, "Não foi possível obter autorização do Google; abra o app para reconectar.", 0); return Result.success();
        } catch (TimeoutException e) {
            saveStatus(prefs, "Google demorou a responder; nova tentativa agendada.", 0); return Result.retry();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); return Result.retry();
        } catch (IOException e) {
            saveStatus(prefs, "Falha de rede ou leitura de mídia; nova tentativa agendada.", 0); return Result.retry();
        } catch (Exception e) {
            saveStatus(prefs, "Falha inesperada; abra o app para verificar.", 0); return Result.retry();
        }
    }

    /** Processes at most one bounded keyset page. Cursor commits after each item, so crashes replay only safely. */
    private PageResult uploadPage(Context context, SharedPreferences prefs, DriveApiClient drive,
                                  String folderId, boolean video, int uploadBudget) throws Exception {
        String dateKey = video ? BackupPrefs.VIDEO_CURSOR_DATE : BackupPrefs.IMAGE_CURSOR_DATE;
        String idKey = video ? BackupPrefs.VIDEO_CURSOR_ID : BackupPrefs.IMAGE_CURSOR_ID;
        long cursorDate = prefs.getLong(dateKey, -1), cursorId = prefs.getLong(idKey, -1);
        CameraPhotoScanner.MediaPage page = CameraPhotoScanner.findPage(context, video, cursorDate, cursorId);
        if (uploadBudget == 0) return new PageResult(0, !page.items.isEmpty() || page.mayHaveMore);
        int uploaded = 0, index = 0;
        ContentResolver resolver = context.getContentResolver();
        for (; index < page.items.size(); index++) {
            if (isStopped()) throw new InterruptedException("Work stopped");
            CameraPhotoScanner.MediaItem item = page.items.get(index);
            if (item.sizeBytes > 0) {
                String remoteName = "nuvem_" + item.key + "_" + CameraPhotoScanner.safeName(item.name);
                boolean alreadyBackedUp = drive.exists(remoteName, folderId);
                if (!alreadyBackedUp && item.legacyKey != null) {
                    String legacyName = "nuvem_" + item.legacyKey + "_" + CameraPhotoScanner.safeName(item.name);
                    alreadyBackedUp = drive.exists(legacyName, folderId);
                }
                if (!alreadyBackedUp) {
                    try (InputStream source = resolver.openInputStream(item.uri)) {
                        if (source == null) throw new IOException("Não foi possível ler uma mídia do MediaStore.");
                        drive.upload(source, item.sizeBytes, item.mimeType, remoteName, folderId);
                    }
                    uploaded++;
                }
            }
            // Stable DATE_ADDED (seconds) + _ID keyset handles timestamp ties; commit only after remote check/upload.
            if (!prefs.edit().putLong(dateKey, item.dateAddedSeconds).putLong(idKey, item.id).commit())
                throw new IOException("Não foi possível salvar o cursor de backup.");
            if (uploaded >= uploadBudget) {
                boolean remainingInPage = index + 1 < page.items.size();
                return new PageResult(uploaded, remainingInPage || page.mayHaveMore);
            }
        }
        if (page.items.size() < CameraPhotoScanner.PAGE_SIZE) {
            if (!prefs.edit().putLong(dateKey, -1).putLong(idKey, -1).commit())
                throw new IOException("Não foi possível reiniciar o cursor de backup.");
            return new PageResult(uploaded, false);
        }
        return new PageResult(uploaded, true);
    }

    private static final class PageResult {
        final int uploaded; final boolean more;
        PageResult(int uploaded, boolean more) { this.uploaded=uploaded; this.more=more; }
    }

    private static void enqueueContinuation(Context context, SharedPreferences prefs) {
        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(
                prefs.getBoolean(BackupPrefs.WIFI_ONLY, true) ? NetworkType.UNMETERED : NetworkType.CONNECTED).build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(DriveBackupWorker.class).setConstraints(constraints).build();
        WorkManager.getInstance(context).enqueueUniqueWork(CONTINUATION_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    private static void saveStatus(SharedPreferences prefs, String status, int count) {
        prefs.edit().putString(BackupPrefs.STATUS, status).putLong(BackupPrefs.LAST_RUN, System.currentTimeMillis())
                .putInt(BackupPrefs.LAST_COUNT, count).apply();
    }

    private static boolean hasFullMediaPermission(Context context) {
        if (Build.VERSION.SDK_INT >= 33) return MediaCandidatePolicy.hasFullMediaAccess(
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED,
                context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED);
        return context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean isWifiConnected(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network network = manager.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }
}
