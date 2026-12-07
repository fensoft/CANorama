package com.fensoft.c4.monitortest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import com.fensoft.c4.VehicleStore;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

/** Uses an isolated database, never changes captures or sends CAN commands. */
public final class CanMonitorInstrumentation extends Instrumentation {
    private Activity activity;
    private void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private void main(Runnable action){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    private View find(View view,String label){if(label.equals(String.valueOf(view.getContentDescription())))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),label);if(result!=null)return result;}}return null;}
    private Field field(String name){try{Field f=activity.getClass().getDeclaredField(name);f.setAccessible(true);return f;}catch(Exception e){throw new AssertionError(e);}}
    private String log(){try{return ((TextView)field("live").get(activity)).getText().toString();}catch(Exception e){throw new AssertionError(e);}}
    private void click(String label){View view=find(activity.getWindow().getDecorView(),label);check(view!=null,"Missing "+label);check(view.performClick(),"Cannot click "+label);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();int outcome=Activity.RESULT_CANCELED;VehicleStore fixture=null;Object previous=null;try{
        Context isolated=new ContextWrapper(getTargetContext()){
            @Override public Context getApplicationContext(){return this;}
            @Override public java.io.File getDatabasePath(String name){return super.getDatabasePath("can-monitor-regression.db");}
            @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory){return super.openOrCreateDatabase("can-monitor-regression.db",mode,factory);}
            @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler handler){return super.openOrCreateDatabase("can-monitor-regression.db",mode,factory,handler);}
        };
        getTargetContext().deleteDatabase("can-monitor-regression.db");fixture=new VehicleStore(isolated);
        long session=fixture.openSession(1);
        fixture.addCan(session,1,"Confort","frame","0x042 · 1 · 11");
        fixture.addCan(session,2,"Confort","frame","0x00000042 · 1 · 22");
        fixture.addCan(session,3,"Chargeur CD","frame","0x042 · 1 · 33");
        for(int i=0;i<120;i++)fixture.addCan(session,4+i,"Confort","frame","0x128 · 1 · 44");
        fixture.addCan(session,125,"Confort","history","0x128 · 2 · AA BB");
        fixture.addCan(session,126,"Confort","marker","Do not treat as a CAN ID");
        ArrayList<String> latest=fixture.canLines("Confort",true);
        check(latest.size()==3,"One frame per ID/type, including quiet IDs outside log: "+latest);
        check(latest.get(0).endsWith("0x128 · 2 · AA BB"),"Latest payload/DLC replaces old frame");
        check(latest.get(1).contains("0x00000042"),"Extended ID kept distinct");
        check(fixture.canLines("Chargeur CD",true).get(0).endsWith("33"),"Buses kept distinct");
        check(fixture.canLines("Confort").size()==100,"Log remains bounded with duplicates");
        activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        previous=field("vehicleStore").get(activity);final VehicleStore store=fixture;
        main(()->{try{
            field("vehicleStore").set(activity,store);field("page").set(activity,"CAN logger");field("bus").set(activity,"Confort");field("paused").setBoolean(activity,false);field("canLatest").setBoolean(activity,false);field("canSearch").set(activity,"");
            java.lang.reflect.Method show=activity.getClass().getDeclaredMethod("showScreen");show.setAccessible(true);show.invoke(activity);
            check(log().contains("100 / 100"),"Log displayed");
            click("Basculer Log / Dernières valeurs");check(log().contains("3 / 3"),"Latest mode displayed");
            EditText search=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");check(search!=null,"Search present");search.requestFocus();search.setText("0x042");
            check(log().contains("1 / 3")&&log().contains("11"),"Search filters latest values");
            search.setSelection(3);check(search.hasFocus(),"Search has focus before incoming frames");
            java.lang.reflect.Method render=activity.getClass().getDeclaredMethod("renderCanLog");render.setAccessible(true);
            for(int i=0;i<5;i++){
                store.addCan(session,200+i,"Confort","frame","0x042 · 1 · 55");render.invoke(activity);
                check(log().contains("55")&&!log().contains(" - 11"),"Incoming payload updates filtered result");
                check(search.hasFocus(),"Incoming frames must not steal search focus");
                check(search.getSelectionStart()==3&&search.getSelectionEnd()==3,"Incoming frames must preserve search cursor");
                check(search.getText().toString().equals("0x042"),"Incoming frames preserve query");
            }
        }catch(Exception e){throw new AssertionError(e);}});
        main(()->{EditText search=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");search.requestFocus();search.setText("0x042");search.setSelection(3);((android.view.inputmethod.InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
        android.os.SystemClock.sleep(500);waitForIdleSync();
        final int[] searchPosition={0,0};
        main(()->{View search=find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");search.getLocationOnScreen(searchPosition);});
        for(int i=0;i<3;i++){
            final int iteration=i;
            main(()->{try{store.addCan(session,300+iteration,"Confort","frame","0x042 · 1 · 66");java.lang.reflect.Method render=activity.getClass().getDeclaredMethod("renderCanLog");render.setAccessible(true);render.invoke(activity);}catch(Exception e){throw new AssertionError(e);}});
            android.os.SystemClock.sleep(400);waitForIdleSync();
            main(()->{EditText search=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");int[] position=new int[2];search.getLocationOnScreen(position);check(search.hasFocus(),"Focus after live layout");check(search.getSelectionStart()==3,"Cursor after live layout");check(position[1]==searchPosition[1],"Search jumps on live update: "+searchPosition[1]+" -> "+position[1]);check(log().contains("66"),"Live result after layout");});
        }
        main(()->{try{
            EditText before=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");
            activity.getClass().getMethod("onDbcChanged").invoke(activity);
            EditText after=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");
            check(before==after,"Background DBC/status notification must not recreate search field");
            check(after.hasFocus()&&after.getSelectionStart()==3,"Background notifications preserve keyboard focus and cursor");
            click("Mettre en pause");EditText search=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");search.setText("AA BB");
            check(log().contains("Affichage en pause")&&log().contains("1 / 3")&&log().contains("AA BB"),"Search works on paused snapshot");
            click("Basculer Log / Dernières valeurs");check(log().contains("1 / 100"),"Mode change preserves query during pause");
            search=(EditText)find(activity.getWindow().getDecorView(),"Rechercher dans les trames CAN");search.setText("no-such-frame");check(log().contains("0 / 100"),"No results");
            search.setText("");check(log().contains("100 / 100"),"Clearing search restores log");
        }catch(Exception e){throw new AssertionError(e);}});
        result.putString("stream","PASS CAN monitor: latest SQL, ID/type/bus separation, quiet IDs, search, pause, mode toggle\n");outcome=Activity.RESULT_OK;
    }catch(Throwable e){result.putString("stream","FAIL CAN monitor: "+android.util.Log.getStackTraceString(e));outcome=Activity.RESULT_CANCELED;}
    finally{if(activity!=null&&previous!=null){final Object original=previous;main(()->{try{field("vehicleStore").set(activity,original);}catch(Exception e){throw new AssertionError(e);}});}if(fixture!=null)fixture.close();getTargetContext().deleteDatabase("can-monitor-regression.db");finish(outcome,result);}
    }
}
