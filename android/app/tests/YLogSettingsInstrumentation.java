package com.fensoft.c4.ylogtest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.CheckBox;
import java.util.concurrent.atomic.AtomicReference;

/** Emulator-only: exercise immediate cleanup and persistent startup opt-in. */
public final class YLogSettingsInstrumentation extends Instrumentation {
    private Activity activity;
    private void main(Runnable action){
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{action.run();}catch(Throwable failure){error.set(failure);}});
        if(error.get()!=null)throw new AssertionError(error.get());
    }
    private View find(View view,String description){
        if(description.equals(String.valueOf(view.getContentDescription())))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),description);if(found!=null)return found;}}
        return null;
    }
    private boolean text(View view,String value){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(value))return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(text(group.getChildAt(i),value))return true;}
        return false;
    }
    private void click(String description){main(()->{
        View view=find(activity.getWindow().getDecorView(),description);
        if(view==null)throw new AssertionError("Missing action: "+description);
        view.performClick();
    });waitForIdleSync();}
    private void restoredStartup(boolean newProcess) throws Exception {
        Class<?> settings=Class.forName("com.fensoft.c4.YLogSettings",true,activity.getClassLoader());
        java.lang.reflect.Field message=settings.getDeclaredField("lastMessage");message.setAccessible(true);
        java.lang.reflect.Field handled=settings.getDeclaredField("startupHandled");handled.setAccessible(true);
        java.lang.reflect.Method startup=settings.getDeclaredMethod("applyAtStartup",android.content.Context.class,boolean.class);startup.setAccessible(true);
        main(()->{try{
            message.set(null,"Restoration marker");
            if(newProcess)handled.setBoolean(null,false);
            startup.invoke(null,activity,true);
        }catch(Exception e){throw new AssertionError(e);}});
        boolean ran=false;
        for(int i=0;i<50;i++){
            final boolean[] done={false};main(()->{try{done[0]=message.get(null).toString().contains("Commande YLog absente ou inaccessible");}catch(Exception e){throw new AssertionError(e);}});
            if(done[0]){ran=true;break;}
            if(!newProcess&&i>=3)break;
            SystemClock.sleep(100);
        }
        if(ran!=newProcess)throw new AssertionError("Incorrect cleanup on saved-state restoration, newProcess="+newProcess);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        if(!android.os.Build.FINGERPRINT.contains("generic")&&!android.os.Build.MODEL.contains("sdk"))throw new AssertionError("Emulator only");
        if(new java.io.File("/system/bin/ylogctl").exists())throw new AssertionError("Requires an emulator without manufacturer YLog");
        activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();click("Réglages");click("Catégorie : Applications");
        final String label="Arrêter et nettoyer les logs YLog au démarrage de l’appli (et maintenant)";
        main(()->{View toggle=find(activity.getWindow().getDecorView(),label);if(!(toggle instanceof CheckBox))throw new AssertionError("Missing startup checkbox");if(((CheckBox)toggle).isChecked())toggle.performClick();});
        click(label);
        boolean failed=false;
        for(int i=0;i<50;i++){
            final boolean[] found={false};main(()->found[0]=text(activity.getWindow().getDecorView(),"Commande YLog absente ou inaccessible"));
            if(found[0]){failed=true;break;}SystemClock.sleep(100);
        }
        if(!failed)throw new AssertionError("Missing honest unsupported-device result");
        main(()->{if(!getTargetContext().getSharedPreferences("ylog_maintenance",0).getBoolean("enabled",false))throw new AssertionError("Startup choice not saved");});
        click("Catégorie : Autorisations");click("Catégorie : Applications");
        main(()->{if(!text(activity.getWindow().getDecorView(),"Commande YLog absente ou inaccessible"))throw new AssertionError("Navigation lost operation result");});
        main(()->{CheckBox toggle=(CheckBox)find(activity.getWindow().getDecorView(),label);if(!toggle.isChecked())throw new AssertionError("Navigation lost startup opt-in");});
        // A fresh Activity launch must execute cleanup again, not just retain the previous result.
        main(()->{
            try{Class<?> settings=Class.forName("com.fensoft.c4.YLogSettings",true,activity.getClassLoader());java.lang.reflect.Field message=settings.getDeclaredField("lastMessage");message.setAccessible(true);message.set(null,"Previous result marker");}
            catch(Exception e){throw new AssertionError(e);}
            activity.finish();
        });waitForIdleSync();
        activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();click("Réglages");click("Catégorie : Applications");
        boolean startupRan=false;
        for(int i=0;i<50;i++){
            final boolean[] found={false};main(()->found[0]=text(activity.getWindow().getDecorView(),"Commande YLog absente ou inaccessible"));
            if(found[0]){startupRan=true;break;}SystemClock.sleep(100);
        }
        if(!startupRan)throw new AssertionError("Startup did not execute cleanup");
        restoredStartup(false); // Configuration recreation in the same process does not repeat it.
        restoredStartup(true);  // Restoring a task in a new process must still clean.
        click(label);
        main(()->{if(getTargetContext().getSharedPreferences("ylog_maintenance",0).getBoolean("enabled",true))throw new AssertionError("Opt-out not saved");});
        main(()->activity.finish());waitForIdleSync();
        activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();click("Réglages");click("Catégorie : Applications");SystemClock.sleep(300);waitForIdleSync();
        main(()->{
            if(!text(activity.getWindow().getDecorView(),"Nettoyage automatique désactivé"))throw new AssertionError("Opt-out did not prevent startup cleanup");
            if(((CheckBox)find(activity.getWindow().getDecorView(),label)).isChecked())throw new AssertionError("Opt-out lost on restart");
        });
        result.putString("stream","PASS YLog settings checkbox, immediate cleanup, saved startup and opt-out\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable failure){result.putString("stream","FAIL "+failure+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
