package com.fensoft.c4.canlayouttest;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Detached navigation/form tests. No real settings, firmware or CAN action is invoked. */
public final class CanSettingsLayoutInstrumentation extends Instrumentation {
 static final class FontActivity extends Activity {FontActivity(Context base){attachBaseContext(base);}}
 Activity activity;Class<?> type,stateType,snapshotType,actionsType;Object state,snapshot,actions;View layout;Method update;Object applied;int mutations;
 void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
 Class<?> cls(String name)throws Exception{return activity.getClassLoader().loadClass("com.fensoft.c4."+name);}
 Object make(Class<?> c)throws Exception{Constructor<?> ctor=c.getDeclaredConstructor();ctor.setAccessible(true);return ctor.newInstance();}
 void put(Object object,String key,Object value){try{Field f=object.getClass().getDeclaredField(key);f.setAccessible(true);f.set(object,value);}catch(Exception e){throw new AssertionError(e);}}
 Object get(Object object,String key){try{Field f=object.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(object);}catch(Exception e){throw new AssertionError(e);}}
 void call(Object object,String method){try{Method m=object.getClass().getDeclaredMethod(method);m.setAccessible(true);m.invoke(object);}catch(Exception e){throw new AssertionError(e);}}
 View view(String tag){View v=layout.findViewWithTag(tag);check(v!=null,"Missing "+tag);return v;}
 void click(String tag){check(view(tag).performClick(),"Cannot click "+tag);}
 void render(){try{update.invoke(layout,snapshot);}catch(Exception e){throw new AssertionError(e);}}
 View create()throws Exception{Constructor<?> ctor=type.getDeclaredConstructor(Activity.class,stateType,actionsType);ctor.setAccessible(true);return (View)ctor.newInstance(activity,state,actions);}
 void measure(int dp){int w=Math.round(dp*activity.getResources().getDisplayMetrics().density);layout.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));layout.layout(0,0,w,layout.getMeasuredHeight());}
 List<Integer> bounds(View v){int x=0,y=0;View p=v;while(p!=layout){x+=p.getLeft();y+=p.getTop();p=(View)p.getParent();}return Arrays.asList(x,y,v.getWidth(),v.getHeight());}
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle result=new Bundle();try{
  activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
  type=cls("CanSettingsLayout");stateType=cls("CanSettingsState");snapshotType=cls("CanSettingsLayout$Snapshot");actionsType=cls("CanSettingsLayout$Actions");state=make(stateType);snapshot=make(snapshotType);
  Class<?> optionsType=cls("CanConnectionOptions");Constructor<?> oc=optionsType.getDeclaredConstructor(String.class,String.class,int.class,String.class);oc.setAccessible(true);Object options=oc.newInstance("usb","10.0.0.2",29500,"");
  actions=Proxy.newProxyInstance(activity.getClassLoader(),new Class<?>[]{actionsType},(proxy,method,args)->{if(method.getName().equals("options"))return options;if(method.getName().equals("apply")){applied=args[0];mutations++;return null;}throw new AssertionError("Unexpected backend action "+method.getName());});
  Class<?> choice=cls("C5ReleaseCatalog$Choice");Constructor<?> cc=choice.getDeclaredConstructor(String.class,boolean.class);cc.setAccessible(true);put(state,"catalogue",Arrays.asList(cc.newInstance("1.0.0",true),cc.newInstance("0.1.1",false)));put(state,"catalogueTime",System.currentTimeMillis());
  put(snapshot,"connection","Connected");put(snapshot,"endpoint","USB / ESP32-C5");put(snapshot,"firmware","Ready");put(snapshot,"target","1.0.0");put(snapshot,"running","0.1.1");put(snapshot,"androidVersion","1.0.0");put(snapshot,"selection","");
  update=type.getDeclaredMethod("update",snapshotType);update.setAccessible(true);
  main(()->{try{layout=create();}catch(Exception e){throw new AssertionError(e);}render();
   String[] nav={"can-nav-connection","can-nav-firmware","can-nav-diagnostics"};
   for(int width:new int[]{620,340}){measure(width);int height=layout.getHeight();Map<String,View> controls=new HashMap<>();Map<String,List<Integer>> positions=new HashMap<>();for(String tag:nav){controls.put(tag,view(tag));positions.put(tag,bounds(view(tag)));}
    check(height<=Math.round(360*activity.getResources().getDisplayMetrics().density),"Summary exceeds K706 viewport");
    for(String message:new String[]{"","Reconnecting...","Long error\nsecond line\nthird line","Updating 100 %"}){put(snapshot,"connection",message);put(snapshot,"firmware",message);put(snapshot,"busy",true);render();measure(width);check(layout.getHeight()==height,"Summary resizes");for(String tag:nav){check(view(tag)==controls.get(tag),"Summary rebuilt");check(bounds(view(tag)).equals(positions.get(tag)),"Summary control moved");}}
   }
   check(layout.findViewWithTag("can-key-test")==null&&layout.findViewWithTag("can-archive-export")==null,"Tools leaked onto summary");
   put(snapshot,"busy",false);render();click("can-nav-connection");measure(620);click("can-config-tcp");
   EditText host=(EditText)view("can-config-host"),port=(EditText)view("can-config-port");host.setText("10.0.0.23");port.setText("30000");host.requestFocus();host.setSelection(4);
   for(int n=0;n<12;n++){put(snapshot,"connection","Live status "+n);render();measure(620);check(view("can-config-host")==host,"Editor rebuilt on polling");check(host.getText().toString().equals("10.0.0.23")&&host.getSelectionStart()==4,"Typing/cursor lost on polling");}
   call(layout,"saveDraft");try{View previous=layout;layout=create();render();measure(620);check(get(state,"route").equals("connection"),"Route lost during refresh");check(((EditText)view("can-config-host")).getText().toString().equals("10.0.0.23"),"Draft lost during refresh");check(((EditText)view("can-config-host")).getSelectionStart()==4,"Cursor lost on refresh");check(layout!=previous,"Test must recreate layout");}catch(Exception e){throw new AssertionError(e);}
   try{Bundle saved=new Bundle();Method save=stateType.getDeclaredMethod("save",Bundle.class);save.setAccessible(true);save.invoke(state,saved);Object restored=make(stateType);Method restore=stateType.getDeclaredMethod("restore",Bundle.class);restore.setAccessible(true);restore.invoke(restored,saved);check(get(restored,"route").equals("connection")&&get(restored,"host").equals("10.0.0.23")&&((Integer)get(restored,"hostCursor"))==4,"Saved-instance draft/route/cursor not restored");}catch(Exception e){throw new AssertionError(e);}
   click("can-apply");check(applied!=null&&get(applied,"host").equals("10.0.0.23")&&((Integer)get(applied,"port"))==30000,"Apply did not use validated draft");check(mutations==1,"Navigation/polling mutated settings");
   click("can-back");click("can-nav-firmware");check(layout.findViewWithTag("firmware-automatic")==null,"Firmware checkbox remains");click("can-versions");
   check(!view("firmware-choice-0.1.1").isEnabled(),"Unavailable release selectable");view("firmware-choice-0.1.1").performClick();check(mutations==1,"Unavailable release mutated settings");
   click("can-back");check(get(state,"route").equals("firmware"),"Versions Back must return to firmware");click("can-back");click("can-nav-diagnostics");view("can-key-test");view("can-archive-export");
   put(snapshot,"busy",true);render();check(!view("can-key-test").isEnabled()&&!view("can-archive-export").isEnabled(),"Maintenance actions enabled while flashing");
  });
  // Read-only integration: diagnostics must already exist in the overview snapshot.
  main(()->{try{
   put(state,"route","overview");layout=create();
   Class<?> service=cls("SimulationService");Field field=service.getDeclaredField("canBridge");field.setAccessible(true);Object bridge=field.get(null);check(bridge!=null,"CAN service unavailable");Method refresh=bridge.getClass().getDeclaredMethod("refreshSettings",View.class);refresh.setAccessible(true);refresh.invoke(bridge,layout);
   Object model=get(layout,"model");check(((String[][])get(model,"connectionInfo")).length>0&&((String[][])get(model,"firmwareInfo")).length>0,"Diagnostics rows missing before navigation");
   click("can-nav-diagnostics");measure(620);List<Integer> before=bounds(view("can-archive-export"));refresh.invoke(bridge,layout);measure(620);check(bounds(view("can-archive-export")).equals(before),"Diagnostics tools jumped on first poll");
  }catch(Exception e){throw new AssertionError(e);}});
  // Scaled resources are local to a detached context, never a device setting.
  main(()->{try{
   android.content.res.Configuration config=new android.content.res.Configuration(activity.getResources().getConfiguration());config.fontScale=1.8f;Activity larger=new FontActivity(activity.createConfigurationContext(config));
   Class<?> rowType=cls("CanSettingsWidgets$Row");Constructor<?> rc=rowType.getDeclaredConstructor(Activity.class,String.class,String.class,Runnable.class,int.class);rc.setAccessible(true);ViewGroup row=(ViewGroup)rc.newInstance(larger,"font-test","Firmware",(Runnable)()->{},88);
   int width=Math.round(620*activity.getResources().getDisplayMetrics().density);row.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));row.layout(0,0,width,row.getMeasuredHeight());ViewGroup labels=(ViewGroup)row.getChildAt(0);
   for(int n=0;n<labels.getChildCount();n++){TextView text=(TextView)labels.getChildAt(n);if(text.getVisibility()==View.VISIBLE)check(text.getHeight()>=text.getLineHeight(),"Large-font row text clipped");}
  }catch(Exception e){throw new AssertionError(e);}});
  result.putString("stream","PASS stable CAN subpages: summary geometry, navigation/back, draft/cursor during polling and refresh, disabled releases, scoped tools, busy locks\n");finish(Activity.RESULT_OK,result);
 }catch(Throwable failure){result.putString("stream","FAIL "+failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
