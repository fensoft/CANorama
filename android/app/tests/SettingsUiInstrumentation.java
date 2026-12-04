package com.fensoft.c4.settingstest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.atomic.AtomicReference;

/** Real on-device regression: settings action refresh must retain navigation and scroll. */
public final class SettingsUiInstrumentation extends Instrumentation {
    private Activity activity;
    private void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();super.runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    private void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private View find(View view,String description){
        if(description.equals(String.valueOf(view.getContentDescription())))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),description);if(found!=null)return found;}}
        return null;
    }
    private View root(){return activity.getWindow().getDecorView();}
    private void refreshActivity(){try{java.lang.reflect.Method method=activity.getClass().getDeclaredMethod("showScreen");method.setAccessible(true);method.invoke(activity);}catch(Exception e){throw new AssertionError(e);}}
    private String accessible(AccessibilityNodeInfo node,int depth){if(node==null)return "<null>";if(depth>6)return "";StringBuilder out=new StringBuilder("["+node.getClassName()+":"+node.getText()+":"+node.getContentDescription()+"]");for(int i=0;i<node.getChildCount();i++)out.append(accessible(node.getChild(i),depth+1));return out.toString();}
    private void click(String description){main(()->{View v=find(root(),description);check(v!=null,"Missing control: "+description);check(v.performClick(),"Cannot click "+description);});waitForIdleSync();}
    private int scrollY(ScrollView scroll){final int[] result={0};main(()->result[0]=scroll.getScrollY());return result[0];}
    private boolean textContains(View view,String value){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(value))return true;
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)if(textContains(g.getChildAt(i),value))return true;}
        return false;
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        Intent launch=new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity=startActivitySync(launch);waitForIdleSync();click("Réglages");
        final View[] panel={null};final ScrollView[] content={null};
        main(()->{panel[0]=root().findViewWithTag("settings-panel");check(panel[0]!=null,"Missing left settings categories");content[0]=(ScrollView)root().findViewWithTag("settings-content-scroll");check(content[0]!=null,"Missing independent settings content scroll");});
        for(String category:new String[]{"Liaison CAN","Véhicule et DBC","Apparence","Synchronisation","Autorisations","Applications"}){
            click("Catégorie : "+category);main(()->check(find(root(),"Catégorie : "+category).isSelected(),"Selected category not exposed"));
        }
        click("Catégorie : Liaison CAN");
        main(()->content[0].scrollTo(0,10000));waitForIdleSync();SystemClock.sleep(250);
        int before=scrollY(content[0]);check(before>0,"CAN test must exercise a scrolled pane");
        click("Tester les sorties KEY (0–15)");
        boolean chosen=false;
        for(int attempt=0;attempt<20&&!chosen;attempt++){
            AccessibilityNodeInfo window=getUiAutomation().getRootInActiveWindow();
            if(window!=null)for(AccessibilityNodeInfo node:window.findAccessibilityNodeInfosByText("0"))if("0".equals(String.valueOf(node.getText()))){
                android.graphics.Rect bounds=new android.graphics.Rect();node.getBoundsInScreen(bounds);
                if(!bounds.isEmpty()){long now=SystemClock.uptimeMillis();android.view.MotionEvent down=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.centerY(),0);android.view.MotionEvent up=android.view.MotionEvent.obtain(now,now+50,android.view.MotionEvent.ACTION_UP,bounds.centerX(),bounds.centerY(),0);try{sendPointerSync(down);sendPointerSync(up);chosen=true;}finally{down.recycle();up.recycle();}}
                if(chosen)break;
            }
            if(!chosen)SystemClock.sleep(100);
        }
        check(chosen,"Cannot choose KEY0: "+accessible(getUiAutomation().getRootInActiveWindow(),0));
        boolean done=false;for(int i=0;i<40;i++){SystemClock.sleep(100);waitForIdleSync();final boolean[] value={false};main(()->value[0]=textContains(root(),"KEY appliqué : 0"));if(value[0]){done=true;break;}}
        check(done,"KEY0 action did not complete (start Windows CAN and connect Android)");
        main(()->{check(root().findViewWithTag("settings-panel")==panel[0],"Action replaced settings panel");check(root().findViewWithTag("settings-content-scroll")==content[0],"Action replaced ScrollView");check(find(root(),"Catégorie : Liaison CAN").isSelected(),"Action lost selected category");});
        check(Math.abs(scrollY(content[0])-before)<=2,"Action reset scroll: "+before+" -> "+scrollY(content[0]));
        java.lang.reflect.Field shortcutField=activity.getClass().getDeclaredField("shortcuts");shortcutField.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.List<String> shortcuts=(java.util.List<String>)shortcutField.get(activity);
        String temporaryShortcut="{\"page\":\"Mesures\",\"label\":\"Settings UI regression shortcut\"}";
        try{
            main(()->{shortcuts.add(temporaryShortcut);refreshActivity();});waitForIdleSync();
            main(()->{check(find(root(),"Settings UI regression shortcut")!=null,"Added shortcut not rendered while Settings is open");check(root().findViewWithTag("settings-panel")==panel[0],"Shortcut update replaced settings");});
        }finally{main(()->{shortcuts.remove(temporaryShortcut);refreshActivity();});waitForIdleSync();}
        main(()->check(find(root(),"Settings UI regression shortcut")==null,"Deleted shortcut remains clickable"));
        click("Catégorie : Véhicule et DBC");click("Catégorie : Liaison CAN");SystemClock.sleep(250);waitForIdleSync();
        check(Math.abs(scrollY(content[0])-before)<=2,"Category switch lost scroll");
        click("Catégorie : Apparence");
        AtomicReference<Activity> recreated=new AtomicReference<>();
        android.app.Application.ActivityLifecycleCallbacks callbacks=new android.app.Application.ActivityLifecycleCallbacks(){
            public void onActivityResumed(Activity a){if(a!=activity&&a.getClass().getName().equals("com.fensoft.c4.MainActivity"))recreated.set(a);}
            public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}
        };
        activity.getApplication().registerActivityLifecycleCallbacks(callbacks);main(()->activity.recreate());
        for(int i=0;i<50&&recreated.get()==null;i++)SystemClock.sleep(100);
        check(recreated.get()!=null,"Activity did not recreate");activity=recreated.get();waitForIdleSync();
        main(()->check(find(root(),"Catégorie : Apparence")!=null&&find(root(),"Catégorie : Apparence").isSelected(),"Recreation lost settings category"));
        activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);
        result.putString("stream","PASS settings sidebar, KEY action preserves view/scroll, category switch and recreation\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable failure){result.putString("stream","FAIL "+failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
