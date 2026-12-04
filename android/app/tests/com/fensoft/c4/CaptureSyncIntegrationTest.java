package com.fensoft.c4;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.security.Principal;
import java.security.cert.Certificate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Exercises production SimulationService.syncCaptures; no service lifecycle, network, or app data. */
public final class CaptureSyncIntegrationTest {
    static final File ROOT=new File("/data/local/tmp/c4-capture-sync-tests");
    static final Context CONTEXT=new ContextWrapper(null){
        @Override public Context getApplicationContext(){return this;}
        @Override public File getDatabasePath(String name){ROOT.mkdirs();return new File(ROOT,name);}
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory){return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name),factory);}
        @Override public SQLiteDatabase openOrCreateDatabase(String name,int mode,SQLiteDatabase.CursorFactory factory,DatabaseErrorHandler handler){return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).getPath(),factory,handler);}
    };
    static final AtomicInteger connections=new AtomicInteger();
    static final AtomicBoolean writeReleasedByDisconnect=new AtomicBoolean();
    static final CountDownLatch firstWrite=new CountDownLatch(1),disconnected=new CountDownLatch(1);
    static volatile FakeHttpsConnection latest;
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static final class FakeHttpsConnection extends HttpsURLConnection {
        final int ordinal;
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        volatile boolean closed;
        FakeHttpsConnection(URL url,int ordinal){super(url);this.ordinal=ordinal;}
        @Override public void connect(){}
        @Override public boolean usingProxy(){return false;}
        @Override public void disconnect(){closed=true;if(ordinal==1)disconnected.countDown();}
        @Override public String getCipherSuite(){return "FAKE-IN-MEMORY";}
        @Override public Certificate[] getLocalCertificates(){return null;}
        @Override public Certificate[] getServerCertificates(){return new Certificate[0];}
        @Override public Principal getPeerPrincipal(){return null;}
        @Override public Principal getLocalPrincipal(){return null;}
        @Override public OutputStream getOutputStream(){
            return new OutputStream(){
                @Override public void write(int value)throws IOException{write(new byte[]{(byte)value},0,1);}
                @Override public void write(byte[] bytes,int offset,int length)throws IOException{
                    if(ordinal==1){
                        firstWrite.countDown();
                        try{if(!disconnected.await(5,TimeUnit.SECONDS))throw new IOException("Fixture timed out waiting for production disconnect");writeReleasedByDisconnect.set(true);}
                        catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
                        throw new IOException("Expected fixture cancellation after production disconnect");
                    }
                    if(closed)throw new IOException("Already disconnected");
                    body.write(bytes,offset,length);
                }
            };
        }
        @Override public int getResponseCode(){return 201;}
        @Override public InputStream getInputStream()throws IOException{
            try{
                JSONObject payload=new JSONObject(body.toString("UTF-8"));
                return new ByteArrayInputStream(("{\"id\":"+payload.getLong("id")+",\"created\":true}").getBytes("UTF-8"));
            }catch(Exception e){throw new IOException(e);}
        }
    }
    static Thread worker(Runnable action){Thread t=new Thread(action);t.setDaemon(true);t.start();return t;}
    static long count(VehicleStore store,String table){return DatabaseUtils.longForQuery(store.getReadableDatabase(),"SELECT COUNT(*) FROM "+table,null);}
    static void invoke(Method sync,SimulationService service)throws Exception{
        try{sync.invoke(service,null,"isolated-device","fixture-token","https://capture.invalid");}
        catch(InvocationTargetException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;throw new AssertionError(cause);}
    }
    public static void main(String[] args){
        try{run();System.out.println("PASS CaptureSyncIntegrationTest: real syncCaptures disconnects blocked upload, purges two pending lots, sends no stale second lot, and resumes with exact acknowledged ID");System.exit(0);}
        catch(Throwable failure){failure.printStackTrace();System.exit(1);}
    }
    static void run()throws Exception{
        worker(()->{try{Thread.sleep(20000);}catch(InterruptedException ignored){}System.err.println("FAIL capture sync fixture global timeout");System.exit(2);});
        Looper.prepare();
        URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL url){check("capture.invalid".equals(url.getHost()),"Unexpected host");check("/api/c4_vts/captures".equals(url.getPath()),"Production capture endpoint");latest=new FakeHttpsConnection(url,connections.incrementAndGet());return latest;}
        }:null);
        SQLiteDatabase.deleteDatabase(CONTEXT.getDatabasePath("vehicle.db"));
        VehicleStore store=new VehicleStore(CONTEXT);
        try{
            long session=store.openSession(1000);
            store.addCan(session,1100,"Confort","marker","first");store.saveSession(session,1200);
            store.addCan(session,1300,"Confort","marker","second");store.saveSession(session,1400);
            check(count(store,"can_uploads")==2,"Two independent pending lots must exist before synchronization");
            SimulationService service=new SimulationService(); // onCreate intentionally never called.
            Field field=SimulationService.class.getDeclaredField("store");field.setAccessible(true);field.set(service,store);
            Method sync=SimulationService.class.getDeclaredMethod("syncCaptures",android.content.SharedPreferences.class,String.class,String.class,String.class);sync.setAccessible(true);
            AtomicReference<Throwable> syncFailure=new AtomicReference<>(),purgeFailure=new AtomicReference<>();
            Thread sender=worker(()->{try{invoke(sync,service);}catch(Throwable expected){syncFailure.set(expected);}});
            check(firstWrite.await(5,TimeUnit.SECONDS),"Production sync must reach first request write");
            check(count(store,"can_uploads")==2,"Blocked first send must not acknowledge either pending lot");
            Thread purge=worker(()->{try{CaptureUploadGate.SHARED.cancelAndRun(store::clearCan);}catch(Throwable failure){purgeFailure.set(failure);}});
            purge.join(6000);sender.join(1000);
            check(!purge.isAlive()&&!sender.isAlive(),"Cancellation and purge must finish within deadline");
            check(purgeFailure.get()==null,"Purge failed: "+purgeFailure.get());
            check(syncFailure.get() instanceof IOException,"Expected canceled production upload IOException: "+syncFailure.get());
            check(disconnected.getCount()==0,"Production cancellation must disconnect blocked connection");
            check(writeReleasedByDisconnect.get(),"Production disconnect must release the blocked write before its fixture timeout");
            check(connections.get()==1,"Canceled sync must never open the second pending lot");
            for(String table:new String[]{"can_uploads","can_entries","can_sessions"})check(count(store,table)==0,"Purge must empty "+table);
            long resumedSession=store.openSession(2000);
            store.addCan(resumedSession,2100,"Confort","marker","after-purge");store.saveSession(resumedSession,2200);
            long resumedId=store.pendingCapture().getLong("id");
            invoke(sync,service);
            check(connections.get()==2,"Fresh sync must open exactly one new connection");
            JSONObject sent=new JSONObject(latest.body.toString("UTF-8"));
            check(sent.getLong("id")==resumedId&&sent.getLong("session_id")==resumedSession,"Recovery must send the fresh lot ID");
            check("isolated-device".equals(sent.getString("device_id")),"Production must add device identity");
            check(("isolated-device-"+resumedId).equals(latest.getRequestProperty("Idempotency-Key")),"Production must preserve idempotency key");
            check(store.pendingCapture()==null,"Correct server acknowledgment must mark the fresh lot sent");
            check(DatabaseUtils.longForQuery(store.getReadableDatabase(),"SELECT COUNT(*) FROM can_uploads WHERE id=? AND sync_state='sent'",new String[]{Long.toString(resumedId)})==1,"Exactly the acknowledged fresh ID must be sent");
            check(latest.closed,"Production must disconnect completed recovery upload");
        }finally{store.close();}
    }
}
