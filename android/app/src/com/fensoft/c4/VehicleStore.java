package com.fensoft.c4;

import android.content.Context;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;

/** Durable local records shared by the UI and background service. */
public final class VehicleStore extends SQLiteOpenHelper {
    public VehicleStore(Context context) { super(context.getApplicationContext(),"vehicle.db",null,3); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE trips (id INTEGER PRIMARY KEY AUTOINCREMENT, started INTEGER NOT NULL, ended INTEGER, distance REAL NOT NULL DEFAULT 0, litres REAL NOT NULL DEFAULT 0, complete_data INTEGER NOT NULL DEFAULT 1, sync_state TEXT NOT NULL DEFAULT 'pending')");
        db.execSQL("CREATE TABLE can_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, session INTEGER NOT NULL, time INTEGER NOT NULL, bus TEXT NOT NULL, kind TEXT NOT NULL, body TEXT NOT NULL)");
        db.execSQL("CREATE INDEX can_session ON can_entries(session,id)");
        db.execSQL("CREATE TABLE can_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, started INTEGER NOT NULL, ended INTEGER, saved_through INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE can_uploads (id INTEGER PRIMARY KEY, payload TEXT NOT NULL, sync_state TEXT NOT NULL DEFAULT 'pending')");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {
        if(oldVersion<2)db.execSQL("CREATE TABLE can_uploads (id INTEGER PRIMARY KEY, payload TEXT NOT NULL, sync_state TEXT NOT NULL DEFAULT 'pending')");
        if(oldVersion<3){db.execSQL("ALTER TABLE can_sessions ADD COLUMN saved_through INTEGER NOT NULL DEFAULT 0");db.execSQL("UPDATE can_sessions SET saved_through=COALESCE((SELECT MAX(id) FROM can_entries WHERE session=can_sessions.id),0) WHERE ended IS NOT NULL");}
    }
    public long startTrip(long now) { ContentValues v=new ContentValues();v.put("started",now);return getWritableDatabase().insertOrThrow("trips",null,v); }
    public void updateTrip(long id,double distance,double litres,boolean complete) { ContentValues v=new ContentValues();v.put("distance",distance);v.put("litres",litres);v.put("complete_data",complete?1:0);getWritableDatabase().update("trips",v,"id=?",new String[]{Long.toString(id)}); }
    public void endTrip(long id,long now) { ContentValues v=new ContentValues();v.put("ended",now);getWritableDatabase().update("trips",v,"id=? AND ended IS NULL",new String[]{Long.toString(id)}); }
    public ArrayList<String> tripLines() {
        ArrayList<String> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT started,ended,distance,litres,complete_data,sync_state FROM trips WHERE ended IS NOT NULL ORDER BY started DESC",null)){
            while(c.moveToNext()){String date=new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm",java.util.Locale.FRANCE).format(new java.util.Date(c.getLong(0)));long sec=Math.max(0,(c.getLong(1)-c.getLong(0))/1000);double km=c.getDouble(2);String average=c.getInt(4)==1 && km>0?String.format(java.util.Locale.FRANCE,I18n.t("%.1f L/100 km"),c.getDouble(3)/km):"consommation indisponible";out.add(("sent".equals(c.getString(5))?"✓ Envoyé":"◷ En attente")+" · "+date+" · "+String.format(java.util.Locale.FRANCE,I18n.t("%02d:%02d:%02d · %.2f km · "),sec/3600,(sec/60)%60,sec%60,km)+average);}
        }return out;
    }
    public ArrayList<org.json.JSONObject> tripHistory() {
        ArrayList<org.json.JSONObject> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT started,ended,distance,litres,complete_data,sync_state FROM trips WHERE ended IS NOT NULL ORDER BY started DESC",null)){
            while(c.moveToNext()){org.json.JSONObject row=new org.json.JSONObject();row.put("started",c.getLong(0));row.put("ended",c.getLong(1));row.put("distance",c.getDouble(2));row.put("litres",c.getDouble(3));row.put("complete",c.getInt(4)==1);row.put("sync",c.getString(5));rows.add(row);}
        }catch(org.json.JSONException e){throw new IllegalStateException(e);}return rows;
    }
    public long openSession(long now) {ContentValues v=new ContentValues();v.put("started",now);return getWritableDatabase().insertOrThrow("can_sessions",null,v);}
    public long activeSession() {try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM can_sessions WHERE ended IS NULL ORDER BY id DESC LIMIT 1",null)){return c.moveToFirst()?c.getLong(0):0;}}
    public void stopSession(long id,long now) {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {queueSession(db,id,now);ContentValues v=new ContentValues();v.put("ended",now);db.update("can_sessions",v,"id=? AND ended IS NULL",new String[]{Long.toString(id)});db.setTransactionSuccessful();}
        finally {db.endTransaction();}
    }
    /** Atomically snapshots unsaved entries. Recording may continue after this transaction. */
    public int saveSession(long id,long now) {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try {int count=queueSession(db,id,now);db.setTransactionSuccessful();return count;}
        finally {db.endTransaction();}
    }
    public long latestSession() {try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM can_sessions ORDER BY id DESC LIMIT 1",null)){return c.moveToFirst()?c.getLong(0):0;}}
    private int queueSession(SQLiteDatabase db,long session,long now) {
        try {
            long started,saved;
            try(Cursor c=db.rawQuery("SELECT started,saved_through FROM can_sessions WHERE id=?",new String[]{Long.toString(session)})){if(!c.moveToFirst())return 0;started=c.getLong(0);saved=c.getLong(1);}
            String[] args={Long.toString(session),Long.toString(saved)};
            try(Cursor c=db.rawQuery("SELECT id,time,bus,kind,body FROM can_entries WHERE session=? AND id>? ORDER BY id",args)) {
                int count=c.getCount();if(count==0)return 0;
                long lastId=saved,estimatedBytes=0;
                ArrayList<org.json.JSONObject> segment=new ArrayList<>();ArrayList<Long> ids=new ArrayList<>();
                while(c.moveToNext()) {
                    lastId=c.getLong(0);
                    long entryBytes=2L*c.getString(4).getBytes(java.nio.charset.StandardCharsets.UTF_8).length+512;
                    if(entryBytes>4L*1024*1024)throw new IllegalArgumentException("Marqueur trop volumineux pour l'envoi");
                    if(!segment.isEmpty()&&(segment.size()>=10000||estimatedBytes+entryBytes>4L*1024*1024)){
                        queueSegment(db,session,started,now,segment,ids);segment.clear();ids.clear();estimatedBytes=0;
                    }
                    org.json.JSONObject e=new org.json.JSONObject();e.put("time",c.getLong(1));e.put("bus",c.getString(2));e.put("kind",c.getString(3));e.put("body",c.getString(4));
                    segment.add(e);ids.add(lastId);estimatedBytes+=entryBytes;
                }
                if(!segment.isEmpty())queueSegment(db,session,started,now,segment,ids);
                ContentValues v=new ContentValues();v.put("saved_through",lastId);db.update("can_sessions",v,"id=?",new String[]{Long.toString(session)});
                return count;
            }
        }catch(org.json.JSONException e){throw new IllegalStateException(e);}
    }
    /** Bound each logical dump independently; all segments share the Save transaction. */
    private void queueSegment(SQLiteDatabase db,long session,long started,long ended,ArrayList<org.json.JSONObject> segment,ArrayList<Long> ids)throws org.json.JSONException {
        int chunkCount=(segment.size()+249)/250;
        for(int offset=0;offset<segment.size();offset+=250){
            org.json.JSONArray entries=new org.json.JSONArray();for(int i=offset;i<Math.min(segment.size(),offset+250);i++)entries.put(segment.get(i));
            queueCapture(db,ids.get(offset),session,ids.get(0),offset/250,chunkCount,started,ended,entries);
        }
    }
    private void queueCapture(SQLiteDatabase db,long id,long session,long uploadId,int chunkIndex,int chunkCount,long started,long ended,org.json.JSONArray entries)throws org.json.JSONException {
        org.json.JSONObject o=new org.json.JSONObject();o.put("id",id);o.put("session_id",session);o.put("upload_id",uploadId);o.put("chunk_index",chunkIndex);o.put("chunk_count",chunkCount);o.put("started",started);o.put("ended",ended);o.put("source","simulation");o.put("raw_consent",true);o.put("frames",new org.json.JSONArray());o.put("raw_entries",entries);
        ContentValues v=new ContentValues();v.put("id",id);v.put("payload",o.toString());db.insertOrThrow("can_uploads",null,v);
    }
    public String captureUploadStatus() {
        long pending=0,sent=0;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT sync_state,COUNT(*) FROM can_uploads GROUP BY sync_state",null)){while(c.moveToNext()){if("sent".equals(c.getString(0)))sent=c.getLong(1);else pending=c.getLong(1);}}
        return "Lots : "+pending+" en attente / "+sent+" envoyes";
    }
    public org.json.JSONObject pendingCapture(){try(Cursor c=getReadableDatabase().rawQuery("SELECT payload FROM can_uploads WHERE sync_state='pending' ORDER BY id LIMIT 1",null)){return c.moveToFirst()?new org.json.JSONObject(c.getString(0)):null;}catch(org.json.JSONException e){throw new IllegalStateException(e);}}
    public void markCaptureSent(long id){ContentValues v=new ContentValues();v.put("sync_state","sent");getWritableDatabase().update("can_uploads",v,"id=? AND sync_state='pending'",new String[]{Long.toString(id)});}
    public long addCan(long session,long time,String bus,String kind,String body) {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            try(Cursor c=db.rawQuery("SELECT id FROM can_sessions WHERE id=? AND ended IS NULL",new String[]{Long.toString(session)})){if(!c.moveToFirst()){db.setTransactionSuccessful();return 0;}}
            ContentValues v=new ContentValues();v.put("session",session);v.put("time",time);v.put("bus",bus);v.put("kind",kind);v.put("body",body);
            long id=db.insertOrThrow("can_entries",null,v);db.setTransactionSuccessful();return id;
        }finally{db.endTransaction();}
    }
    public void editCan(long id,String body) {ContentValues v=new ContentValues();v.put("body",body);getWritableDatabase().update("can_entries",v,"id=?",new String[]{Long.toString(id)});}
    public void deleteCan(long id) {getWritableDatabase().delete("can_entries","id=?",new String[]{Long.toString(id)});}
    public void cancelPendingCaptures(){getWritableDatabase().delete("can_uploads","sync_state='pending'",null);}
    public void clearCan() {
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{db.delete("can_uploads",null,null);db.delete("can_entries",null,null);db.delete("can_sessions",null,null);db.setTransactionSuccessful();}
        finally{db.endTransaction();}
    }
    public ArrayList<String> canLines(String bus) {return canLines(bus,false);}
    public ArrayList<String> canLines(String bus,boolean latestOnly) {
        // The wire formatter uses 3 hex digits for standard IDs, 8 for extended IDs.
        // Group before limiting, so a quiet ID is not lost behind a busy one.
        String query=latestOnly?"SELECT time,kind,body FROM can_entries WHERE id IN (SELECT MAX(id) FROM can_entries WHERE bus=? AND kind IN ('frame','history') GROUP BY substr(body,1,instr(body,' · ')-1)) ORDER BY id DESC":"SELECT time,kind,body FROM can_entries WHERE bus=? ORDER BY id DESC LIMIT 100";
        ArrayList<String> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery(query,new String[]{bus})){while(c.moveToNext()){String time=new java.text.SimpleDateFormat("HH:mm:ss.SSS",java.util.Locale.FRANCE).format(new java.util.Date(c.getLong(0)));out.add(time+" · "+bus+" · "+("marker".equals(c.getString(1))?"MARQUEUR · ":"")+c.getString(2));}}return out;
    }
    public void writeCsv(java.io.OutputStream stream)throws java.io.IOException {java.io.BufferedWriter w=new java.io.BufferedWriter(new java.io.OutputStreamWriter(stream,"UTF-8"));w.write("session,horodatage_ms,bus,type,donnees\n");try(Cursor c=getReadableDatabase().rawQuery("SELECT session,time,bus,kind,body FROM can_entries ORDER BY id",null)){while(c.moveToNext()){for(int i=0;i<5;i++){if(i>0)w.write(',');w.write('"');w.write(c.getString(i).replace("\"","\"\""));w.write('"');}w.write('\n');}}w.flush();}
    public org.json.JSONObject activeTrip() {try(Cursor c=getReadableDatabase().rawQuery("SELECT id,started,distance,litres,complete_data FROM trips WHERE ended IS NULL ORDER BY id DESC LIMIT 1",null)){if(!c.moveToFirst())return null;org.json.JSONObject o=new org.json.JSONObject();o.put("id",c.getLong(0));o.put("started",c.getLong(1));o.put("distance",c.getDouble(2));o.put("litres",c.getDouble(3));o.put("complete",c.getInt(4)==1);return o;}catch(Exception e){throw new IllegalStateException(e);}}
    public org.json.JSONObject pendingTrip() {try(Cursor c=getReadableDatabase().rawQuery("SELECT id,started,ended,distance,litres,complete_data FROM trips WHERE ended IS NOT NULL AND sync_state='pending' ORDER BY id LIMIT 1",null)){if(!c.moveToFirst())return null;org.json.JSONObject o=new org.json.JSONObject();o.put("id",c.getLong(0));o.put("started",c.getLong(1));o.put("ended",c.getLong(2));o.put("distance_km",c.getDouble(3));o.put("fuel_litres",c.getDouble(4));o.put("complete",c.getInt(5)==1);return o;}catch(Exception e){throw new IllegalStateException(e);}}
    public void markTripSent(long id) {ContentValues v=new ContentValues();v.put("sync_state","sent");getWritableDatabase().update("trips",v,"id=? AND sync_state='pending'",new String[]{Long.toString(id)});}
}
