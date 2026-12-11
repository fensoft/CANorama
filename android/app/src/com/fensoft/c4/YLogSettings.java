package com.fensoft.c4;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

final class YLogSettings {
    private static final AtomicBoolean running=new AtomicBoolean();
    // Main-thread UI state survives category changes/recreation without retaining an Activity.
    private static String lastMessage="Aucune opération effectuée.";
    private static WeakReference<TextView> currentStatus=new WeakReference<>(null);
    private static boolean startupHandled;
    private static SharedPreferences preferences(Context context){
        return context.getSharedPreferences("ylog_maintenance",Context.MODE_PRIVATE);
    }
    static void applyAtStartup(Context context,boolean restoringActivity){
        // Saved state can also accompany the first Activity after Android killed the process.
        if(restoringActivity&&startupHandled)return;
        startupHandled=true;
        if(preferences(context).getBoolean("enabled",false))clean();
    }
    static void settings(Activity activity,LinearLayout parent){
        SettingsUi.status(activity,parent,I18n.t("Cocher arrête la collecte YLog et efface ses journaux de diagnostic maintenant, puis à chaque démarrage de CANorama. Vos données et réglages sont conservés. Décocher désactive les prochains nettoyages, sans annuler une opération en cours ni relancer YLog."));
        CheckBox toggle=new CheckBox(activity);
        String label=I18n.t("Arrêter et nettoyer les logs YLog au démarrage de l’appli (et maintenant)");
        toggle.setText(label);toggle.setContentDescription(label);
        toggle.setTextColor(SettingsUi.theme(activity).text);toggle.setTextSize(16);
        int padding=SettingsUi.dp(activity,12);toggle.setPadding(padding,padding,padding,padding);
        toggle.setChecked(preferences(activity).getBoolean("enabled",false));
        parent.addView(toggle,new LinearLayout.LayoutParams(-1,-2));
        TextView status=SettingsUi.status(activity,parent,lastMessage);
        currentStatus=new WeakReference<>(status);
        final boolean[] restoring={false};
        toggle.setOnCheckedChangeListener((button,checked)->{
            if(restoring[0])return;
            SharedPreferences prefs=preferences(activity);
            if(!prefs.edit().putBoolean("enabled",checked).commit()){
                restoring[0]=true;toggle.setChecked(!checked);restoring[0]=false;
                prefs.edit().putBoolean("enabled",!checked).apply();
                lastMessage=I18n.t("Impossible d’enregistrer le nettoyage au démarrage.");render();return;
            }
            if(checked)clean();
            else if(!running.get()){lastMessage=I18n.t("Nettoyage automatique désactivé. YLog n’a pas été relancé.");render();}
        });
        render();
    }
    private static void render(){
        TextView status=currentStatus.get();if(status!=null)status.setText(I18n.t(lastMessage));
    }
    private static void clean(){
        if(!running.compareAndSet(false,true))return;
        lastMessage=I18n.t("Arrêt de la collecte et nettoyage YLog en cours…");
        render();
        new Thread(()->{
            String message;
            try{
                YLogMaintenance.Result result=YLogMaintenance.clean(new YLogMaintenance.NativeCommand());
                double freeGiB=new android.os.StatFs(android.os.Environment.getDataDirectory().getAbsolutePath()).getAvailableBytes()/1073741824.0;
                if(result.recoveredMiB<0){
                    message=String.format(I18n.locale(),I18n.t("Collecte YLog désactivée. Nettoyage confirmé. Stockage libre : %.2f Gio. YLog ne fournit pas la taille des journaux après suppression."),freeGiB);
                }else{
                    message=String.format(I18n.locale(),I18n.t("Collecte YLog désactivée. Espace récupéré : %.2f Gio. Journaux restants : %d Mio. Stockage libre : %.2f Gio."),result.recoveredMiB/1024.0,result.remainingMiB,freeGiB);
                }
            }catch(IOException failure){message=I18n.t("Opération non terminée : ")+failure.getMessage()+I18n.t(" Aucun autre fichier n’a été visé.");}
            final String resultMessage=message;
            new Handler(Looper.getMainLooper()).post(()->{
                lastMessage=resultMessage;
                running.set(false);
                render();
            });
        },"ylog-maintenance").start();
    }
    private YLogSettings(){}
}
