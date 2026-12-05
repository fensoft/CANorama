package com.fensoft.c4.widgettest;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicReference;

/** Real chooser clicks and independent widget/theme/wallpaper persistence. */
public final class WidgetUiInstrumentation extends Instrumentation {
    private Activity activity;
    private void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    private Object invoke(Object o,String name){try{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}catch(Exception e){throw new AssertionError(e);}}
    private Object field(Object o,String name){try{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new AssertionError(e);}}
    private Object style(){try{Class<?> type=activity.getClassLoader().loadClass("com.fensoft.c4.WidgetUi");Method m=type.getDeclaredMethod("current",Context.class);m.setAccessible(true);return m.invoke(null,activity);}catch(Exception e){throw new AssertionError(e);}}
    private void page(String page){main(()->{try{Field f=activity.getClass().getDeclaredField("page");f.setAccessible(true);f.set(activity,page);invoke(activity,"showScreen");}catch(Exception e){throw new AssertionError(e);}});waitForIdleSync();}
    private View find(View v,String prefix){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(prefix))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=find(g.getChildAt(i),prefix);if(r!=null)return r;}}return null;}
    private void click(View v){check(v!=null,"Missing settings control");View target=v;while(target!=null&&!target.isClickable())target=(target.getParent() instanceof View)?(View)target.getParent():null;check(target!=null&&target.performClick(),"Cannot click view");}
    private AccessibilityNodeInfo node(AccessibilityNodeInfo root,String description){if(root==null)return null;if(description.equals(String.valueOf(root.getContentDescription())))return root;for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo n=node(root.getChild(i),description);if(n!=null)return n;}return null;}
    private boolean scroll(AccessibilityNodeInfo root){if(root==null)return false;if(root.isScrollable()&&root.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true;for(int i=0;i<root.getChildCount();i++)if(scroll(root.getChild(i)))return true;return false;}
    private void choose(String action,String description){
        main(()->click(find(activity.getWindow().getDecorView(),action)));waitForIdleSync();SystemClock.sleep(250);
        for(int i=0;i<25;i++){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow(),tile=node(root,description);if(tile!=null&&tile.isVisibleToUser()&&tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)){waitForIdleSync();SystemClock.sleep(300);return;}scroll(root);SystemClock.sleep(120);waitForIdleSync();}
        throw new AssertionError("Tile not reachable: "+description);
    }
    private void screenshot(String name)throws Exception{SystemClock.sleep(500);Bitmap bitmap=getUiAutomation().takeScreenshot();check(bitmap!=null,"Screenshot");File directory=new File(getTargetContext().getExternalFilesDir(null),"widget-previews");directory.mkdirs();try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();SharedPreferences prefs=getTargetContext().getSharedPreferences("MainActivity",0);String[] keys={"dashboard_widgets","dashboard_theme","dashboard_background","settings_category"};String[] previous=new String[keys.length];for(int i=0;i<keys.length;i++)previous[i]=prefs.getString(keys[i],null);boolean oldOverride=prefs.getBoolean("theme_wallpaper_override",false);
        try{
            activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
            Object state=field(activity,"settingsState");Field category=state.getClass().getDeclaredField("category");category.setAccessible(true);main(()->{try{category.set(state,"appearance");}catch(Exception e){throw new AssertionError(e);}});page("Réglages");
            Class<?> widgets=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardWidgets");Field all=widgets.getDeclaredField("ALL");all.setAccessible(true);Object[] styles=(Object[])all.get(null);check(styles.length==5,"Five widget styles");
            choose("Choisir un thème","Thème : Ivoire Classique");
            for(Object entry:styles){String id=(String)field(entry,"id"),name=(String)field(entry,"name");
                prefs.edit().putString("dashboard_background","midnight").putBoolean("theme_wallpaper_override",true).commit();main(()->invoke(activity,"showScreen"));waitForIdleSync();String theme=prefs.getString("dashboard_theme",null);
                choose("Choisir les widgets","Widgets : "+name);
                check(id.equals(prefs.getString("dashboard_widgets",null)),"Persisted widget "+id);check(theme.equals(prefs.getString("dashboard_theme",null)),"Widget changed palette");check("midnight".equals(prefs.getString("dashboard_background",null))&&prefs.getBoolean("theme_wallpaper_override",false),"Widget changed wallpaper");
                choose("Choisir un thème","Thème : Bleu Nuit");check(id.equals(prefs.getString("dashboard_widgets",null)),"Theme changed widget "+id);
                page("Trajet");main(()->check(field(style(),"id").equals(id),"Dashboard widget "+id));screenshot(id+"-dark");page("Réglages");
                choose("Choisir un thème","Thème : Ivoire Classique");check(id.equals(prefs.getString("dashboard_widgets",null)),"Light theme changed widget");page("Trajet");screenshot(id+"-light");page("Réglages");
            }
            // Exercise the real dashboard with no measurements without touching the service or CAN data.
            Handler handler=(Handler)field(activity,"handler");Runnable tick=(Runnable)field(activity,"tick");
            @SuppressWarnings("unchecked") java.util.List<Object> history=(java.util.List<Object>)field(activity,"history");java.util.List<Object> saved=new java.util.ArrayList<>(history);
            try{
                Class<?> sample=activity.getClassLoader().loadClass("com.fensoft.c4.MainActivity$Sample");Constructor<?> constructor=sample.getDeclaredConstructor(long.class,double.class,double.class,double.class,double.class);constructor.setAccessible(true);Object unknown=constructor.newInstance(System.currentTimeMillis(),Double.NaN,Double.NaN,Double.NaN,Double.NaN);
                main(()->{handler.removeCallbacks(tick);history.clear();history.add(unknown);});
                for(Object entry:styles){String id=(String)field(entry,"id");prefs.edit().putString("dashboard_widgets",id).commit();page("Trajet");main(()->invoke(activity,"refreshTheme"));screenshot(id+"-unknown");}
            }finally{main(()->{history.clear();history.addAll(saved);handler.post(tick);});}
            prefs.edit().putString("dashboard_widgets","segments").commit();page("Réglages");
            AtomicReference<Activity> recreated=new AtomicReference<>();Application.ActivityLifecycleCallbacks callbacks=new Application.ActivityLifecycleCallbacks(){public void onActivityResumed(Activity a){if(a!=activity&&a.getClass()==activity.getClass())recreated.set(a);}public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}};
            activity.getApplication().registerActivityLifecycleCallbacks(callbacks);main(()->activity.recreate());for(int i=0;i<50&&recreated.get()==null;i++)SystemClock.sleep(100);check(recreated.get()!=null,"Recreated");activity=recreated.get();waitForIdleSync();check(field(style(),"id").equals("segments"),"Widget survives recreation");activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);
            prefs.edit().putString("dashboard_widgets","unknown-widget").commit();main(()->{invoke(activity,"refreshTheme");check(field(style(),"id").equals("history"),"Invalid widget fallback");});
            result.putString("stream","PASS five widget tiles, independent themes/wallpapers, dark/light/unknown rendering, persistence and recreation\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){result.putString("stream","FAIL "+failure+"\n");finish(Activity.RESULT_CANCELED,result);}
        finally{SharedPreferences.Editor editor=prefs.edit().putBoolean("theme_wallpaper_override",oldOverride);for(int i=0;i<keys.length;i++){if(previous[i]==null)editor.remove(keys[i]);else editor.putString(keys[i],previous[i]);}editor.commit();if(activity!=null)main(()->invoke(activity,"refreshTheme"));}
    }
}
