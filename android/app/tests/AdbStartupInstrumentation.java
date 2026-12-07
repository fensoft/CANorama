package com.fensoft.c4.adbstartuptest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import java.lang.reflect.Method;

/** Exercises the target application's own identity (not shell) without turning ADB off. */
public final class AdbStartupInstrumentation extends Instrumentation {
    private boolean granted;
    private Class<?> controller;
    private Context context;
    private Object call(String name,Class<?>[] types,Object... args)throws Exception {
        Method method=controller.getDeclaredMethod(name,types);method.setAccessible(true);return method.invoke(null,args);
    }
    private void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private Switch findSwitch(View view){
        if(view instanceof Switch&&"ADB on au démarrage".equals(String.valueOf(view.getContentDescription())))return (Switch)view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int n=0;n<group.getChildCount();n++){Switch found=findSwitch(group.getChildAt(n));if(found!=null)return found;}}
        return null;
    }
    private boolean enabled()throws Exception{return (Boolean)call("isEnabled",new Class<?>[]{Context.class},context);}
    private String apply()throws Exception{return String.valueOf(call("applyIfEnabled",new Class<?>[]{Context.class},context));}
    private String enable(boolean value)throws Exception{return String.valueOf(call("setEnabled",new Class<?>[]{Context.class,boolean.class},context,value));}
    @Override public void onCreate(Bundle args){super.onCreate(args);granted="true".equals(args.getString("granted"));start();}
    @Override public void onStart(){Bundle result=new Bundle();boolean original=false;boolean existed=false;boolean loaded=false;int code=Activity.RESULT_OK;try{
        context=getTargetContext();controller=context.getClassLoader().loadClass("com.fensoft.c4.AdbStartup");
        original=enabled();existed=context.getSharedPreferences("adb_startup",0).contains("enabled");loaded=true;
        context.getSharedPreferences("adb_startup",0).edit().remove("enabled").commit();
        check(!enabled(),"Fresh installation defaults off");
        int adbBefore=Settings.Global.getInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,0);
        check("DISABLED".equals(enable(false)),"Disable preference");
        check(!enabled(),"Preference defaults/remains off");
        check("DISABLED".equals(apply()),"Disabled startup must be no-op");
        check(Settings.Global.getInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,0)==adbBefore,"Opt-out must not disconnect ADB");
        String outcome=enable(true);
        if(!granted){
            check("NO_PERMISSION".equals(outcome),"Missing privilege reported: "+outcome);
            check(!enabled(),"Do not advertise a working option without privilege");
        }else{
            check("ENABLED".equals(outcome),"Granted enable: "+outcome);check(enabled(),"Preference persisted");
            check(Settings.Global.getInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,0)==1,"ADB enabled by app identity");
            check("ENABLED".equals(apply()),"Enabled boot path");
            Object receiver=context.getClassLoader().loadClass("com.fensoft.c4.BootReceiver").newInstance();
            Method receive=receiver.getClass().getMethod("onReceive",Context.class,Intent.class);
            final int[] resolverAccesses={0};
            Context observed=new ContextWrapper(context){@Override public ContentResolver getContentResolver(){resolverAccesses[0]++;return super.getContentResolver();}};
            receive.invoke(receiver,observed,null);receive.invoke(receiver,observed,new Intent("test.unrelated"));
            check(resolverAccesses[0]==0,"Unrelated broadcasts do not touch ADB");
            enable(false);receive.invoke(receiver,observed,new Intent(Intent.ACTION_BOOT_COMPLETED));
            check(resolverAccesses[0]==0,"Opt-out boot does not touch ADB");
            enable(true);resolverAccesses[0]=0;
            receive.invoke(receiver,observed,new Intent(Intent.ACTION_BOOT_COMPLETED));
            check(resolverAccesses[0]>=2,"Boot receiver actually writes and verifies ADB, not merely leaves it enabled");
        }
        Activity activity=startActivitySync(new Intent().setClassName(context.getPackageName(),"com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();check(enabled()==granted,"Activity launch retains startup option");
        final Throwable[] uiError={null};
        runOnMainSync(()->{try{
            java.lang.reflect.Field page=activity.getClass().getDeclaredField("page");page.setAccessible(true);page.set(activity,"Réglages");
            java.lang.reflect.Field state=activity.getClass().getDeclaredField("settingsState");state.setAccessible(true);Object settings=state.get(activity);
            java.lang.reflect.Field category=settings.getClass().getDeclaredField("category");category.setAccessible(true);category.set(settings,"permissions");
            Method show=activity.getClass().getDeclaredMethod("showScreen");show.setAccessible(true);show.invoke(activity);
            Switch toggle=findSwitch(activity.getWindow().getDecorView());check(toggle!=null,"Startup switch visible under Permissions");
            check(toggle.isChecked()==granted,"Switch reflects persisted state");
            if(granted){toggle.performClick();check(!enabled(),"UI opt-out saved");toggle.performClick();check(enabled(),"UI opt-in saved");}
            else{toggle.performClick();check(!toggle.isChecked()&&!enabled(),"Denied UI enable rolls back");}
        }catch(Throwable failure){uiError[0]=failure;}});
        if(uiError[0]!=null)throw new AssertionError(uiError[0]);
        check(Settings.Global.getInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,0)==1,"Boot/activity/UI leave ADB enabled");
        runOnMainSync(()->activity.finish());
        result.putString("stream","PASS ADB startup "+(granted?"granted boot/activity/persistence":"denied/default-off")+"\n");
    }catch(Throwable failure){result.putString("stream","FAIL "+failure+"\n");code=Activity.RESULT_CANCELED;}
    finally{if(loaded){android.content.SharedPreferences.Editor restore=context.getSharedPreferences("adb_startup",0).edit();if(existed)restore.putBoolean("enabled",original);else restore.remove("enabled");if(!restore.commit()){result.putString("stream","FAIL preference cleanup\n");code=Activity.RESULT_CANCELED;}}}
    finish(code,result);}
}
