package com.fensoft.c4;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.io.File;
import org.json.JSONObject;

/** Durable DBC outbox tests on an isolated emulator shell database. */
public final class DbcUploadStoreTest {
    static final File ROOT=new File("/data/local/tmp/c4-dbc-upload-tests");
    static final Context CONTEXT=new ContextWrapper(null){
        @Override public Context getApplicationContext(){return this;}
        @Override public File getDatabasePath(String name){ROOT.mkdirs();return new File(ROOT,name);}
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory){return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name),factory);}
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler handler){return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).getPath(),factory,handler);}
    };
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        SQLiteDatabase.deleteDatabase(CONTEXT.getDatabasePath("dbc-uploads.db"));
        String endpoint="https://ha.example/api/c4_vts/dbcs";
        check(DbcUploadStore.endpoint("https://ha.example/api/c4_vts/trips").equals(endpoint),"derive public HA endpoint");
        boolean failed=false;try{DbcUploadStore.endpoint("http://ha.example/api/c4_vts/trips");}catch(IllegalArgumentException expected){failed=true;}check(failed,"HTTPS required");
        long id;
        try(DbcUploadStore store=new DbcUploadStore(CONTEXT)){
            id=store.enqueue("C4","PSA-RE B5/c4","VERSION \"test\"\n");
            check(store.enqueue("C4","PSA-RE B5/c4","VERSION \"test\"\n")==id,"same generated content queued once");
        }
        try(DbcUploadStore store=new DbcUploadStore(CONTEXT)){
            JSONObject sent=store.pending(endpoint,"android");check(sent.getLong("id")==id,"queue survives reopening");
            check(sent.getString("bus").equals("LS.CONF"),"logical bus retained");
            JSONObject ack=new JSONObject().put("id",id).put("created",true).put("sha256",sent.getString("sha256")).put("project_id","0123456789abcdef0123456789abcdef").put("revision",1);
            for(String key:new String[]{"sha256","id","project_id","created","revision"}){
                JSONObject bad=new JSONObject(ack.toString());bad.put(key,key.equals("id")?id+1:"invalid");
                failed=false;try{store.acknowledge(sent,bad,endpoint);}catch(Exception expected){failed=true;}
                check(failed&&store.pending(endpoint,"android")!=null,"invalid ack never removes pending row: "+key);
            }
            store.acknowledge(sent,ack,endpoint);check(store.pending(endpoint,"android")==null,"acknowledged once");
            check(store.pending("https://other.example/dbcs","android")!=null,"new server receives references again");
            check(store.enqueue("C4","PSA-RE B5/c4","VERSION \"test\"\n")==id,"generation restore does not enqueue a duplicate");
        }
        System.out.println("PASS DbcUploadStoreTest");
    }
}
