package com.fensoft.c4;

import android.app.*;
import android.content.Context;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Cloud workflows share the local restore preview; requests never apply a layout on their own. */
final class DashboardCloudUi {
    interface Factory {DashboardCloudClient open(Context context)throws Exception;}
    interface Preview {void show(DashboardBackup.Document document);}
    private interface Work<T> {T run()throws Exception;}
    private interface Success<T> {void accept(T result)throws Exception;}
    private interface Failure {void accept(Exception error);}
    private static final ExecutorService NETWORK=Executors.newFixedThreadPool(2);
    private final Activity a;private final DashboardBackupUi.Host host;private final Factory factory;private final Preview preview;
    DashboardCloudUi(Activity a,DashboardBackupUi.Host host,Factory factory,Preview preview){this.a=a;this.host=host;this.factory=factory;this.preview=preview;}
    void save(DashboardBackup.Document snapshot,Runnable local){
        EditText name=new EditText(a);name.setSingleLine(true);name.setContentDescription(I18n.t("Nom de la sauvegarde cloud"));name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});name.setText(I18n.t("Tableau de bord · ")+new SimpleDateFormat("dd/MM/yyyy HH:mm",I18n.locale()).format(new Date()));name.setSelectAllOnFocus(true);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Sauvegarder dans le cloud")).setMessage(I18n.t("Sur le serveur Home Assistant configuré dans Synchronisation. Le fichier contient uniquement votre sélection, sans jeton d’accès.")).setView(name).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Sauvegarder"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String label=name.getText().toString().trim();if(label.isEmpty()){name.setError(I18n.t("Donnez un nom à la sauvegarde"));return;}try{DashboardCloudClient client=factory.open(a);dialog.dismiss();upload(client,UUID.randomUUID().toString(),label,snapshot,local);}catch(Exception error){failure(error,null,local);}}));DashboardEditor.show(a,dialog,680);
    }
    private void upload(DashboardCloudClient client,String id,String name,DashboardBackup.Document snapshot,Runnable local){
        request(I18n.t("Sauvegarde dans le cloud…"),()->client.upload(id,name,snapshot),ack->{Toast.makeText(a,I18n.t("Sauvegarde cloud confirmée"),Toast.LENGTH_LONG).show();if(local!=null)local.run();},error->failure(error,()->upload(client,id,name,snapshot,local),local));
    }
    void restore(){
        if(!host.editing())return;
        final DashboardCloudClient client;try{client=factory.open(a);}catch(Exception error){failure(error,null,null);return;}
        request(I18n.t("Chargement des sauvegardes cloud…"),client::list,items->{
            if(items.length()==0){new AlertDialog.Builder(a).setTitle(I18n.t("Sauvegardes cloud")).setMessage(I18n.t("Aucune sauvegarde disponible pour cet appareil.")).setPositiveButton(I18n.t("Fermer"),null).show();return;}
            String[] labels=new String[items.length()];for(int n=0;n<labels.length;n++){JSONObject item=items.getJSONObject(n);labels[n]=item.getString("name")+"\n"+item.getString("created_at").replace('T',' ').replace("+00:00"," UTC").replace("Z"," UTC")+" · "+Math.max(1,(item.getLong("size")+1023)/1024)+" Ko";}
            new AlertDialog.Builder(a).setTitle(I18n.t("Choisir une sauvegarde cloud")).setItems(labels,(d,index)->{try{String id=items.getJSONObject(index).getString("id");request(I18n.t("Téléchargement de la sauvegarde…"),()->client.download(id),preview::show,error->failure(error,null,null));}catch(Exception error){failure(error,null,null);}}).setNegativeButton(I18n.t("Annuler"),null).show();
        },error->failure(error,this::restore,null));
    }
    private <T> void request(String message,Work<T> work,Success<T> success,Failure failure){
        if(a.isDestroyed()||a.isFinishing())return;
        ProgressBar spinner=new ProgressBar(a);spinner.setIndeterminate(true);
        int padding=SettingsUi.dp(a,24);LinearLayout content=new LinearLayout(a);content.setGravity(android.view.Gravity.CENTER_VERTICAL);content.setPadding(padding,padding,padding,padding);
        content.addView(spinner,new LinearLayout.LayoutParams(SettingsUi.dp(a,40),SettingsUi.dp(a,40)));
        TextView label=SettingsUi.label(a,message,16,ThemeUi.current(a).text);label.setPadding(padding,0,0,0);content.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        AlertDialog progress=new AlertDialog.Builder(a).setView(content).setCancelable(true).create();
        AtomicBoolean ignored=new AtomicBoolean();AtomicReference<Future<?>> future=new AtomicReference<>();
        Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
            public void onActivityDestroyed(Activity owner){if(owner==a){ignored.set(true);Future<?> pending=future.get();if(pending!=null)pending.cancel(true);progress.dismiss();}}
            public void onActivityCreated(Activity owner,Bundle state){}public void onActivityStarted(Activity owner){}public void onActivityResumed(Activity owner){}public void onActivityPaused(Activity owner){}public void onActivityStopped(Activity owner){}public void onActivitySaveInstanceState(Activity owner,Bundle state){}
        };
        a.getApplication().registerActivityLifecycleCallbacks(lifecycle);progress.setOnDismissListener(d->a.getApplication().unregisterActivityLifecycleCallbacks(lifecycle));progress.setOnCancelListener(d->{ignored.set(true);Future<?> pending=future.get();if(pending!=null)pending.cancel(true);});progress.show();
        future.set(NETWORK.submit(()->{try{T result=work.run();a.runOnUiThread(()->{if(ignored.get()||a.isDestroyed()||a.isFinishing())return;progress.dismiss();try{success.accept(result);}catch(Exception error){failure.accept(error);}});}catch(Exception error){a.runOnUiThread(()->{if(ignored.get()||a.isDestroyed()||a.isFinishing())return;progress.dismiss();failure.accept(error);});}}));
    }
    private void failure(Exception error,Runnable retry,Runnable local){
        if(a.isDestroyed()||a.isFinishing())return;
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Cloud non confirmé")).setMessage(error.getMessage()==null?I18n.t("Opération cloud non confirmée. Aucune restauration effectuée."):error.getMessage()).setNegativeButton(I18n.t("Fermer"),null);
        if(retry!=null)dialog.setPositiveButton(I18n.t("Réessayer"),(d,w)->retry.run());
        if(local!=null)dialog.setNeutralButton(I18n.t("Enregistrer localement"),(d,w)->local.run());
        dialog.show();
    }
}
