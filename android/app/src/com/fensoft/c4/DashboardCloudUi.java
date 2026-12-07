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
        EditText name=new EditText(a);name.setSingleLine(true);name.setContentDescription("Nom de la sauvegarde cloud");name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});name.setText("Tableau de bord · "+new SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.FRANCE).format(new Date()));name.setSelectAllOnFocus(true);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Sauvegarder dans le cloud").setMessage("Sur le serveur Home Assistant configuré dans Synchronisation. Le fichier contient uniquement votre sélection, sans jeton d’accès.").setView(name).setNegativeButton("Annuler",null).setPositiveButton("Sauvegarder",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String label=name.getText().toString().trim();if(label.isEmpty()){name.setError("Donnez un nom à la sauvegarde");return;}try{DashboardCloudClient client=factory.open(a);dialog.dismiss();upload(client,UUID.randomUUID().toString(),label,snapshot,local);}catch(Exception error){failure(error,null,local);}}));DashboardEditor.show(a,dialog,680);
    }
    private void upload(DashboardCloudClient client,String id,String name,DashboardBackup.Document snapshot,Runnable local){
        request("Sauvegarde dans le cloud…",()->client.upload(id,name,snapshot),ack->{Toast.makeText(a,"Sauvegarde cloud confirmée",Toast.LENGTH_LONG).show();if(local!=null)local.run();},error->failure(error,()->upload(client,id,name,snapshot,local),local));
    }
    void restore(){
        if(!host.editing())return;
        final DashboardCloudClient client;try{client=factory.open(a);}catch(Exception error){failure(error,null,null);return;}
        request("Chargement des sauvegardes cloud…",client::list,items->{
            if(items.length()==0){new AlertDialog.Builder(a).setTitle("Sauvegardes cloud").setMessage("Aucune sauvegarde disponible pour cet appareil.").setPositiveButton("Fermer",null).show();return;}
            String[] labels=new String[items.length()];for(int n=0;n<labels.length;n++){JSONObject item=items.getJSONObject(n);labels[n]=item.getString("name")+"\n"+item.getString("created_at").replace('T',' ').replace("+00:00"," UTC").replace("Z"," UTC")+" · "+Math.max(1,(item.getLong("size")+1023)/1024)+" Ko";}
            new AlertDialog.Builder(a).setTitle("Choisir une sauvegarde cloud").setItems(labels,(d,index)->{try{String id=items.getJSONObject(index).getString("id");request("Téléchargement de la sauvegarde…",()->client.download(id),preview::show,error->failure(error,null,null));}catch(Exception error){failure(error,null,null);}}).setNegativeButton("Annuler",null).show();
        },error->failure(error,this::restore,null));
    }
    private <T> void request(String message,Work<T> work,Success<T> success,Failure failure){
        if(a.isDestroyed()||a.isFinishing())return;
        ProgressDialog progress=new ProgressDialog(a);progress.setMessage(message);progress.setIndeterminate(true);progress.setCancelable(true);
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
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle("Cloud non confirmé").setMessage(error.getMessage()==null?"Opération cloud non confirmée. Aucune restauration effectuée.":error.getMessage()).setNegativeButton("Fermer",null);
        if(retry!=null)dialog.setPositiveButton("Réessayer",(d,w)->retry.run());
        if(local!=null)dialog.setNeutralButton("Enregistrer localement",(d,w)->local.run());
        dialog.show();
    }
}
