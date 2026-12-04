package com.fensoft.c4;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Locale;
import org.json.JSONObject;

/** Durable immutable DBC uploads; receipt is scoped to the configured destination. */
public final class DbcUploadStore extends SQLiteOpenHelper {
    public DbcUploadStore(Context context){super(context.getApplicationContext(),"dbc-uploads.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE uploads (id INTEGER PRIMARY KEY AUTOINCREMENT, sha256 TEXT NOT NULL UNIQUE, title TEXT NOT NULL, source TEXT NOT NULL, dbc TEXT NOT NULL, ack_url TEXT NOT NULL DEFAULT '')");}
    @Override public void onUpgrade(SQLiteDatabase db,int before,int after){throw new IllegalStateException("Unsupported DBC outbox version");}
    public static String endpoint(String trips){
        return SyncAddress.endpoint(trips,"dbcs");
    }
    public static String sha256(String text){
        try {StringBuilder result=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)))result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public long enqueue(String title,String source,String dbc){
        String hash=sha256(dbc);ContentValues row=new ContentValues();row.put("sha256",hash);row.put("title",title);row.put("source",source);row.put("dbc",dbc);
        getWritableDatabase().insertWithOnConflict("uploads",null,row,SQLiteDatabase.CONFLICT_IGNORE);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM uploads WHERE sha256=?",new String[]{hash})){
            if(!c.moveToFirst())throw new IllegalStateException("DBC non enregistrée dans la file d'envoi");return c.getLong(0);
        }
    }
    public JSONObject pending(String endpoint,String device)throws org.json.JSONException{
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,sha256,title,source,dbc FROM uploads WHERE ack_url<>? ORDER BY id LIMIT 1",new String[]{endpoint})){
            if(!c.moveToFirst())return null;
            return new JSONObject().put("id",c.getLong(0)).put("sha256",c.getString(1)).put("title",c.getString(2)).put("source",c.getString(3)).put("dbc_text",c.getString(4)).put("bus","LS.CONF").put("device_id",device);
        }
    }
    public int pendingCount(String endpoint){try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM uploads WHERE ack_url<>?",new String[]{endpoint})){c.moveToFirst();return c.getInt(0);}}
    public void acknowledge(JSONObject sent,JSONObject ack,String endpoint)throws Exception{
        Object id=ack.opt("id"),revision=ack.opt("revision");
        if(!(id instanceof Integer||id instanceof Long)||ack.getLong("id")!=sent.getLong("id")||!(ack.opt("created") instanceof Boolean)
            ||!sent.getString("sha256").equals(ack.optString("sha256"))||!ack.optString("project_id").matches("[a-f0-9]{32}")
            ||!(revision instanceof Integer||revision instanceof Long)||ack.getLong("revision")<1)throw new IOException("Accusé de réception DBC invalide");
        ContentValues update=new ContentValues();update.put("ack_url",endpoint);
        int count=getWritableDatabase().update("uploads",update,"id=? AND sha256=?",new String[]{Long.toString(sent.getLong("id")),sent.getString("sha256")});
        if(count!=1)throw new IOException("Envoi DBC introuvable");
    }
}
