package com.fensoft.c4.themetest;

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

/** Exercises actual theme tiles, not only preference writes. Restores original preferences. */
public final class ThemeUiInstrumentation extends Instrumentation {
    private Activity activity;
    private void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    private Object invoke(Object o,String name){try{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(o);}catch(Exception e){throw new AssertionError(e);}}
    private Object field(Object o,String name){try{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new AssertionError(e);}}
    private void page(String page){main(()->{try{Field f=activity.getClass().getDeclaredField("page");f.setAccessible(true);f.set(activity,page);invoke(activity,"showScreen");}catch(Exception e){throw new AssertionError(e);}});waitForIdleSync();}
    private View find(View v,String prefix){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(prefix))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=find(g.getChildAt(i),prefix);if(r!=null)return r;}}return null;}
    private void click(View v){check(v!=null,"Missing view");View target=v;while(target!=null&&!target.isClickable())target=(target.getParent() instanceof View)?(View)target.getParent():null;check(target!=null&&target.performClick(),"Cannot click view");}
    private AccessibilityNodeInfo node(AccessibilityNodeInfo root,String description){if(root==null)return null;if(description.equals(String.valueOf(root.getContentDescription())))return root;for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo n=node(root.getChild(i),description);if(n!=null)return n;}return null;}
    private boolean scroll(AccessibilityNodeInfo root){if(root==null)return false;if(root.isScrollable()&&root.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))return true;for(int i=0;i<root.getChildCount();i++)if(scroll(root.getChild(i)))return true;return false;}
    private void choose(String name){
        main(()->click(find(activity.getWindow().getDecorView(),"Choisir un thème")));waitForIdleSync();
        for(int i=0;i<30;i++){
            AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow(),tile=node(root,"Thème : "+name);
            if(tile!=null&&tile.isVisibleToUser()&&tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)){waitForIdleSync();return;}
            scroll(root);SystemClock.sleep(120);waitForIdleSync();
        }
        throw new AssertionError("Theme tile not reachable: "+name);
    }
    private void screenshot(String name)throws Exception{SystemClock.sleep(500);Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"Screenshot");File directory=new File(getTargetContext().getExternalFilesDir(null),"theme-previews");directory.mkdirs();try(FileOutputStream out=new FileOutputStream(new File(directory,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();SharedPreferences prefs=getTargetContext().getSharedPreferences("MainActivity",0);String previous=prefs.getString("dashboard_theme",null),oldCategory=prefs.getString("settings_category","can");boolean oldOverride=prefs.getBoolean("theme_wallpaper_override",false);
        try{
            activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
            Class<?> themes=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardThemes");Field all=themes.getDeclaredField("ALL");all.setAccessible(true);Object[] palettes=(Object[])all.get(null);check(palettes.length==28,"Twenty existing plus eight RT3 themes");
            prefs.edit().putString("settings_category","appearance").commit();Object state=field(activity,"settingsState");Field category=state.getClass().getDeclaredField("category");category.setAccessible(true);main(()->{try{category.set(state,"appearance");}catch(Exception e){throw new AssertionError(e);}});page("Réglages");
            for(Object palette:palettes){String id=(String)field(palette,"id"),name=(String)field(palette,"name");choose(name);check(id.equals(prefs.getString("dashboard_theme",null)),"Persisted "+id);check(!prefs.getBoolean("theme_wallpaper_override",true),"Reset wallpaper override "+id);
                main(()->{TextView heading=(TextView)find(activity.getWindow().getDecorView(),"Réglages");check(heading!=null&&heading.getCurrentTextColor()==(Integer)field(palette,"text"),"Settings recolored "+id);View panel=activity.getWindow().getDecorView().findViewWithTag("settings-panel");check(panel!=null,"Settings retained "+id);
                    java.util.Map<?,?> tabs=(java.util.Map<?,?>)field(panel,"tabs");View unselected=(View)tabs.get("can");android.graphics.drawable.RippleDrawable ripple=(android.graphics.drawable.RippleDrawable)unselected.getBackground();android.graphics.drawable.GradientDrawable surface=(android.graphics.drawable.GradientDrawable)ripple.getDrawable(0);check(surface.getColor().getDefaultColor()==android.graphics.Color.TRANSPARENT,"Unselected rail must stay transparent "+id);
                });
                page("Trajet");main(()->check(field(invoke(activity,"theme"),"id").equals(id),"Dashboard palette "+id));screenshot(id);page("Réglages");
            }
            AtomicReference<Activity> recreated=new AtomicReference<>();Application.ActivityLifecycleCallbacks callbacks=new Application.ActivityLifecycleCallbacks(){public void onActivityResumed(Activity a){if(a!=activity&&a.getClass()==activity.getClass())recreated.set(a);}public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}};
            activity.getApplication().registerActivityLifecycleCallbacks(callbacks);main(()->activity.recreate());for(int i=0;i<50&&recreated.get()==null;i++)SystemClock.sleep(100);check(recreated.get()!=null,"Recreated");activity=recreated.get();waitForIdleSync();check(field(invoke(activity,"theme"),"id").equals("rt3-technical"),"Theme survives recreation");activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);
            prefs.edit().putString("dashboard_theme","unknown-theme").commit();main(()->{invoke(activity,"refreshTheme");check(field(invoke(activity,"theme"),"id").equals("legacy"),"Invalid preference fallback");});
            result.putString("stream","PASS 28 actual theme tiles, settings colors, dashboard rendering, persistence, recreation and fallback\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){result.putString("stream","FAIL "+failure+"\n");finish(Activity.RESULT_CANCELED,result);}
        finally{SharedPreferences.Editor editor=prefs.edit().putBoolean("theme_wallpaper_override",oldOverride).putString("settings_category",oldCategory);if(previous==null)editor.remove("dashboard_theme");else editor.putString("dashboard_theme",previous);editor.commit();if(activity!=null)main(()->{invoke(activity,"refreshTheme");});}
    }
}
