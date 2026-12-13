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
    private void open(String route){main(()->{try{View panel=root().findViewWithTag("settings-panel");java.lang.reflect.Method method=panel.getClass().getDeclaredMethod("navigate",String.class);method.setAccessible(true);method.invoke(panel,route);}catch(Exception e){throw new AssertionError(e);}});waitForIdleSync();}
    private int scrollY(ScrollView scroll){final int[] result={0};main(()->result[0]=scroll.getScrollY());return result[0];}
    private boolean textContains(View view,String value){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(value))return true;
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)if(textContains(g.getChildAt(i),value))return true;}
        return false;
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();android.content.SharedPreferences language=getTargetContext().getSharedPreferences("canorama_i18n",0);String previousLanguage=language.getString("language",null);language.edit().putString("language","fr").commit();try{
        Intent launch=new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        activity=startActivitySync(launch);waitForIdleSync();click("Réglages");
        final View[] panel={null};final ScrollView[] content={null};
        main(()->{panel[0]=root().findViewWithTag("settings-panel");check(panel[0]!=null,"Missing left settings categories");content[0]=(ScrollView)root().findViewWithTag("settings-content-scroll");check(content[0]!=null,"Missing independent settings content scroll");});
        for(String category:new String[]{"Résumé","Véhicule","Écran","Commandes","Connexions","Données","Système"}){
            click("Catégorie : "+category);main(()->check(find(root(),"Catégorie : "+category).isSelected(),"Selected category not exposed"));
        }
        open("sync");
        main(()->{
            check(find(root(),"Enregistrer et envoyer la capture CAN")==null,"Capture action duplicated in sync settings");
            check(find(root(),"Annuler les envois CAN en attente")==null,"Cancellation exposed outside advanced options");
            check(find(root(),"Synchroniser maintenant")==null,"Unconditional synchronization action remains");
            try{
                Class<?> service=activity.getClassLoader().loadClass("com.fensoft.c4.SimulationService");
                java.lang.reflect.Field retry=service.getDeclaredField("syncNeedsRetry");retry.setAccessible(true);
                boolean previous=retry.getBoolean(null);
                try{
                    retry.setBoolean(null,false);refreshActivity();
                    check(find(root(),"Réessayer").getVisibility()==View.INVISIBLE,"Retry visible without failure");
                    retry.setBoolean(null,true);refreshActivity();
                    check(find(root(),"Réessayer").getVisibility()==View.VISIBLE,"Retry missing after failure");
                    retry.setBoolean(null,false);refreshActivity();
                    check(find(root(),"Réessayer").getVisibility()==View.INVISIBLE,"Retry remains after recovery");
                }finally{retry.setBoolean(null,previous);refreshActivity();}
            }catch(Exception e){throw new AssertionError(e);}
        });
        click("Envois CAN en attente");
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);waitForIdleSync();
        open("diagnostics");
        main(()->content[0].scrollTo(0,10000));waitForIdleSync();SystemClock.sleep(250);
        // The compact CAN page may legitimately fit without scrolling.
        int before=scrollY(content[0]);
        click("Tester les sorties KEY");
        main(()->{try{
            Class<?> service=activity.getClassLoader().loadClass("com.fensoft.c4.SimulationService");java.lang.reflect.Field bridgeField=service.getDeclaredField("canBridge");bridgeField.setAccessible(true);Object bridge=bridgeField.get(null);java.lang.reflect.Field overlayField=bridge.getClass().getDeclaredField("keyTestOverlay");overlayField.setAccessible(true);Object overlay=overlayField.get(bridge);java.lang.reflect.Field viewField=overlay.getClass().getDeclaredField("panel");viewField.setAccessible(true);View floating=(View)viewField.get(overlay);check(floating!=null&&floating.isAttachedToWindow(),"KEY overlay attached");View close=find(floating,"Fermer le test KEY");check(close!=null&&close.performClick(),"Close KEY overlay without pressing outputs");
        }catch(Exception e){throw new AssertionError(e);}});waitForIdleSync();
        main(()->{check(root().findViewWithTag("settings-panel")==panel[0],"Action replaced settings panel");check(root().findViewWithTag("settings-content-scroll")==content[0],"Action replaced ScrollView");check(find(root(),"Catégorie : Système").isSelected(),"Action lost selected category");});
        check(Math.abs(scrollY(content[0])-before)<=2,"Action reset scroll: "+before+" -> "+scrollY(content[0]));
        java.lang.reflect.Field shortcutField=activity.getClass().getDeclaredField("shortcuts");shortcutField.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.List<String> shortcuts=(java.util.List<String>)shortcutField.get(activity);
        String temporaryShortcut="{\"page\":\"Entretien\",\"label\":\"Settings UI regression shortcut\"}";
        try{
            main(()->{shortcuts.add(temporaryShortcut);refreshActivity();});waitForIdleSync();
            main(()->{check(find(root(),"Settings UI regression shortcut")!=null,"Added shortcut not rendered while Settings is open");check(root().findViewWithTag("settings-panel")==panel[0],"Shortcut update replaced settings");});
        }finally{main(()->{shortcuts.remove(temporaryShortcut);refreshActivity();});waitForIdleSync();}
        main(()->check(find(root(),"Settings UI regression shortcut")==null,"Deleted shortcut remains clickable"));
        open("vehicle");open("diagnostics");SystemClock.sleep(250);waitForIdleSync();
        check(Math.abs(scrollY(content[0])-before)<=2,"Category switch lost scroll");
        open("appearance");
        AtomicReference<Activity> recreated=new AtomicReference<>();
        android.app.Application.ActivityLifecycleCallbacks callbacks=new android.app.Application.ActivityLifecycleCallbacks(){
            public void onActivityResumed(Activity a){if(a!=activity&&a.getClass().getName().equals("com.fensoft.c4.MainActivity"))recreated.set(a);}
            public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}
        };
        activity.getApplication().registerActivityLifecycleCallbacks(callbacks);main(()->activity.recreate());
        for(int i=0;i<50&&recreated.get()==null;i++)SystemClock.sleep(100);
        check(recreated.get()!=null,"Activity did not recreate");activity=recreated.get();waitForIdleSync();
        main(()->check(find(root(),"Catégorie : Écran")!=null&&find(root(),"Catégorie : Écran").isSelected(),"Recreation lost settings category"));
        activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);
        result.putString("stream","PASS settings sidebar, KEY overlay preserves view/scroll, category switch and recreation\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable failure){result.putString("stream","FAIL "+failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}finally{if(previousLanguage==null)language.edit().remove("language").commit();else language.edit().putString("language",previousLanguage).commit();}}
}
