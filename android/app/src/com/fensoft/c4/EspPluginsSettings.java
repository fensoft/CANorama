package com.fensoft.c4;

import android.app.*;
import android.graphics.Typeface;
import android.os.*;
import android.view.View;
import android.widget.*;

/** Read-only Android catalogue: run/stop and a journal scoped to the plugin. */
final class EspPluginsSettings {
 private static void setText(TextView view,String value){if(!view.getText().toString().equals(value))view.setText(value);}
 private static void actionLabel(View action,String key){
  String label=I18n.t(key);action.setContentDescription(label);
  setText((TextView)((android.view.ViewGroup)action).getChildAt(0),label);
 }
 private static String message(String error){String reason=EspPluginLifecycle.reason(error);return I18n.message("invalid_or_unavailable".equals(reason)?"Plugin indisponible : consultez le journal":reason);}
 static void render(Activity a,LinearLayout parent){
  SettingsUi.status(a,parent,I18n.t("Plugins gérés par Android · synchronisation automatique avec l’ESP."));
  try{
   for(EspPluginCatalogue.Entry e:EspPluginStore.snapshot(a)){
    LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(0,0,0,SettingsUi.dp(a,20));parent.addView(card);
    TextView title=SettingsUi.label(a,e.name,22,SettingsUi.theme(a).accent);title.setTypeface(null,Typeface.BOLD);card.addView(title);
    new Card(a,card,e).load();
   }
  }catch(Exception e){SettingsUi.status(a,parent,I18n.t("Plugins indisponibles : ")+e.getMessage());}
 }
 private static final class Card {
  final Activity a;final LinearLayout card;final EspPluginCatalogue.Entry entry;final TextView state;final View install,toggle,remove,log;
  EspPluginTransfer.Info info;boolean removed,removalConfirmed,busy,mutating,detached=true,readPending;int revision;
  final Handler refreshHandler=new Handler(Looper.getMainLooper());
  final Runnable refresh=new Runnable(){public void run(){
   if(detached||a.isDestroyed()||!card.isAttachedToWindow())return;
   if(!busy&&!readPending)request(null);
   refreshHandler.postDelayed(this,2000);
  }};
  Card(Activity a,LinearLayout card,EspPluginCatalogue.Entry entry)throws Exception {
   this.a=a;this.card=card;this.entry=entry;readIntent();
   card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
    public void onViewAttachedToWindow(View v){detached=false;load();}
    public void onViewDetachedFromWindow(View v){detached=true;revision++;busy=false;info=null;refreshHandler.removeCallbacks(refresh);}
   });
   state=SettingsUi.status(a,card,I18n.t("Vérification du plugin…"));
   install=SettingsUi.action(a,card,I18n.t("Installer"),this::install);
   toggle=SettingsUi.action(a,card,I18n.t("Lancer"),()->{if(info!=null&&info.enabled)delete();else execute();});
   remove=SettingsUi.action(a,card,I18n.t("Retirer de la passerelle"),()->delete());
   log=SettingsUi.action(a,card,I18n.t("Voir le log"),()->showLog(a,entry));update();
  }
  void update(){
   boolean running=info!=null&&info.enabled,readonly=info!=null&&Boolean.FALSE.equals(info.canWrite);
   actionLabel(toggle,running?"Arrêter":"Lancer");toggle.setTag(info==null?null:running);
   boolean connected=SimulationService.canBridge!=null;
   install.setVisibility(info!=null&&info.size>0?View.GONE:View.VISIBLE);
   install.setEnabled(!busy&&connected&&info!=null&&info.size==0);install.setAlpha(install.isEnabled()?1f:0.42f);
   toggle.setEnabled(!busy&&(running||(connected&&info!=null&&info.size>0&&!readonly)));toggle.setAlpha(toggle.isEnabled()?1f:0.42f);
   remove.setVisibility(!running&&(info==null||info.size>0||(!busy&&removed&&!removalConfirmed))?View.VISIBLE:View.GONE);
   remove.setEnabled(!busy);actionLabel(remove,removed?"Réessayer la suppression":"Retirer de la passerelle");
   log.setEnabled(!busy&&info!=null&&info.size>0);log.setAlpha(log.isEnabled()?1f:0.42f);
   String key=busy?(mutating?"● En cours":"Vérification du plugin…"):removed&&(!removalConfirmed||info==null||info.size>0)?"Suppression en attente de connexion":info==null?"État du plugin indisponible":info.suspended?"Plugin suspendu":running?"Plugin en cours d’exécution":info.size>0?"Plugin installé · arrêté":"Plugin retiré de la passerelle";
   String text=I18n.t(key);if(readonly)text+="\n"+I18n.t("CAN non inscriptible : execution refusee");
   if(info!=null&&!info.error.isEmpty())text+="\n"+message(info.error);setText(state,text);
  }
  void load(){if(card.isAttachedToWindow()){detached=false;refreshHandler.removeCallbacks(refresh);refreshHandler.post(refresh);}}
  void readIntent()throws Exception {synchronized(EspPluginLifecycle.INTENT_LOCK){EspPluginLifecycle.Removals store=EspPluginStore.removals(a);removed=store.read().contains(entry.id);removalConfirmed=EspPluginLifecycle.confirmed(store,entry.id);}}
  void delete(){
   final EspPluginLifecycle.Ticket ticket;
   try{ticket=EspPluginLifecycle.prepareRemove(EspPluginStore.removals(a),entry.id);readIntent();}
   catch(Exception failure){setText(state,message(failure.getMessage()));return;}
   request(ticket);
  }
  void install(){
   final EspPluginLifecycle.Ticket ticket;
   try{ticket=EspPluginLifecycle.prepareInstall(EspPluginStore.removals(a),entry.id);readIntent();}
   catch(Exception failure){setText(state,message(failure.getMessage()));return;}
   request(ticket);
  }
  void execute(){
   final EspPluginLifecycle.Ticket ticket;
   try{ticket=EspPluginLifecycle.prepareStart(EspPluginStore.removals(a),entry.id);readIntent();}
   catch(Exception failure){setText(state,message(failure.getMessage()));return;}
   request(ticket);
  }
  void request(EspPluginLifecycle.Ticket ticket){
   final boolean mutate=ticket!=null;
   if(!mutate&&readPending)return;
   final int token=++revision;CanBridge bridge=SimulationService.canBridge;
   if(bridge==null){info=null;busy=false;update();return;}
   if(!mutate)readPending=true;
   busy=mutate||info==null;mutating=mutate;if(busy)update();final EspPluginTransfer.Info[] result={null};
   try{bridge.pluginTask(a,p->{
    if(!mutate){result[0]=p.forPlugin(entry.id).info();return "";}
    try{switch(ticket.action){
     case INSTALL:EspPluginStore.install(a,p,entry,ticket);break;
     case START:EspPluginStore.start(a,p,entry,ticket);break;
     case REMOVE:EspPluginStore.remove(a,p,ticket);break;
     default:throw new IllegalStateException("Unknown plugin action");
    }}
    finally{try{result[0]=p.forPlugin(entry.id).info();}catch(Exception ignored){}}
    return "";
   },(value,error)->{
    if(!mutate)readPending=false;
    if(token!=revision||a.isDestroyed()||detached)return;
    busy=false;info=bridge==SimulationService.canBridge&&(mutate||error==null)?result[0]:null;
    try{readIntent();}catch(Exception ignored){}
    update();if(error!=null){String text=message(error);setText(state,state.getText()+"\n"+text);if(mutate)Toast.makeText(a,text,Toast.LENGTH_LONG).show();}
   });}catch(RuntimeException failure){if(!mutate)readPending=false;busy=false;info=null;update();setText(state,message(failure.getMessage()));}
  }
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
   if(b==null){setText(state,I18n.t("Déconnecté · attente de la liaison CAN"));handler.postDelayed(poll[0],1000);return;}
   b.pluginTask(a,p->{
    EspPluginTransfer.Peer scoped=p.forPlugin(e.id);
    for(int n=0;n<4;n++){EspPluginLog.Page page=scoped.logs(log.boot,log.after);log.accept(page);if(log.after>=page.latest)break;}
    return log.text();
   },(value,error)->{
    if(!dialog.isShowing())return;
    if(error!=null)setText(state,message(error));else{
     setText(state,I18n.t("Journal ESP · temps depuis son démarrage"));
     String presentation=I18n.message(value);
     if(!text.getText().toString().equals(presentation)){
      boolean follow=scroll.getScrollY()+scroll.getHeight()>=text.getHeight()-SettingsUi.dp(a,24);text.setText(presentation);
      if(follow)scroll.post(()->{if(dialog.isShowing())scroll.fullScroll(View.FOCUS_DOWN);});
     }
    }
    handler.postDelayed(poll[0],error==null?250:1000);
   });
  };
  dialog.setOnShowListener(d->handler.post(poll[0]));dialog.setOnDismissListener(d->handler.removeCallbacks(poll[0]));dialog.show();
 }
}
