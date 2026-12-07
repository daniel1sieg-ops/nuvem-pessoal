package br.com.danielsieg.nuvem;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import androidx.work.*;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.common.api.ApiException;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class MainActivity extends Activity {
    private static final int MEDIA=700, GOOGLE=701;
    private static final String PERIODIC="camera-photo-backup-periodic", NOW="camera-photo-backup-now";
    private static final String SCOPE="https://www.googleapis.com/auth/drive.file";
    private SharedPreferences prefs;
    private TextView status;
    private CheckBox wifi;
    private Button toggle;
    private boolean pendingEnable;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=BackupPrefs.get(this);
        pendingEnable=state!=null && state.getBoolean("pending");
        LinearLayout page=new LinearLayout(this); page.setPadding(32,32,32,32);
        page.setGravity(Gravity.CENTER_VERTICAL); page.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(this); title.setText("Backup de fotos e vídeos"); title.setTextSize(24); page.addView(title);
        TextView note=new TextView(this);
        note.setText("Faz backup das fotos e dos vídeos antigos e novos encontrados em todas as pastas acessíveis do MediaStore, inclusive screenshots e mídias baixadas. No Android 13 ou mais recente, permita Fotos e vídeos; acesso parcial do Android 14 não basta para um backup completo. Os arquivos originais não são alterados nem apagados. Os arquivos enviados mantêm seus metadados, que podem incluir localização.");
        note.setTextSize(15); page.addView(note);
        wifi=new CheckBox(this); wifi.setText("Enviar somente no Wi-Fi"); wifi.setChecked(prefs.getBoolean(BackupPrefs.WIFI_ONLY,true)); page.addView(wifi);
        wifi.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean(BackupPrefs.WIFI_ONLY,on).apply(); if(active()) schedule(true); refresh();});
        toggle=new Button(this); toggle.setOnClickListener(v->{if(active()) disable(); else askMedia();}); page.addView(toggle);
        Button sync=new Button(this); sync.setText("Sincronizar agora"); sync.setOnClickListener(v->{
            if(!active()) { toast("Ative o backup primeiro."); return; }
            if(!hasFullMedia()) { askMedia(); return; } schedule(false); toast("Sincronização agendada.");
        }); page.addView(sync);
        Button reconnect=new Button(this); reconnect.setText("Autorizar / reconectar Google Drive");
        reconnect.setOnClickListener(v->{pendingEnable=false; if(hasFullMedia()) authorize(false); else askMedia();}); page.addView(reconnect);
        status=new TextView(this); status.setTextSize(15); page.addView(status);
        TextView privacy=new TextView(this); privacy.setTextSize(12);
        privacy.setText("O app não guarda tokens: Google Play Services fornece acesso temporário em memória. O acesso do Drive continua limitado ao escopo drive.file. Desativar cancela novos envios; o backup nunca apaga os originais."); page.addView(privacy);
        setContentView(page); refresh();
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("pending",pendingEnable);super.onSaveInstanceState(out);}
    @Override protected void onResume(){super.onResume();refresh();}
    private boolean active(){return prefs.getBoolean(BackupPrefs.ENABLED,false);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private boolean hasFullMedia(){
        if(Build.VERSION.SDK_INT>=33) return MediaCandidatePolicy.hasFullMediaAccess(
                checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)==PackageManager.PERMISSION_GRANTED,
                checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)==PackageManager.PERMISSION_GRANTED);
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;
    }
    private String[] mediaPermissions(){
        if(Build.VERSION.SDK_INT>=34) return new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED};
        if(Build.VERSION.SDK_INT>=33) return new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VIDEO};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }
    private void askMedia(){
        pendingEnable=true;
        if(hasFullMedia()){authorize(true);return;}
        requestPermissions(mediaPermissions(),MEDIA);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(code,permissions,grants);if(code!=MEDIA)return;
        if(hasFullMedia()) authorize(pendingEnable);
        else {pendingEnable=false;toast("Para incluir todo o acervo, permita acesso completo a fotos e vídeos; seleção parcial não inclui todas as pastas.");refresh();}
    }
    private void authorize(boolean enabling){
        pendingEnable=enabling;
        AuthorizationRequest req=AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(SCOPE))).build();
        Identity.getAuthorizationClient(this).authorize(req).addOnSuccessListener(r->authResult(r,enabling))
                .addOnFailureListener(e->{pendingEnable=false;toast("Falha ao abrir autorização Google.");refresh();});
    }
    private void authResult(AuthorizationResult r,boolean enabling){
        if(r.hasResolution()){try{startIntentSenderForResult(r.getPendingIntent().getIntentSender(),GOOGLE,null,0,0,0);}
            catch(Exception e){pendingEnable=false;toast("Não foi possível iniciar autorização Google.");}return;}
        if(r.getAccessToken()==null){pendingEnable=false;toast("Acesso ao Drive não concedido.");return;} authorized(enabling);
    }
    @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);if(code!=GOOGLE)return;
        try{AuthorizationResult r=Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data);
            if(r.getAccessToken()==null)throw new IllegalStateException(); authorized(pendingEnable);
        }catch(ApiException|RuntimeException e){pendingEnable=false;toast("Autorização não concluída; backup inalterado.");refresh();}
    }
    private void authorized(boolean enabling){
        if(enabling&&!active()) prefs.edit().putLong(BackupPrefs.STARTED_AT,System.currentTimeMillis()).putBoolean(BackupPrefs.ENABLED,true)
                .putString(BackupPrefs.STATUS,"Ativado; verificando fotos e vídeos existentes e novos.").apply();
        else if(active()) prefs.edit().putString(BackupPrefs.STATUS,"Google Drive autorizado; backup ativo.").apply();
        pendingEnable=false;schedule(true);refresh();toast("Pronto. Backup de fotos e vídeos agendado.");
    }
    private void disable(){prefs.edit().putBoolean(BackupPrefs.ENABLED,false).putString(BackupPrefs.STATUS,"Backup desativado; arquivos originais preservados.").apply();
        WorkManager w=WorkManager.getInstance(this);w.cancelUniqueWork(PERIODIC);w.cancelUniqueWork(NOW);w.cancelUniqueWork("camera-photo-backup-continuation");refresh();}
    private void schedule(boolean periodicToo){if(!active())return;
        Constraints c=new Constraints.Builder().setRequiredNetworkType(prefs.getBoolean(BackupPrefs.WIFI_ONLY,true)?NetworkType.UNMETERED:NetworkType.CONNECTED).build();
        WorkManager w=WorkManager.getInstance(this);
        if(periodicToo)w.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.UPDATE,
                new PeriodicWorkRequest.Builder(DriveBackupWorker.class,1,TimeUnit.HOURS).setConstraints(c).build());
        w.enqueueUniqueWork(NOW,ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(DriveBackupWorker.class).setConstraints(c).build());
    }
    private void refresh(){if(status==null||prefs==null)return;boolean on=active();toggle.setText(on?"Desativar backup automático":"Ativar backup automático");
        String access=hasFullMedia()?"acesso completo a fotos e vídeos":"permissão completa pendente (seleção parcial não basta)";
        String s="Backup: "+(on?"ATIVO":"DESATIVADO")+"\nAcesso: "+access+"\nRede: "+(wifi.isChecked()?"somente Wi-Fi":"qualquer conexão");
        long start=prefs.getLong(BackupPrefs.STARTED_AT,0),last=prefs.getLong(BackupPrefs.LAST_RUN,0);
        if(start>0)s+="\nAtivado: "+fmt(start);if(last>0)s+="\nÚltima execução: "+fmt(last);
        status.setText(s+"\nEstado: "+prefs.getString(BackupPrefs.STATUS,"Ainda não ativado."));
    }
    private String fmt(long t){return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(t));}
}
