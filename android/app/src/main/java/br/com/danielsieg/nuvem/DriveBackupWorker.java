package br.com.danielsieg.nuvem;

import android.Manifest;
import android.content.ContentValues;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Tasks;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/** Periodic, idempotent Drive backup. OAuth tokens are memory-only and provided by Play Services. */
public final class DriveBackupWorker extends Worker {
    private static final String DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file";
    // Leave margin under WorkManager's 10-minute limit; each photo can need a
    // Drive lookup, session creation, and transfer, each with a 60-second timeout.
    private static final int MAX_PER_RUN = 2;
    private static final String CONTINUATION_WORK = "camera-photo-backup-continuation";
    // All WorkManager workers use the app process (no custom android:process is configured).
    // This lock closes the periodic-vs-manual check/upload race in that process.
    private static final ReentrantLock RUN_LOCK = new ReentrantLock();

    public DriveBackupWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override public Result doWork() {
        if (!RUN_LOCK.tryLock()) return Result.retry();
        try { return doWorkLocked(); }
        finally { RUN_LOCK.unlock(); }
    }

    private Result doWorkLocked() {
        Context context = getApplicationContext();
        SharedPreferences prefs = BackupPrefs.get(context);
        if (!prefs.getBoolean(BackupPrefs.ENABLED, false)) return Result.success();
        if (!hasFullPhotoPermission(context)) {
            saveStatus(prefs, "Acesso completo às fotos necessário; abra o app para revisar.", 0);
            return Result.success();
        }
        if (prefs.getBoolean(BackupPrefs.WIFI_ONLY, true) && !isWifiConnected(context)) {
            saveStatus(prefs, "Aguardando Wi-Fi para enviar fotos.", 0);
            return Result.retry();
        }

        String token = null;
        try {
            saveStatus(prefs, "Verificando fotos novas da câmera…", 0);
            AuthorizationRequest request = AuthorizationRequest.builder()
                    .setRequestedScopes(Collections.singletonList(new Scope(DRIVE_FILE_SCOPE)))
                    .build();
            AuthorizationResult auth = Tasks.await(
                    Identity.getAuthorizationClient(context).authorize(request), 45, TimeUnit.SECONDS);
            if (auth.hasResolution()) {
                saveStatus(prefs, "Autorização do Drive pendente: abra o app e toque em Autorizar / reconectar Google Drive.", 0);
                return Result.success();
            }
            if (auth.getAccessToken() == null) {
                saveStatus(prefs, "Nenhum acesso ao Drive foi concedido; abra o app e autorize ou reconecte.", 0);
                return Result.success();
            }
            token = auth.getAccessToken(); // Do not persist or log OAuth tokens.

            long enabledAt = prefs.getLong(BackupPrefs.STARTED_AT, System.currentTimeMillis());
            List<CameraPhotoScanner.Photo> photos = CameraPhotoScanner.findNewCameraPhotos(context, enabledAt);
            if (photos.isEmpty()) {
                saveStatus(prefs, "Em dia: nenhuma foto nova da câmera para enviar.", 0);
                return Result.success();
            }

            DriveApiClient drive = new DriveApiClient(token);
            String folderId = prefs.getString(BackupPrefs.FOLDER_ID, null);
            if (folderId == null) {
                folderId = drive.findOrCreateFolder();
                prefs.edit().putString(BackupPrefs.FOLDER_ID, folderId).apply();
            }

            Set<String> uploaded = new HashSet<>(prefs.getStringSet(BackupPrefs.UPLOADED, Collections.emptySet()));
            int uploadedThisRun = 0;
            int eligible = 0;
            boolean hasMore = false;
            ContentResolver resolver = context.getContentResolver();
            for (CameraPhotoScanner.Photo photo : photos) {
                if (isStopped()) return Result.retry();
                if (uploaded.contains(photo.key)) continue;
                if (eligible >= MAX_PER_RUN) {
                    hasMore = MediaCandidatePolicy.shouldContinueBatch(eligible, MAX_PER_RUN, true);
                    break;
                }
                eligible++;
                String remoteName = "nuvem_" + photo.key + "_" + CameraPhotoScanner.safeName(photo.name);
                if (!drive.exists(remoteName, folderId)) {
                    try (InputStream source = resolver.openInputStream(photo.uri)) {
                        if (source == null) throw new IOException("Não foi possível ler uma foto da câmera.");
                        drive.upload(source, photo.sizeBytes, photo.mimeType, remoteName, folderId);
                    }
                }
                uploaded.add(photo.key);
                prefs.edit().putStringSet(BackupPrefs.UPLOADED, new HashSet<>(uploaded)).apply();
                uploadedThisRun++;
                saveStatus(prefs, "Enviando fotos novas da câmera…", uploadedThisRun);
            }
            if (hasMore) {
                enqueueContinuation(context, prefs);
                saveStatus(prefs, "Lote de " + uploadedThisRun + " foto(s) concluído; continuando o backup pendente.", uploadedThisRun);
            } else {
                saveStatus(prefs, uploadedThisRun == 0
                        ? "Em dia: fotos novas já estavam no Drive."
                        : "Concluído: " + uploadedThisRun + " foto(s) nova(s) enviada(s).", uploadedThisRun);
            }
            return Result.success();
        } catch (DriveApiException e) {
            if (e.code == 401 && token != null) {
                try {
                    Tasks.await(Identity.getAuthorizationClient(context).clearToken(
                            ClearTokenRequest.builder().setToken(token).build()), 20, TimeUnit.SECONDS);
                } catch (Exception ignored) { /* token is never exposed in status or logs */ }
                saveStatus(prefs, "A autorização expirou; abra o app para reconectar o Drive.", 0);
                return Result.success();
            }
            if (e.code == 403 && DriveErrorPolicy.isRateLimitReason(e.reason)) {
                saveStatus(prefs, "Limite temporário de solicitações do Drive; nova tentativa agendada.", 0);
                return Result.retry();
            }
            if (e.code == 403 && DriveErrorPolicy.isQuotaReason(e.reason)) {
                saveStatus(prefs, "Cota ou armazenamento do Google Drive atingido; libere espaço ou aguarde o limite.", 0);
                return Result.failure();
            }
            if (e.code == 403) {
                saveStatus(prefs, "Acesso ao Google Drive negado; abra o app e confira a autorização.", 0);
                return Result.failure();
            }
            if (e.code == 404) {
                prefs.edit().remove(BackupPrefs.FOLDER_ID).apply();
                saveStatus(prefs, "A pasta de backup não foi encontrada (talvez removida); tentando recriá-la.", 0);
                return Result.retry();
            }
            if (DriveErrorPolicy.isRetryableHttpCode(e.code)) {
                saveStatus(prefs, "Drive temporariamente indisponível; nova tentativa agendada.", 0);
                return Result.retry();
            }
            saveStatus(prefs, "Falha no Drive (HTTP " + e.code + "); toque em Sincronizar para tentar novamente.", 0);
            return Result.failure();
        } catch (SecurityException e) {
            saveStatus(prefs, "Permissão de fotos ausente; abra o app para revisar.", 0);
            return Result.success();
        } catch (ApiException | ExecutionException e) {
            saveStatus(prefs, "Não foi possível obter autorização do Google; abra o app para reconectar.", 0);
            return Result.success();
        } catch (TimeoutException e) {
            saveStatus(prefs, "Google demorou a responder; nova tentativa agendada.", 0);
            return Result.retry();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.retry();
        } catch (IOException e) {
            saveStatus(prefs, "Falha de rede ou leitura da foto; nova tentativa agendada.", 0);
            return Result.retry();
        } catch (Exception e) {
            saveStatus(prefs, "Falha inesperada; abra o app para verificar.", 0);
            return Result.retry();
        }
    }

    private static void enqueueContinuation(Context context, SharedPreferences prefs) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(prefs.getBoolean(BackupPrefs.WIFI_ONLY, true)
                        ? NetworkType.UNMETERED : NetworkType.CONNECTED).build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(DriveBackupWorker.class)
                .setConstraints(constraints).build();
        WorkManager.getInstance(context).enqueueUniqueWork(
                CONTINUATION_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    private static void saveStatus(SharedPreferences prefs, String status, int count) {
        prefs.edit().putString(BackupPrefs.STATUS, status)
                .putLong(BackupPrefs.LAST_RUN, System.currentTimeMillis())
                .putInt(BackupPrefs.LAST_COUNT, count).apply();
    }

    private static boolean hasFullPhotoPermission(Context context) {
        String permission = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean isWifiConnected(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network network = manager.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }


}
