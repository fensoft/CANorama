package com.fensoft.c4;
import android.app.Activity;
import android.graphics.Typeface;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Stable summary and dedicated native settings subpages. Only explicit navigation rebuilds. */
final class CanSettingsLayout extends LinearLayout {
 interface Actions {CanConnectionOptions options();void apply(CanConnectionOptions options);void toggle();void version(String selection)throws Exception;void keyTest();void export();}
 static final class Snapshot {
  String connection="",endpoint="",firmware="",target="",running="",androidVersion="",selection="";
  boolean enabled,busy;int progress=-1,captures;String[][] connectionInfo=new String[0][],firmwareInfo=new String[0][];
 }
 private final Activity activity;private final CanSettingsState state;private final Actions actions;private final boolean scoped;private final CanBridge.SettingsNavigation navigation;
 private final LinearLayout body;private final Handler main=new Handler(Looper.getMainLooper());private final TextView anchor;
 private Snapshot model=new Snapshot();private CanConnectionForm form;private CanSettingsWidgets.Row connectionRow,firmwareRow,diagnosticsRow,targetRow,defaultVersionRow;
 private TextView status,installed,feedback,apply,connect,policy,captureCount,keyTest,export,refresh,catalogueStatus;private ProgressBar progress;
 private CanSettingsDetails connectionDetails,firmwareDetails;private LinearLayout choices;private final List<View> selectable=new ArrayList<>();
 private Thread catalogueWorker;private long generation;private boolean detached;
 CanSettingsLayout(Activity activity,CanSettingsState state,Actions actions){
  this(activity,state,actions,null,null);
 }
 CanSettingsLayout(Activity activity,CanSettingsState state,Actions actions,String route,CanBridge.SettingsNavigation navigation){
  super(activity);this.activity=activity;this.state=state;this.actions=actions;this.scoped=route!=null;this.navigation=navigation;
  if(scoped){String target="esp_firmware".equals(route)?"firmware":"esp_info".equals(route)?"info":"diagnostics".equals(route)?"diagnostics":"connection";if(!("firmware".equals(target)&&"versions".equals(state.route)))state.route=target;}
  setOrientation(VERTICAL);setTag("can-settings-layout");
  anchor=new TextView(activity);anchor.setTag(SettingsUi.STATUS_TAG);anchor.setVisibility(GONE);addView(anchor,new LayoutParams(1,1));
  body=new LinearLayout(activity);body.setOrientation(VERTICAL);addView(body,new LayoutParams(-1,-2));render();
 }
 private int dp(int value){return SettingsUi.dp(activity,value);}
 private String label(String key){return CanLinkTexts.get(activity,key);}
 String route(){return state.route;}
 void saveDraft(){if(form!=null)form.saveDraft();}
 boolean back(){if("versions".equals(state.route)){navigate("firmware");return true;}if(scoped)return false;if("overview".equals(state.route))return false;navigate("overview");return true;}
 private void navigate(String route){saveDraft();if(form!=null){android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);if(keyboard!=null)keyboard.hideSoftInputFromWindow(getWindowToken(),0);}state.route=route;render();post(()->{for(android.view.ViewParent p=getParent();p!=null;p=p.getParent())if(p instanceof ScrollView){((ScrollView)p).scrollTo(0,0);break;}});}
 private void header(String title,boolean back,boolean reload){
  if(scoped&&!reload)return;
  LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
  back=back&&!scoped;
  if(back){TextView previous=CanSettingsWidgets.button(activity,"can-back","\u2039 "+label("back"),this::back);row.addView(previous,new LayoutParams(dp(112),dp(48)));}
  TextView heading=SettingsUi.label(activity,title,22,ThemeUi.current(activity).text);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(back?dp(12):0,0,0,0);heading.setSingleLine();heading.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(heading,new LayoutParams(0,Math.max(dp(44),heading.getLineHeight()+dp(8)),1));
  if(reload){refresh=CanSettingsWidgets.button(activity,"firmware-catalog-refresh",label("refresh"),()->loadCatalogue(true));row.addView(refresh,new LayoutParams(dp(112),dp(48)));}
  LayoutParams params=new LayoutParams(-1,-2);params.bottomMargin=dp(8);body.addView(row,params);
 }
 private void heading(String text){TextView title=SettingsUi.label(activity,text,18,ThemeUi.current(activity).accent);title.setTypeface(null,Typeface.BOLD);title.setPadding(0,dp(10),0,dp(4));body.addView(title);}
 private TextView slot(String tag,int lines,int size,int height){TextView view=CanSettingsWidgets.value(activity,tag,lines,size);body.addView(view,new LayoutParams(-1,Math.max(dp(height),view.getLineHeight()*lines+dp(4))));return view;}
 private CanSettingsWidgets.Row row(String tag,String title,Runnable task,int height){CanSettingsWidgets.Row row=new CanSettingsWidgets.Row(activity,tag,title,task,height);LayoutParams params=new LayoutParams(-1,-2);params.bottomMargin=dp(6);body.addView(row,params);return row;}
 private void render(){
  body.removeAllViews();form=null;connectionRow=firmwareRow=diagnosticsRow=targetRow=defaultVersionRow=null;status=installed=feedback=apply=connect=policy=captureCount=keyTest=export=refresh=catalogueStatus=null;progress=null;connectionDetails=firmwareDetails=null;choices=null;selectable.clear();
  switch(state.route){
   case "connection":renderConnection();break;
   case "firmware":renderFirmware();break;
   case "versions":renderVersions();break;
   case "diagnostics":renderDiagnostics();break;
   case "info":renderInfo();break;
   default:state.route="overview";header(label("can_title"),false,false);connectionRow=row("can-nav-connection",label("connection"),()->navigate("connection"),88);firmwareRow=row("can-nav-firmware",label("firmware"),()->navigate("firmware"),88);diagnosticsRow=row("can-nav-diagnostics",label("diagnostics"),()->navigate("diagnostics"),88);
  }
  bind();
 }
 private void renderConnection(){
  header(label("connection"),true,false);state.initialize(actions.options());form=new CanConnectionForm(activity,state);body.addView(form,new LayoutParams(-1,-2));feedback=slot("can-form-feedback",1,13,24);
  status=slot("can-connection-status",2,15,48);
  LinearLayout footer=new LinearLayout(activity);apply=CanSettingsWidgets.button(activity,"can-apply",label("apply"),()->{
   if(model.busy)return;CanConnectionOptions selected=form.validate();if(selected==null)return;actions.apply(selected);state.baseHost=selected.host;state.basePort=selected.port;state.feedback=label("applied");bind();
  });connect=CanSettingsWidgets.button(activity,"can-connect",label("connect"),()->{if(!model.busy)actions.toggle();});footer.addView(apply,new LayoutParams(0,dp(48),1));LayoutParams second=new LayoutParams(0,dp(48),1);second.leftMargin=dp(8);footer.addView(connect,second);body.addView(footer);
  if(scoped&&navigation!=null){SettingsUi.action(activity,body,label("c5_info"),()->navigation.open("esp_info"));SettingsUi.action(activity,body,label("firmware"),()->navigation.open("esp_firmware"));SettingsUi.action(activity,body,label("diagnostics"),()->navigation.open("diagnostics"));}
 }
 private void renderFirmware(){
  header(label("firmware"),true,false);heading(label("running_version"));installed=slot("firmware-installed",1,19,32);
  targetRow=row("can-versions",label("target_version"),()->navigate("versions"),80);status=slot("firmware-status",2,15,48);
  progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ThemeUi.current(activity).accent));body.addView(progress,new LayoutParams(-1,dp(8)));
  policy=slot("firmware-policy",2,14,48);policy.setText(label("auto_policy"));
 }
 private void renderDiagnostics(){
  header(label("diagnostics"),true,false);heading(label("connection_info"));connectionDetails=new CanSettingsDetails(activity);body.addView(connectionDetails);heading(label("c5_info"));firmwareDetails=new CanSettingsDetails(activity);body.addView(firmwareDetails);
  if(!scoped){heading(label("captures"));captureCount=slot("can-capture-count",1,16,30);TextView explanation=slot(null,2,14,44);explanation.setText(label("capture_explanation"));export=CanSettingsWidgets.button(activity,"can-archive-export",label("export"),()->{if(!model.busy)actions.export();});body.addView(export,new LayoutParams(-1,dp(48)));}
  heading(label("maintenance"));keyTest=CanSettingsWidgets.button(activity,"can-key-test",label("key"),()->{if(!model.busy)actions.keyTest();});body.addView(keyTest,new LayoutParams(-1,dp(48)));
 }
 private void renderInfo(){header(label("c5_info"),false,false);heading(label("connection_info"));connectionDetails=new CanSettingsDetails(activity);body.addView(connectionDetails);heading(label("c5_info"));firmwareDetails=new CanSettingsDetails(activity);body.addView(firmwareDetails);}
 private void renderVersions(){
  header(C5UpdateTexts.get(activity,"version"),true,true);
  defaultVersionRow=row("firmware-choice-default",label("default_version"),()->selectVersion(""),76);CanSettingsWidgets.text(defaultVersionRow.subtitle,model.androidVersion);CanSettingsWidgets.text(defaultVersionRow.status,"");CanSettingsWidgets.choice(activity,defaultVersionRow,model.selection.isEmpty());selectable.add(defaultVersionRow);
  catalogueStatus=slot("firmware-catalog-status",2,14,44);choices=new LinearLayout(activity);choices.setOrientation(VERTICAL);choices.setTag("firmware-github-choices");choices.setMinimumHeight(dp(140));body.addView(choices,new LayoutParams(-1,-2));populateChoices();
  if(state.catalogue==null&&!state.loading)loadCatalogue(false);
 }
 private void selectVersion(String version){if(model.busy)return;try{actions.version(version);state.selectionError="";navigate("firmware");}catch(Exception e){state.selectionError=label("fw_unavailable");navigate("firmware");}}
 private void populateChoices(){
  if(choices==null)return;while(selectable.size()>1)selectable.remove(selectable.size()-1);choices.removeAllViews();
  if(state.catalogue!=null)for(C5ReleaseCatalog.Choice choice:state.catalogue){
   CanSettingsWidgets.Row row=new CanSettingsWidgets.Row(activity,"firmware-choice-"+choice.version,choice.version,()->selectVersion(choice.version),72);CanSettingsWidgets.text(row.subtitle,label(choice.available?"package_ready":"package_missing"));CanSettingsWidgets.text(row.status,"");CanSettingsWidgets.choice(activity,row,choice.version.equals(model.selection));choices.addView(row,new LayoutParams(-1,-2));
   if(choice.available)selectable.add(row);else CanSettingsWidgets.enabled(row,false);
  }
  bindCatalogue();
 }
 private void bindCatalogue(){if(catalogueStatus==null)return;if(defaultVersionRow!=null){CanSettingsWidgets.text(defaultVersionRow.subtitle,model.androidVersion);CanSettingsWidgets.choice(activity,defaultVersionRow,model.selection.isEmpty());}String key=state.loading?"github_loading":state.error?"github_error":state.catalogue!=null&&state.catalogue.isEmpty()?"catalog_empty":"catalog_hint";CanSettingsWidgets.text(catalogueStatus,label(key));if(refresh!=null)CanSettingsWidgets.enabled(refresh,!state.loading);for(View choice:selectable)CanSettingsWidgets.enabled(choice,!model.busy);}
 private void loadCatalogue(boolean explicit){
  if(catalogueWorker!=null||state.loading)return;if(!explicit&&state.catalogue!=null)return;
  state.loading=true;state.error=false;bindCatalogue();final long request=++generation;
  catalogueWorker=new Thread(()->{
   List<C5ReleaseCatalog.Choice> result=null;try{result=C5GitHubFirmware.catalogue();}catch(Exception error){android.util.Log.w("C5FirmwareCatalog","GitHub catalogue unavailable",error);}final List<C5ReleaseCatalog.Choice> loaded=result;
   main.post(()->{if(detached||request!=generation)return;catalogueWorker=null;state.loading=false;state.error=loaded==null;if(loaded!=null){state.catalogue=loaded;state.catalogueTime=System.currentTimeMillis();}if("versions".equals(state.route))populateChoices();});
  },"CANorama-firmware-catalog");catalogueWorker.start();
 }
 void update(Snapshot snapshot){model=snapshot;bind();}
 private void bind(){
  String unknown=label("unknown");
  if(connectionRow!=null){CanSettingsWidgets.text(connectionRow.subtitle,model.endpoint);CanSettingsWidgets.text(connectionRow.status,model.connection);CanSettingsWidgets.text(firmwareRow.subtitle,label("installed_short")+": "+(model.running.isEmpty()?unknown:model.running)+" \u2192 "+label("target_short")+": "+model.target);CanSettingsWidgets.text(firmwareRow.status,model.firmware);CanSettingsWidgets.text(diagnosticsRow.subtitle,label("diagnostics_hint"));CanSettingsWidgets.text(diagnosticsRow.status,label("captures")+": "+model.captures);}
  if(form!=null){form.update(model.busy);CanSettingsWidgets.text(status,model.connection);CanSettingsWidgets.text(feedback,state.feedback);CanSettingsWidgets.enabled(apply,!model.busy);CanSettingsWidgets.text(connect,label(model.enabled?"disconnect":"connect"));connect.setContentDescription(connect.getText());CanSettingsWidgets.enabled(connect,!model.busy);}
  if(installed!=null){CanSettingsWidgets.text(installed,model.running.isEmpty()?unknown:model.running);CanSettingsWidgets.text(targetRow.subtitle,model.selection.isEmpty()?label("default_version")+" \u00b7 "+model.target:model.target);CanSettingsWidgets.text(targetRow.status,model.target);CanSettingsWidgets.text(status,state.selectionError.isEmpty()?model.firmware:state.selectionError);progress.setIndeterminate(model.busy&&model.progress<0);progress.setProgress(Math.max(0,model.progress));progress.setAlpha(model.busy?1f:0.25f);}
  if(connectionDetails!=null){connectionDetails.update(model.connectionInfo);firmwareDetails.update(model.firmwareInfo);if(captureCount!=null)CanSettingsWidgets.text(captureCount,Integer.toString(model.captures));if(keyTest!=null)CanSettingsWidgets.enabled(keyTest,!model.busy);if(export!=null)CanSettingsWidgets.enabled(export,!model.busy);}
  bindCatalogue();
 }
 @Override protected void onAttachedToWindow(){super.onAttachedToWindow();detached=false;}
 @Override protected void onDetachedFromWindow(){saveDraft();detached=true;generation++;if(catalogueWorker!=null)catalogueWorker.interrupt();catalogueWorker=null;state.loading=false;super.onDetachedFromWindow();}
}
