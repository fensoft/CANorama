package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.UUID;
import org.json.JSONObject;

/** Sync settings and a lifecycle-bound pairing request, retained only in RAM. */
final class SyncSettings {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final EditText url,name,token;
    private final Button generate;
    private final TextView state;
    private final AlertDialog dialog;
    private volatile boolean closed;
    private int generation;
    private String candidate="",server="",device="";
    private long deadline;
    private SyncPairing.Pending pending;

    static void show(Activity activity){new SyncSettings(activity).dialog.show();}
    private SyncSettings(Activity activity){
        this.activity=activity;prefs=activity.getSharedPreferences("sync",Activity.MODE_PRIVATE);
        LinearLayout fields=new LinearLayout(activity);fields.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*activity.getResources().getDisplayMetrics().density);fields.setPadding(pad,0,pad,0);
        TextView explanation=new TextView(activity);explanation.setText(I18n.t("Connexion à l’intégration C4 VTS de Home Assistant (HA). Renseignez l’adresse HTTPS de Home Assistant, puis générez un token. Acceptez la demande dans l’application HA. Aucun envoi ne sera autorisé avec ce nouveau token avant acceptation."));fields.addView(explanation);
        String address=prefs.getString("url","");try{address=SyncAddress.serverAddress(address);}catch(IllegalArgumentException ignored){}
        url=entry(fields,I18n.t("Adresse HTTPS du serveur"),address);
        name=entry(fields,I18n.t("Nom de l’appareil"),prefs.getString("device_name",deviceName(activity)));
        generate=new Button(activity);generate.setText(I18n.t("Générer un token et demander l’accès"));fields.addView(generate);generate.setOnClickListener(v->start());
        state=new TextView(activity);state.setText(I18n.t("Les demandes expirent après 10 minutes ; HA conserve seulement les 10 dernières en RAM. Après acceptation, le compte reste enregistré."));fields.addView(state);
        TextView manual=new TextView(activity);manual.setText(I18n.t("Ou utiliser un token existant (configuration manuelle) :"));fields.addView(manual);
        token=entry(fields,I18n.t("Jeton d’accès"),prefs.getString("token",""));token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Intégration Home Assistant")).setView(fields).setNegativeButton(I18n.t("Fermer"),null)
            .setPositiveButton(I18n.t("Enregistrer"),null).create();
        dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->saveManual());
            SyncPairing.Pending retained=SyncPairing.pending();if(retained!=null)resume(retained);
        });
        dialog.setOnDismissListener(d->{closed=true;generation++;candidate="";ui.removeCallbacksAndMessages(null);});
    }
    private EditText entry(LinearLayout fields,String hint,String value){EditText input=new EditText(activity);input.setHint(hint);input.setSingleLine(true);input.setText(value);fields.addView(input);return input;}
    private static String deviceName(Activity activity){
        try{String value=Settings.Global.getString(activity.getContentResolver(),"device_name");if(value!=null&&!value.trim().isEmpty())return value;}catch(Exception ignored){}
        return Build.MANUFACTURER+" "+Build.MODEL;
    }
    private void saveManual(){
        if(!candidate.isEmpty()){Toast.makeText(activity,I18n.t("Attendez l’acceptation ou fermez cette fenêtre pour annuler la demande locale."),Toast.LENGTH_LONG).show();return;}
        try{String address=SyncAddress.serverAddress(url.getText().toString());prefs.edit().putString("url",address).putString("token",token.getText().toString().trim()).putString("device_name",name.getText().toString().trim()).apply();DbcUploadSync.request(activity);dialog.dismiss();}
        catch(IllegalArgumentException error){url.setError(I18n.t("Une adresse HTTPS valide est requise"));}
    }
    private void start(){
        if(closed||!candidate.isEmpty())return;
        try{server=SyncAddress.serverAddress(url.getText().toString());if(server.isEmpty())throw new IllegalArgumentException();}
        catch(IllegalArgumentException error){url.setError(I18n.t("Une adresse HTTPS valide est requise"));return;}
        String label=name.getText().toString().trim();if(label.isEmpty()||label.length()>256){name.setError(I18n.t("Nom requis (256 caractères maximum)"));return;}
        device=prefs.getString("device","");if(device.isEmpty()){
            device=UUID.randomUUID().toString();
            // Stable installation identity is not a request/token. Keep it even
            // when the process loses its volatile inbox, avoiding duplicate accounts.
            if(!prefs.edit().putString("device",device).commit()){state.setText(I18n.t("Impossible d’enregistrer l’identifiant de cet appareil."));return;}
        }
        JSONObject info=new JSONObject();
        try{String version=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
            info.put("device_id",device).put("device_name",label).put("manufacturer",Build.MANUFACTURER).put("model",Build.MODEL)
                .put("android_version",Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")").put("app_version",version);
        }catch(Exception error){finish("Informations d’appareil indisponibles.");return;}
        resume(SyncPairing.begin(server,device,info,android.os.SystemClock.elapsedRealtime()));
    }
    private void resume(SyncPairing.Pending retained){
        pending=retained;candidate=retained.token;server=retained.server;device=retained.device;deadline=retained.deadline;generation++;
        url.setText(server);name.setText(retained.info.optString("device_name"));
        url.setEnabled(false);name.setEnabled(false);token.setEnabled(false);generate.setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        state.setText(I18n.t("Demande en cours. Acceptez-la dans HA. Vous pouvez fermer cette fenêtre et la rouvrir pour reprendre l’attente."));
        exchange(generation,retained.info,!retained.submitted);
    }
    private void exchange(int operation,JSONObject info,boolean submit){
        final String requestToken=candidate,requestServer=server,requestDevice=device;
        final SyncPairing.Pending requestPending=pending;
        new Thread(()->{
            try{
                JSONObject response=SyncPairing.send(requestServer,requestToken,info,submit);
                String status=SyncPairing.validate(response,requestDevice);
                requestPending.submitted=true;
                ui.post(()->{if(!active(operation))return;
                    if(status.equals("accepted")){
                        if(!prefs.edit().putString("url",requestServer).putString("token",requestToken).putString("device",requestDevice).putString("device_name",name.getText().toString().trim()).commit()){
                            waitAgain(operation,info,"Compte accepté. Enregistrement local indisponible ; nouvelle tentative…");return;
                        }
                        token.setText(requestToken);finish("Accès accepté ! Le compte et le token sont enregistrés. La synchronisation peut démarrer.");DbcUploadSync.request(activity);
                    }else if(status.equals("rejected"))finish("Demande refusée dans HA. Le token n’a pas été enregistré.");
                    else waitAgain(operation,info,"En attente d’acceptation dans HA… Ouvrez l’application HA et cliquez sur Accepter.");
                });
            }catch(Exception error){ui.post(()->{if(!active(operation))return;
                if(error instanceof SyncPairing.Failure&&!SyncPairing.retryable(((SyncPairing.Failure)error).status)){finish(error.getMessage());return;}
                // Retry the same candidate: a lost response must not create another request.
                waitAgain(operation,info,"Connexion en attente. Nouvelle tentative automatique…",submit);
            });}
        },"c4-pairing").start();
    }
    private boolean active(int operation){return !closed&&!activity.isFinishing()&&!activity.isDestroyed()&&operation==generation;}
    private void waitAgain(int operation,JSONObject info,String message){waitAgain(operation,info,message,false);}
    private void waitAgain(int operation,JSONObject info,String message,boolean submit){
        if(android.os.SystemClock.elapsedRealtime()>=deadline){finish("Demande expirée. Générez un nouveau token pour réessayer.");return;}
        state.setText(I18n.message(message));ui.postDelayed(()->{if(active(operation))exchange(operation,info,submit);},3000);
    }
    private void finish(String message){
        SyncPairing.clear(pending);pending=null;
        candidate="";state.setText(I18n.message(message));generate.setEnabled(true);url.setEnabled(true);name.setEnabled(true);token.setEnabled(true);
        if(dialog.isShowing())dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
    }
}
