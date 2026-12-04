package com.fensoft.c4;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import org.json.JSONObject;

/** Run with app_process on an emulator; uses an isolated shell-owned database. */
public final class VehicleStoreSaveTest {
    static final File ROOT = new File("/data/local/tmp/c4-save-tests");
    static final Context CONTEXT = new ContextWrapper(null) {
        @Override public Context getApplicationContext() { return this; }
        @Override public File getDatabasePath(String name) { ROOT.mkdirs(); return new File(ROOT,name); }
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory) {
            return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name),factory);
        }
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler handler) {
            return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).getPath(),factory,handler);
        }
    };
    static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
    static int save(VehicleStore store,long session,long now)throws Exception {
        try { return (Integer)VehicleStore.class.getMethod("saveSession",long.class,long.class).invoke(store,session,now); }
        catch(NoSuchMethodException e) { throw new AssertionError("Save must durably queue an active recording without stopping it",e); }
    }
    static void boundedSave(int records,String body,int firstRecords,int firstChunks)throws Exception {
        SQLiteDatabase.deleteDatabase(CONTEXT.getDatabasePath("vehicle.db"));
        VehicleStore store=new VehicleStore(CONTEXT);long session=store.openSession(1000);
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try {for(int i=0;i<records;i++)store.addCan(session,1100+i,"Confort","marker",body);db.setTransactionSuccessful();}finally{db.endTransaction();}
        db.execSQL("CREATE TRIGGER reject_later_segment BEFORE INSERT ON can_uploads WHEN NEW.id>"+firstRecords+" BEGIN SELECT RAISE(ABORT,'later segment failure'); END");
        boolean failed=false;try{save(store,session,1900);}catch(Exception expected){failed=true;}
        check(failed && store.pendingCapture()==null,"A later segment failure rolls back every earlier segment");
        db.execSQL("DROP TRIGGER reject_later_segment");
        check(save(store,session,2000)==records,"Large Save retains all records after rollback");
        long firstUpload=store.pendingCapture().getLong("upload_id");int uploads=0,total=0,inFirst=0;long previous=0;
        JSONObject capture;
        while((capture=store.pendingCapture())!=null){
            long upload=capture.getLong("upload_id");
            if(upload!=previous){uploads++;previous=upload;}
            if(upload==firstUpload){inFirst+=capture.getJSONArray("raw_entries").length();check(capture.getInt("chunk_count")==firstChunks,"First bounded upload has expected chunk count");}
            check(capture.getLong("session_id")==session,"Split uploads preserve recording session");
            check(capture.getInt("chunk_count")<=40,"Every upload stays under backend chunk bounds");
            total+=capture.getJSONArray("raw_entries").length();store.markCaptureSent(capture.getLong("id"));
        }
        check(uploads==2 && total==records && inFirst==firstRecords,"Large Save splits into exactly two complete independent uploads");
        check(save(store,session,2100)==0,"Split Save advances watermark only once");store.close();
    }
    public static void main(String[] args)throws Exception {
        SQLiteDatabase.deleteDatabase(CONTEXT.getDatabasePath("vehicle.db"));
        VehicleStore store=new VehicleStore(CONTEXT);
        long session=store.openSession(1000);
        for(int i=0;i<501;i++)store.addCan(session,1100+i,"Confort","frame","frame-"+i);
        check(save(store,session,2000)==501,"Save queues every current entry");
        check(store.activeSession()==session,"Save keeps recording active");
        check(save(store,session,2100)==0,"Repeated Save queues no duplicate entries");
        JSONObject first=store.pendingCapture();
        long upload=first.getLong("id");
        for(int chunk=0;chunk<3;chunk++) {
            JSONObject payload=store.pendingCapture();
            check(payload.getLong("session_id")==session,"All chunks preserve recording identity");
            check(payload.getLong("upload_id")==upload,"Chunks form one Save dump");
            check(payload.getInt("chunk_index")==chunk && payload.getInt("chunk_count")==3,"Chunk completeness metadata");
            check(payload.getJSONArray("raw_entries").length()==(chunk<2?250:1),"Chunk sizes 250,250,1");
            check("simulation".equals(payload.getString("source")),"Simulation explicitly identified");
            store.close();store=new VehicleStore(CONTEXT);
            check(store.pendingCapture().toString().equals(payload.toString()),"Retry identity and payload survive reopen");
            store.markCaptureSent(payload.getLong("id"));
        }
        check(store.pendingCapture()==null,"All acknowledged chunks leave queue");
        store.addCan(session,2200,"Confort","marker","later");
        store.stopSession(session,2300);
        JSONObject remainder=store.pendingCapture();
        check(remainder.getJSONArray("raw_entries").length()==1,"Stop queues only entries after Save");
        check(remainder.getLong("upload_id")!=upload,"Later unsaved segment is a separate dump");
        check("later".equals(remainder.getJSONArray("raw_entries").getJSONObject(0).getString("body")),"Later marker is retained");
        check(save(store,session,2400)==0,"Save after Stop does not duplicate its snapshot");
        // A failed outbox insertion must roll back both chunks and watermark.
        long second=store.openSession(3000);
        store.addCan(second,3100,"Confort","frame","rollback");
        store.getWritableDatabase().execSQL("CREATE TRIGGER reject_capture BEFORE INSERT ON can_uploads BEGIN SELECT RAISE(ABORT,'test disk failure'); END");
        boolean failed=false;
        try {save(store,second,3200);}catch(Exception expected){failed=true;}
        check(failed,"An outbox write failure must be reported");
        store.getWritableDatabase().execSQL("DROP TRIGGER reject_capture");
        check(save(store,second,3300)==1,"Failed Save must not advance watermark or lose entries");
        // Explicit cancellation removes queued copies but keeps raw history and watermark.
        long retainedSession=second;
        try {VehicleStore.class.getMethod("cancelPendingCaptures").invoke(store);}
        catch(NoSuchMethodException e){throw new AssertionError("Capture upload cancellation must exist",e);}
        check(store.pendingCapture()==null,"Cancellation removes pending capture deliveries");
        check(!store.canLines("Confort").isEmpty(),"Cancellation preserves locally recorded frames");
        check(save(store,retainedSession,3400)==0,"Cancellation does not requeue old saved frames");
        store.addCan(retainedSession,3500,"Confort","frame","after cancellation");
        check(save(store,retainedSession,3600)==1,"Newly saved frames still send automatically");
        long retainedTrip=store.startTrip(3000);store.endTrip(retainedTrip,3800);
        store.getWritableDatabase().execSQL("CREATE TRIGGER reject_clear BEFORE DELETE ON can_entries BEGIN SELECT RAISE(ABORT,'test delete failure'); END");
        boolean clearFailed=false;try{store.clearCan();}catch(RuntimeException expected){clearFailed=true;}
        check(clearFailed&&store.pendingCapture()!=null&&!store.canLines("Confort").isEmpty(),"Failed deletion rolls back both outbox and history");
        store.getWritableDatabase().execSQL("DROP TRIGGER reject_clear");
        // Clearing captures must also remove every queued payload and stay deleted.
        store.clearCan();
        check(store.pendingCapture()==null,"Deleting captures removes pending delivery");
        check(store.canLines("Confort").isEmpty(),"Deleting captures removes local frames");
        check(store.activeSession()==0,"Deleting captures stops the recording");
        check(android.database.DatabaseUtils.longForQuery(store.getReadableDatabase(),"SELECT COUNT(*) FROM can_uploads",null)==0,"Deleting captures also removes previously sent payload copies");
        check(store.pendingTrip()!=null,"Capture deletion preserves unrelated trips");
        check(store.addCan(retainedSession,3700,"Confort","frame","stale callback")==0,"An in-flight frame cannot recreate a deleted session");
        check(store.canLines("Confort").isEmpty(),"Deleted frames remain absent after a stale callback");
        store.close();store=new VehicleStore(CONTEXT);
        check(store.pendingCapture()==null&&store.canLines("Confort").isEmpty(),"Deletion survives reopening the database");
        long next=store.openSession(4000);
        long nextEntry=store.addCan(next,4100,"Confort","frame","new recording");
        check(nextEntry>remainder.getLong("id"),"Clearing log must not reuse stable upload IDs");
        check(save(store,next,4200)==1,"Recording after clear remains saveable");
        store.close();
        // Version 2 stopped recordings already have an outbox; never recreate them.
        SQLiteDatabase.deleteDatabase(CONTEXT.getDatabasePath("vehicle.db"));
        SQLiteDatabase legacy=SQLiteDatabase.openOrCreateDatabase(CONTEXT.getDatabasePath("vehicle.db"),null);
        legacy.execSQL("CREATE TABLE can_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, started INTEGER NOT NULL, ended INTEGER)");
        legacy.execSQL("CREATE TABLE can_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, session INTEGER NOT NULL, time INTEGER NOT NULL, bus TEXT NOT NULL, kind TEXT NOT NULL, body TEXT NOT NULL)");
        legacy.execSQL("CREATE TABLE can_uploads (id INTEGER PRIMARY KEY, payload TEXT NOT NULL, sync_state TEXT NOT NULL DEFAULT 'pending')");
        legacy.execSQL("INSERT INTO can_sessions VALUES (1,1000,2000)");
        legacy.execSQL("INSERT INTO can_entries VALUES (1,1,1100,'Confort','frame','legacy')");
        legacy.execSQL("INSERT INTO can_uploads VALUES (1,'{\"id\":1}','pending')");
        legacy.setVersion(2);legacy.close();
        store=new VehicleStore(CONTEXT);
        check(save(store,1,5000)==0,"Upgrade must not duplicate already queued legacy sessions");
        check(store.pendingCapture().getLong("id")==1,"Upgrade preserves pending legacy retry payload");
        store.close();
        // The conservative byte bound wins first: 8035 * (2*5+512) fits 4 MiB.
        boundedSave(10001,"small",8035,33);
        char[] euros=new char[2000];java.util.Arrays.fill(euros,'\u20ac');
        // 6000 UTF-8 bytes per marker: conservative 12512 bytes -> 335 fit in 4 MiB.
        boundedSave(400,new String(euros),335,2);
        System.out.println("PASS VehicleStoreSaveTest: active Save, chunk grouping, deduplication, durable retry, Stop remainder, rollback, clear, v2 migration, bounded large uploads, UTF-8 byte budget, all-segment rollback");
    }
}
