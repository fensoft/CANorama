package com.fensoft.c4.settingshubtest;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicReference;

/** Emulator-only navigation regressions. Never invokes flash, plugins, KEY or cleanup. */
public final class SettingsHubInstrumentation extends Instrumentation {
 private Activity activity;private View panel;private ScrollView scroll;
 private void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
 private void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
 private View root(){return activity.getWindow().getDecorView();}
 private Object invoke(Object owner,String name,Class<?>[] types,Object...args){try{Method m=owner.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(owner,args);}catch(Exception e){throw new AssertionError(name,e);}}
 private void open(String route){main(()->invoke(panel,"navigate",new Class<?>[]{String.class},route));waitForIdleSync();SystemClock.sleep(80);}
 private View find(String tag){return root().findViewWithTag(tag);}
 private String contents(View view){StringBuilder s=new StringBuilder();if(view instanceof TextView)s.append(((TextView)view).getText());if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int n=0;n<g.getChildCount();n++)s.append("\n").append(contents(g.getChildAt(n)));}return s.toString();}
 private Object field(Object owner,String name){try{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}catch(Exception e){throw new AssertionError(e);}}
 private Object firmware(){try{Class<?> service=activity.getClassLoader().loadClass("com.fensoft.c4.SimulationService");Field f=service.getDeclaredField("canBridge");f.setAccessible(true);return field(f.get(null),"firmware");}catch(Exception e){throw new AssertionError(e);}}
 private void bind(){panel=find("settings-panel");scroll=(ScrollView)find("settings-content-scroll");check(panel!=null&&scroll!=null,"Settings survive recreation");}
 private void tick(){invoke(activity,"refreshLive",new Class<?>[]{org.json.JSONObject.class,long.class},new org.json.JSONObject(),System.currentTimeMillis());}
 private void recreate(){ActivityMonitor monitor=addMonitor(activity.getClass().getName(),null,false);main(()->activity.recreate());Activity next=waitForMonitorWithTimeout(monitor,10000);removeMonitor(monitor);check(next!=null,"Recreated activity returned");activity=next;waitForIdleSync();main(this::bind);}
 private void drafts(){
  open("can");final EditText[] host={null};final String[] saved={null};final int[] offset={0};
  main(()->{find("can-config-tcp").performClick();host[0]=(EditText)find("can-config-host");saved[0]=getTargetContext().getSharedPreferences("can_bridge",0).getString("host","");host[0].setText("unsaved-settings.invalid");host[0].setSelection(7);host[0].requestFocus();((EditText)find("can-config-port")).setText("29777");});waitForIdleSync();
  main(()->{offset[0]=scroll.getScrollY();View leaf=find("settings-leaf-can");tick();check(find("settings-leaf-can")==leaf&&find("can-config-host")==host[0],"TCP tick keeps exact editor");check(host[0].getSelectionStart()==7,"TCP cursor stable during tick");});
  open("about");open("can");main(()->{EditText h=(EditText)find("can-config-host");check(h.getText().toString().equals("unsaved-settings.invalid"),"Unsaved host survives navigation");check(((EditText)find("can-config-port")).getText().toString().equals("29777"),"Unsaved port survives navigation");check(h.getSelectionStart()==7&&h.isFocused(),"Cursor and focus survive navigation");check(Math.abs(offset[0]-scroll.getScrollY())<=2,"TCP scroll survives navigation");check(saved[0].equals(getTargetContext().getSharedPreferences("can_bridge",0).getString("host","")),"Viewing/editing never applies connection prefs");});
  recreate();main(()->{EditText h=(EditText)find("can-config-host");check(h!=null&&h.getText().toString().equals("unsaved-settings.invalid"),"Unsaved host survives recreation");check(h.getSelectionStart()==7&&h.isFocused(),"Cursor/focus survive recreation");});
  main(()->activity.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)));waitForIdleSync();SystemClock.sleep(300);check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK),"Return from Android settings");waitForIdleSync();SystemClock.sleep(150);main(()->check(((EditText)find("can-config-host")).getText().toString().equals("unsaved-settings.invalid"),"External Android settings preserve draft"));
 }
 private void firmwareBack(){
  open("esp_info");main(()->check(find("can-key-test")==null&&find("can-archive-export")==null,"ESP info is read-only"));
  open("diagnostics");main(()->check(find("can-key-test")!=null&&find("can-archive-export")==null,"Diagnostics never duplicates Data export"));
  open("esp_firmware");main(()->find("can-versions").performClick());waitForIdleSync();main(()->check(find("firmware-github-choices")!=null,"Firmware version catalogue opens"));
  main(()->activity.onBackPressed());waitForIdleSync();main(()->check(find("firmware-installed")!=null,"Activity Back catalogue to firmware"));
  main(()->activity.onBackPressed());waitForIdleSync();main(()->check(find("settings-leaf-updates")!=null,"Activity Back firmware to update center"));
 }
 private void searchAndVoice(){
  open("overview");main(()->((EditText)find("settings-search")).setText("firmware"));waitForIdleSync();main(()->{View hit=find("settings-search-esp_firmware");check(hit!=null,"Global search reaches canonical firmware page");hit.performClick();});waitForIdleSync();main(()->check(find("settings-leaf-esp_firmware")!=null,"Search opens leaf directly"));
  open("voice");main(()->{EditText search=(EditText)root().findViewById(0x00c40131);Spinner group=(Spinner)root().findViewById(0x00c40132);check(search!=null&&group!=null,"Voice filter controls exist");search.setText("garage");if(group.getCount()>1)group.setSelection(1);});waitForIdleSync();recreate();
  main(()->{check(((EditText)root().findViewById(0x00c40131)).getText().toString().equals("garage"),"Voice query survives recreation");Spinner g=(Spinner)root().findViewById(0x00c40132);check(g.getCount()<2||g.getSelectedItemPosition()==1,"Voice group survives recreation");});
 }
 private void set(Object owner,String name,Object value){try{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);}catch(Exception e){throw new AssertionError(e);}}
 private String tr(String source){try{Class<?> type=activity.getClassLoader().loadClass("com.fensoft.c4.I18n");Method m=type.getDeclaredMethod("t",Context.class,String.class,Object[].class);m.setAccessible(true);return (String)m.invoke(null,getTargetContext(),source,new Object[0]);}catch(Exception e){throw new AssertionError(e);}}
 private void apkStates(){
  final String installedVersion;try{installedVersion=getTargetContext().getPackageManager().getPackageInfo(getTargetContext().getPackageName(),0).versionName;}catch(Exception e){throw new AssertionError(e);}
  android.content.SharedPreferences prefs=getTargetContext().getSharedPreferences("apk_updates",0);String[] keys={"last_result","last_failure","latest_version","verified_file","verified_metadata"};java.util.Map<String,String> before=new java.util.HashMap<>();for(String key:keys)before.put(key,prefs.getString(key,null));
  Object updater=field(activity,"updater");Field phase;try{phase=updater.getClass().getDeclaredField("updatePhase");phase.setAccessible(true);}catch(Exception e){throw new AssertionError(e);}String previous;
  try{previous=(String)phase.get(null);}catch(Exception e){throw new AssertionError(e);}
  try{
   main(()->{try{phase.set(null,"");}catch(Exception e){throw new AssertionError(e);}prefs.edit().putString("last_result","current").remove("latest_version").remove("verified_file").remove("verified_metadata").commit();});
   long attempt=prefs.getLong("last_attempt",0);open("android_updates");SystemClock.sleep(200);waitForIdleSync();final View[] stable={null};final int[] height={0};
   main(()->{stable[0]=find("apk-update-settings");height[0]=find("apk-status").getHeight();check(((TextView)find("apk-installed")).getText().toString().contains(installedVersion),"Actual installed APK version shown");check(!find("apk-install").isEnabled(),"Current APK cannot install unverified cache");});
   check(attempt==prefs.getLong("last_attempt",0),"Opening Android updates does not start a check/download");
   main(()->{prefs.edit().putString("last_result","ready").putString("latest_version","9.9.9").commit();tick();check(((TextView)find("apk-available")).getText().toString().contains("9.9.9"),"Known available version shown");check(!find("apk-install").isEnabled(),"Known version alone cannot enable installation");});
   main(()->{prefs.edit().putString("last_result","failed").putString("last_failure","Signature APK différente de CANorama installé").commit();tick();check(((TextView)find("apk-status")).getText().toString().equals(tr("Signature APK différente de CANorama installé")),"Specific signer incompatibility shown");});
   // Exercise the UI projection of an already verified backend result, never invoke install.
   main(()->{Object card=find("apk-update-settings");set(card,"ready",true);set(card,"readyVersion","9.9.9");tick();check(find("apk-install").isEnabled(),"Verified-ready projection enables explicit install");try{phase.set(null,"Téléchargement de la mise à jour…");}catch(Exception e){throw new AssertionError(e);}tick();check(!find("apk-install").isEnabled(),"In-progress phase blocks install");check(find("apk-update-settings")==stable[0]&&find("apk-status").getHeight()==height[0],"APK phase changes keep view identity and geometry");});
   final View[] detached={null};final String[] oldText={null};
   main(()->{detached[0]=find("apk-update-settings");invoke(detached[0],"verifyCache",new Class<?>[]{String.class},"detached-regression");oldText[0]=contents(detached[0]);invoke(panel,"navigate",new Class<?>[]{String.class},"about");});waitForIdleSync();SystemClock.sleep(250);waitForIdleSync();
   main(()->{check(!detached[0].isAttachedToWindow()&&oldText[0].equals(contents(detached[0])),"Async cache completion cannot mutate a detached page");check(find("settings-leaf-about")!=null,"Late cache callback does not change current route");});
  }finally{
   android.content.SharedPreferences.Editor e=prefs.edit();for(String key:keys){String value=before.get(key);if(value==null)e.remove(key);else e.putString(key,value);}e.commit();try{phase.set(null,previous);}catch(Exception ignored){}
  }
 }
 private void locales(){
  android.content.SharedPreferences prefs=getTargetContext().getSharedPreferences("canorama_i18n",0);String previous=prefs.getString("language",null);
  try{for(String lang:new String[]{"en","fr","de","es","it"}){
   prefs.edit().putString("language",lang).commit();main(()->{invoke(activity,"showScreen",new Class<?>[0]);bind();});waitForIdleSync();open("system_group");
   main(()->{check(((TextView)find("settings-route-title")).getText().toString().equals(tr("Système")),"Localized current route title");View rail=find("settings-rail");for(int n=0;n<((ViewGroup)rail).getChildCount();n++){View tab=((ViewGroup)rail).getChildAt(n);check(tab.getHeight()>=Math.round(48*activity.getResources().getDisplayMetrics().density),"Accessible rail touch height");android.graphics.Rect visible=new android.graphics.Rect();check(tab.getGlobalVisibleRect(visible)&&visible.height()>=tab.getHeight(),"All families visible in "+lang);}});
  }}finally{if(previous==null)prefs.edit().remove("language").commit();else prefs.edit().putString("language",previous).commit();main(()->{invoke(activity,"showScreen",new Class<?>[0]);bind();});waitForIdleSync();}
 }
 private void syncGeometry(){
  try{
   Class<?> service=activity.getClassLoader().loadClass("com.fensoft.c4.SimulationService");Field text=service.getDeclaredField("captureSyncStatus"),retry=service.getDeclaredField("syncNeedsRetry");text.setAccessible(true);retry.setAccessible(true);String previous=(String)text.get(null);boolean previousRetry=retry.getBoolean(null);
   try{
    text.set(null,"SYNC SNAPSHOT A");retry.setBoolean(null,false);open("sync");final int[] height={0,0,0};main(()->{height[0]=find("settings-leaf-sync").getHeight();height[1]=((View)field(activity,"live")).getHeight();height[2]=((View)((View)field(activity,"syncRetry")).getParent()).getHeight();});
    main(()->{try{text.set(null,"SYNC LONG STATUS "+new String(new char[500]).replace('\0','W'));retry.setBoolean(null,true);}catch(Exception e){throw new AssertionError(e);}tick();});waitForIdleSync();main(()->check(find("settings-leaf-sync").getHeight()==height[0],"HA geometry "+height[0]+" -> "+find("settings-leaf-sync").getHeight()+"; text "+height[1]+" -> "+((View)field(activity,"live")).getHeight()+"; retry "+height[2]+" -> "+((View)((View)field(activity,"syncRetry")).getParent()).getHeight()));
    text.set(null,"SYNC SNAPSHOT A");open("sync_status");main(()->{try{text.set(null,"SYNC SNAPSHOT B");}catch(Exception e){throw new AssertionError(e);}tick();check(contents(find("settings-leaf-sync_status")).contains("SYNC SNAPSHOT A")&&!contents(find("settings-leaf-sync_status")).contains("SYNC SNAPSHOT B"),"Detailed sync snapshot stays stable while reading");});
   }finally{text.set(null,previous);retry.setBoolean(null,previousRetry);}
  }catch(Exception e){throw new AssertionError(e);}
 }
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle result=new Bundle();try{
  check(android.os.Build.PRODUCT.contains("sdk")||android.os.Build.FINGERPRINT.contains("generic"),"Emulator only");
  Intent intent=new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);activity=startActivitySync(intent);waitForIdleSync();
  main(()->{try{Field f=activity.getClass().getDeclaredField("page");f.setAccessible(true);f.set(activity,"R\u00e9glages");invoke(activity,"showScreen",new Class<?>[0]);}catch(Exception e){throw new AssertionError(e);}});waitForIdleSync();
  main(()->{panel=find("settings-panel");scroll=(ScrollView)find("settings-content-scroll");check(panel!=null&&scroll!=null,"Stable settings containers");View rail=find("settings-rail");check(rail instanceof ViewGroup&&((ViewGroup)rail).getChildCount()==7,"Exactly six families plus overview");if(activity.getResources().getConfiguration().fontScale<=1.2f)for(int n=0;n<((ViewGroup)rail).getChildCount();n++){View tab=((ViewGroup)rail).getChildAt(n);android.graphics.Rect visible=new android.graphics.Rect();check(tab.getGlobalVisibleRect(visible)&&visible.height()>=tab.getHeight(),"All seven navigation targets visible at head-unit height");}});
  final long[] initialLoad={0};main(()->initialLoad[0]=(Long)field(firmware(),"lastLoad"));open("esp_info");main(()->check(initialLoad[0]==(Long)field(firmware(),"lastLoad"),"Read-only ESP info must not prepare firmware or restart USB ownership"));
  for(String route:new String[]{"overview","vehicle_group","display_group","commands_group","connections_group","data_group","system_group","vehicle","favorites","appearance","dashboard","overlays","associations","voice","voice_preferences","plugins","can","sync","sync_status","sources","backup_save","backup_restore","exports","updates","android_updates","esp_firmware","esp_info","permissions","applications","diagnostics","about"}){
   open(route);main(()->{check(find("settings-leaf-"+route)!=null,"Reachable route: "+route);check(find("settings-panel")==panel&&find("settings-content-scroll")==scroll,"Route must retain shared shell");});
  }
  open("exports");main(()->{String t=contents(find("settings-leaf-exports"));check(t.contains("DBC")&&t.contains("CSV")&&t.contains("ZIP"),"Three distinct export formats");});
  open("backup_save");main(()->check(!contents(find("settings-leaf-backup_save")).contains("Annuler la derni\u00e8re restauration"),"Save leaf does not mix restore controls"));
  drafts();firmwareBack();searchAndVoice();apkStates();syncGeometry();locales();
  open("about");main(()->{scroll.scrollTo(0,200);});waitForIdleSync();final View[] stable={null};main(()->{stable[0]=find("settings-leaf-about");invoke(activity,"refreshLive",new Class<?>[]{org.json.JSONObject.class,long.class},new org.json.JSONObject(),System.currentTimeMillis());check(find("settings-leaf-about")==stable[0],"Status refresh never rebuilds leaf");});
  open("overview");result.putString("stream","PASS settings hub: complete routes, no implicit firmware preparation, stable shell, export separation, drafts/cursor/focus/scroll, recreation, external settings return, firmware Back, voice/global search, APK states/detach and five-language geometry");finish(Activity.RESULT_OK,result);
 }catch(Throwable failure){result.putString("stream","FAIL settings hub: "+failure);finish(Activity.RESULT_CANCELED,result);}}
}
