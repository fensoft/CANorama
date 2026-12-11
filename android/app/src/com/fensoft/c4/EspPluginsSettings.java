package com.fensoft.c4;

import android.app.*;
import android.graphics.Typeface;
import android.os.*;
import android.view.View;
import android.widget.*;

/** Read-only Android catalogue: run/stop and a journal scoped to the plugin. */
final class EspPluginsSettings {
 private static void setText(TextView view,String value){if(!view.getText().toString().equals(value))view.setText(value);}
 private static void actionState(View action,boolean running){
  String label=running?"Arrêter":"Lancer";action.setTag(running);action.setContentDescription(label);
  setText((TextView)((android.view.ViewGroup)action).getChildAt(0),label);
 }
 static void render(Activity a,LinearLayout parent){
  SettingsUi.status(a,parent,I18n.t("Plugins gérés par Android · synchronisation automatique avec l’ESP."));
  try{
   for(EspPluginCatalogue.Entry e:EspPluginStore.snapshot(a)){
    LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(0,0,0,SettingsUi.dp(a,20));parent.addView(card);
    TextView title=SettingsUi.label(a,e.name,22,SettingsUi.theme(a).accent);title.setTypeface(null,Typeface.BOLD);card.addView(title);
    View[] toggle=new View[1];
    toggle[0]=SettingsUi.action(a,card,I18n.t("Lancer"),()->{
     boolean start=!Boolean.TRUE.equals(toggle[0].getTag());toggle[0].setEnabled(false);
     perform(a,toggle[0],p->{if(start)EspPluginStore.syncAll(a,p);return Boolean.toString(p.forPlugin(e.id).run(start).enabled);});
    });
    actionState(toggle[0],false);
    SettingsUi.action(a,card,I18n.t("Voir le log"),()->showLog(a,e));
    CanBridge b=SimulationService.canBridge;
    if(b!=null)b.pluginTask(a,p->Boolean.toString(p.forPlugin(e.id).info().enabled),(value,error)->{if(error==null&&toggle[0].isEnabled())actionState(toggle[0],Boolean.parseBoolean(value));});
   }
  }catch(Exception e){SettingsUi.status(a,parent,I18n.t("Plugins indisponibles : ")+e.getMessage());}
 }
 private static void perform(Activity a,View action,CanBridge.PluginTask task){
  CanBridge b=SimulationService.canBridge;if(b==null){Toast.makeText(a,I18n.t("Liaison CAN arrêtée"),Toast.LENGTH_LONG).show();action.setEnabled(true);return;}
  try{b.pluginTask(a,task,(value,error)->{
   if(error==null)actionState(action,Boolean.parseBoolean(value));else Toast.makeText(a,error,Toast.LENGTH_LONG).show();
   action.setEnabled(true);
  });}
  catch(RuntimeException e){Toast.makeText(a,I18n.t("Liaison arrêtée : ")+e.getMessage(),Toast.LENGTH_LONG).show();action.setEnabled(true);}
 }
 private static void showLog(Activity a,EspPluginCatalogue.Entry e){
  LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);int pad=SettingsUi.dp(a,16);content.setPadding(pad,pad,pad,pad);
  TextView state=SettingsUi.status(a,content,I18n.t("Lecture du journal…"));
  TextView text=SettingsUi.label(a,"",13,SettingsUi.theme(a).text);text.setTypeface(Typeface.MONOSPACE);text.setTextIsSelectable(true);text.setMinLines(12);
  ScrollView scroll=new ScrollView(a);scroll.addView(text);content.addView(scroll,new LinearLayout.LayoutParams(-1,SettingsUi.dp(a,320)));
  AlertDialog dialog=new AlertDialog.Builder(a).setTitle(e.name+I18n.t(" · Log")).setView(content).setNegativeButton(I18n.t("Fermer"),null).create();
  EspPluginLog log=new EspPluginLog();Handler handler=new Handler(Looper.getMainLooper());Runnable[] poll=new Runnable[1];
  poll[0]=()->{
   if(!dialog.isShowing()||a.isDestroyed())return;CanBridge b=SimulationService.canBridge;
   if(b==null){setText(state,"Déconnecté · attente de la liaison CAN");handler.postDelayed(poll[0],1000);return;}
   b.pluginTask(a,p->{
    EspPluginTransfer.Peer scoped=p.forPlugin(e.id);
    for(int n=0;n<4;n++){EspPluginLog.Page page=scoped.logs(log.boot,log.after);log.accept(page);if(log.after>=page.latest)break;}
    return log.text();
   },(value,error)->{
    if(!dialog.isShowing())return;
    if(error!=null)setText(state,error);else{
     setText(state,"Journal ESP · temps depuis son démarrage");
     if(!text.getText().toString().equals(value)){
      boolean follow=scroll.getScrollY()+scroll.getHeight()>=text.getHeight()-SettingsUi.dp(a,24);text.setText(value);
      if(follow)scroll.post(()->{if(dialog.isShowing())scroll.fullScroll(View.FOCUS_DOWN);});
     }
    }
    handler.postDelayed(poll[0],error==null?250:1000);
   });
  };
  dialog.setOnShowListener(d->handler.post(poll[0]));dialog.setOnDismissListener(d->handler.removeCallbacks(poll[0]));dialog.show();
 }
}
