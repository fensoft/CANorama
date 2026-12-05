package com.fensoft.c4.dbcsynctest;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;

/** Local-emulator TCP peer only: never changes the real ESP/Windows or user's transport prefs. */
public final class CanDbcSyncInstrumentation extends Instrumentation {
    Activity activity;Class<?> bridgeType,listenerType,referenceType;int sequence;
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static String sha(byte[] data)throws Exception{StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(data))out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    static byte[] raw(String name){StringBuilder text=new StringBuilder("VERSION \"").append(name).append("\"\nBO_ 291 Test: 1 ECU\n SG_ VALUE : 0|8@1+ (1,0) [0|255] \"\" ECU\nCM_ \"");Random random=new Random(42);for(int n=0;n<16000;n++)text.append((char)('A'+random.nextInt(26)));return text.append("\";\n").toString().getBytes(StandardCharsets.UTF_8);}
    static byte[] zip(byte[] raw)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPOutputStream zip=new GZIPOutputStream(out)){zip.write(raw);}return out.toByteArray();}
    interface Condition {boolean ready()throws Exception;}
    void await(Condition condition,String why)throws Exception{long end=SystemClock.elapsedRealtime()+8000;while(SystemClock.elapsedRealtime()<end){if(condition.ready())return;SystemClock.sleep(25);}throw new AssertionError(why);}
    final class Peer implements Closeable {
        final ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));final Thread thread;final byte[] expected;final int compressed;
        volatile String hash;volatile Socket socket;volatile Exception error;volatile boolean running=true;volatile int connections,begins,commits,gets,pulses,manualKeys,lastMask,lastDuration;volatile long pulseTime;volatile byte[] received;boolean dropFirstChunk,dropCommitReply,keyPulse;
        Peer(String hash,byte[] expected,boolean drop)throws Exception{this.hash=hash;this.expected=expected;compressed=zip(expected).length;dropFirstChunk=drop;thread=new Thread(()->run(),"dbc-test-peer");thread.start();}
        JSONObject meta()throws Exception{return new JSONObject().put("hash",hash).put("size",hash.isEmpty()?0:expected.length).put("compressed",hash.isEmpty()?0:compressed);}
        void send(BufferedWriter writer,JSONObject value)throws Exception{writer.write(value.toString());writer.write('\n');writer.flush();}
        void run(){try{while(running){Socket accepted=server.accept();socket=accepted;connections++;accepted.setSoTimeout(10000);try{connection(accepted,connections);}catch(SocketException|EOFException e){if(!running)break;}finally{accepted.close();}}}catch(Exception e){if(running)error=e;}}
        void connection(Socket s,int connection)throws Exception{
            BufferedReader reader=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));BufferedWriter writer=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8));String hello=reader.readLine();if(hello==null)throw new EOFException();check(new JSONObject(hello).getString("type").equals("hello"),"Client hello");String boot="test-"+connection;
            send(writer,new JSONObject().put("type","hello").put("version",1).put("boot",boot).put("oldest","1").put("clock_us","1000000").put("key_pulse",keyPulse).put("dbc",meta()));send(writer,new JSONObject().put("type","ready").put("boot",boot));
            ByteArrayOutputStream archive=new ByteArrayOutputStream();String uploadedHash="";int size=0;
            for(String line;(line=reader.readLine())!=null;){JSONObject m=new JSONObject(line);String type=m.getString("type"),rid=m.optString("rid");
                if(type.equals("received"))continue;
                if(type.equals("ping")){send(writer,new JSONObject().put("type","pong").put("rid",rid));continue;}
                if(type.equals("keys_pulse")){check(keyPulse,"Unsupported source must not receive pulse commands");lastMask=m.getInt("value");lastDuration=m.getInt("duration_ms");pulseTime=SystemClock.elapsedRealtime();pulses++;send(writer,new JSONObject().put("type","ack").put("rid",rid).put("value",lastMask).put("duration_ms",lastDuration));continue;}
                if(type.equals("keys")){lastMask=m.getInt("value");manualKeys++;send(writer,new JSONObject().put("type","ack").put("rid",rid).put("value",lastMask));continue;}
                if(type.equals("dbc_get")){gets++;throw new IOException("Android attempted to download instead of publishing selected DBC");}
                if(type.equals("dbc_begin")){begins++;archive.reset();uploadedHash=m.getString("hash");size=m.getInt("size");check(m.getInt("compressed")>768,"Fixture has multiple chunks");send(writer,new JSONObject().put("type","dbc_begin").put("rid",rid));
                    send(writer,new JSONObject().put("type","can").put("boot",boot).put("seq","1").put("timestamp_us","1100000").put("bus","Confort").put("id",291).put("extended",false).put("dlc",1).put("data","AB").put("historical",false).put("direction","rx"));
                }else if(type.equals("dbc_chunk")){check(m.getInt("offset")==archive.size(),"Chunk offset belongs to its current session");byte[] data=Base64.decode(m.getString("data"),Base64.DEFAULT);check(data.length<=768,"Bounded DBC chunks");archive.write(data);if(dropFirstChunk){dropFirstChunk=false;s.close();return;}send(writer,new JSONObject().put("type","dbc_chunk").put("rid",rid).put("offset",archive.size()));
                }else if(type.equals("dbc_commit")){ByteArrayOutputStream plain=new ByteArrayOutputStream();try(InputStream input=new GZIPInputStream(new ByteArrayInputStream(archive.toByteArray()))){byte[] data=new byte[4096];int count;while((count=input.read(data))!=-1)plain.write(data,0,count);}received=plain.toByteArray();check(received.length==size&&sha(received).equals(uploadedHash),"Received raw UTF-8 bytes match transmitted SHA, not gzip header");hash=uploadedHash;commits++;if(dropCommitReply){dropCommitReply=false;s.close();return;}send(writer,new JSONObject().put("type","dbc_commit").put("rid",rid).put("dbc",meta()));
                }else throw new IOException("Unexpected command "+type);
            }
        }
        void reconnect()throws Exception{Socket old=socket;if(old!=null)old.close();}
        @Override public void close()throws IOException{running=false;server.close();if(socket!=null)socket.close();try{thread.join(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    }
    Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    android.view.View find(android.view.View root,String name){if(name.equals(String.valueOf(root.getContentDescription())))return root;if(root instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)root;for(int n=0;n<group.getChildCount();n++){android.view.View child=find(group.getChildAt(n),name);if(child!=null)return child;}}return null;}
    void main(Runnable action){java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());waitForIdleSync();}
    android.view.ViewGroup openKeyPanel(Client client)throws Exception{
        main(()->{try{android.widget.LinearLayout settings=new android.widget.LinearLayout(activity);Method method=bridgeType.getDeclaredMethod("settings",Activity.class,android.widget.LinearLayout.class,Runnable.class);method.setAccessible(true);method.invoke(client.bridge,activity,settings,(Runnable)()->{});android.view.View action=find(settings,"Tester les sorties KEY");check(action!=null&&action.performClick(),"Open floating KEY test from settings");}catch(Exception e){throw new AssertionError(e);}});
        Object overlay=field(client.bridge,"keyTestOverlay");android.view.ViewGroup panel=(android.view.ViewGroup)field(overlay,"panel");check(panel!=null&&panel.isAttachedToWindow(),"Actual KEY test overlay attached");return panel;
    }
    Object writer(Client client)throws Exception{Object sessions=field(client.bridge,"sessions");Method capture=sessions.getClass().getDeclaredMethod("capture",boolean.class);capture.setAccessible(true);return field(capture.invoke(sessions,true),"writer");}
    Thread holdWriter(Object writer,java.util.concurrent.CountDownLatch entered,java.util.concurrent.CountDownLatch release){Thread holder=new Thread(()->{synchronized(writer){entered.countDown();try{release.await(3,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}},"key-writer-test");holder.start();return holder;}
    void screenshot(String name)throws Exception{android.graphics.Bitmap bitmap=getUiAutomation().takeScreenshot();File directory=new File(getTargetContext().getExternalFilesDir(null),"key-test-previews");directory.mkdirs();try(FileOutputStream output=new FileOutputStream(new File(directory,name+".png"))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output);}bitmap.recycle();}
    void overlayKeyTests()throws Exception{
        check(android.provider.Settings.canDrawOverlays(activity),"KEY overlay test needs emulator overlay permission");byte[] selected=raw("key-test");
        try(Peer peer=new Peer(sha(selected),selected,false)){peer.keyPulse=true;try(Client client=new Client(peer,selected,selected)){
            await(()->client.summary().contains("DBC à jour"),"Key test connection ready");android.view.ViewGroup panel=openKeyPanel(client);
            main(()->((android.widget.CheckBox)find(panel,"Tester KEY 3")).setChecked(true));screenshot("ready");long tapped=SystemClock.elapsedRealtime();main(()->find(panel,"Lancer le test KEY").performClick());SystemClock.sleep(120);check(peer.pulses==0,"Countdown does not press immediately");screenshot("countdown");SystemClock.sleep(Math.max(0,tapped+2600-SystemClock.elapsedRealtime()));check(peer.pulses==0,"No press before three seconds");
            java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1),unlock=new java.util.concurrent.CountDownLatch(1);Thread held=holdWriter(writer(client),entered,unlock);check(entered.await(500,java.util.concurrent.TimeUnit.MILLISECONDS),"Writer blocked to delay dispatch");SystemClock.sleep(950);unlock.countDown();held.join(1000);
            await(()->peer.pulses==1,"Pulse follows countdown");check(peer.pulseTime-tapped>=2950&&peer.lastMask==5&&peer.lastDuration==500,"KEY1+KEY3 pulse has three-second delay and500ms source duration");check(peer.manualKeys==0,"Pulse never falls back to held keys");SystemClock.sleep(100);main(()->check(!find(panel,"Impulsion KEY en cours").isEnabled(),"Delayed dispatch still waits full pulse after ACK before completion"));SystemClock.sleep(600);
            main(()->find(panel,"Lancer le test KEY").performClick());SystemClock.sleep(300);main(()->find(panel,"Fermer le test KEY").performClick());SystemClock.sleep(3200);check(peer.pulses==1&&!panel.isAttachedToWindow(),"Closing overlay cancels countdown without a late press");
            android.view.ViewGroup releasePanel=openKeyPanel(client);java.util.concurrent.CountDownLatch enteredZero=new java.util.concurrent.CountDownLatch(1),unlockZero=new java.util.concurrent.CountDownLatch(1);Thread heldZero=holdWriter(writer(client),enteredZero,unlockZero);check(enteredZero.await(500,java.util.concurrent.TimeUnit.MILLISECONDS),"Writer blocked to queue release");
            main(()->find(releasePanel,"Libérer les KEY").performClick());SystemClock.sleep(60);main(()->find(releasePanel,"Fermer le test KEY").performClick());android.view.ViewGroup freshPanel=openKeyPanel(client);unlockZero.countDown();heldZero.join(1000);SystemClock.sleep(250);check(peer.manualKeys==0,"Unsent release cannot survive closing/reopening in same session");main(()->check(find(freshPanel,"Libérer les KEY").isEnabled(),"Stale release callback cannot modify reopened panel"));
            android.view.ViewGroup again=openKeyPanel(client);main(()->find(again,"Lancer le test KEY").performClick());SystemClock.sleep(300);peer.reconnect();await(()->peer.connections>=2&&client.summary().contains("DBC à jour"),"Replacement test connection ready");SystemClock.sleep(3000);check(peer.pulses==1,"Reconnection never replays old countdown");main(()->find(again,"Libérer les KEY").performClick());await(()->peer.manualKeys==1,"Explicit release sent");check(peer.lastMask==0,"Release sends only zero on current accepted session");main(()->find(again,"Fermer le test KEY").performClick());client.checkPeer(peer);
        }}
        try(Peer peer=new Peer(sha(selected),selected,false);Client client=new Client(peer,selected,selected)){
            await(()->client.summary().contains("DBC à jour"),"Legacy source ready");android.view.ViewGroup panel=openKeyPanel(client);main(()->find(panel,"Lancer le test KEY").performClick());SystemClock.sleep(300);Object overlay=field(client.bridge,"keyTestOverlay");check(field(overlay,"run")==null&&peer.pulses==0&&peer.manualKeys==0,"Legacy firmware refuses pulse without any held output fallback");main(()->find(panel,"Fermer le test KEY").performClick());
        }
    }
    boolean containsPublish(android.view.View view){if(view instanceof android.widget.TextView&&((android.widget.TextView)view).getText().toString().contains("Publier la DBC"))return true;if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int n=0;n<group.getChildCount();n++)if(containsPublish(group.getChildAt(n)))return true;}return false;}
    void settingsWithoutPublish(Client client)throws Exception{java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();runOnMainSync(()->{try{android.widget.LinearLayout panel=new android.widget.LinearLayout(activity);Method method=bridgeType.getDeclaredMethod("settings",Activity.class,android.widget.LinearLayout.class,Runnable.class);method.setAccessible(true);method.invoke(client.bridge,activity,panel,(Runnable)()->{});check(!containsPublish(panel),"Manual DBC publication button removed from settings");}catch(Throwable e){failure.set(e);}});if(failure.get()!=null)throw new AssertionError(failure.get());}
    void headlessSelection()throws Exception{
        Class<?> vehicle=activity.getClassLoader().loadClass("com.fensoft.c4.VehicleDbc");Constructor<?> constructor=vehicle.getDeclaredConstructor(Context.class);constructor.setAccessible(true);Method bytes=vehicle.getDeclaredMethod("bridgeBytes");bytes.setAccessible(true);
        for(boolean invalidRemote:new boolean[]{false,true}){
            final String prefix="headless_dbc_test_"+invalidRemote+"_";final File directory=new File(getTargetContext().getCacheDir(),prefix+System.nanoTime());directory.mkdirs();
            Context isolated=new ContextWrapper(getTargetContext()){@Override public Context getApplicationContext(){return this;}@Override public SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences(prefix+name,mode);}@Override public File getFilesDir(){File dir=new File(directory,"files");dir.mkdirs();return dir;}@Override public File getCacheDir(){File dir=new File(directory,"cache");dir.mkdirs();return dir;}};
            SharedPreferences selection=isolated.getSharedPreferences("vehicle_dbc",0);selection.edit().clear().putString("car","B5").putString("version","c4").putString("label","C4 I test").putString("bridge_hash",invalidRemote?"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa":"").commit();Object instance=constructor.newInstance(isolated);
            try{if(invalidRemote){try{bytes.invoke(instance);throw new AssertionError("Invalid saved reference silently fell back to default DBC");}catch(InvocationTargetException expected){check(expected.getCause() instanceof IOException,"Unavailable saved DBC is explicit");}}
                else{byte[] loaded=(byte[])bytes.invoke(instance);check(sha(loaded).equals("8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf"),"Headless startup loads persisted B5/c4 before publishing");loaded[0]^=1;check(sha((byte[])bytes.invoke(instance)).equals("8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf"),"Selected reference is immutable");}
            }finally{Field worker=vehicle.getDeclaredField("worker");worker.setAccessible(true);((java.util.concurrent.ExecutorService)worker.get(instance)).shutdownNow();selection.edit().clear().commit();delete(directory);}
        }
    }
    void delete(File file){File[] children=file.listFiles();if(children!=null)for(File child:children)delete(child);file.delete();}
    final class Client implements Closeable {
        final Object bridge;final Context context;final AtomicInteger reads=new AtomicInteger(),frames=new AtomicInteger();
        Client(Peer peer,byte[] first,byte[] later)throws Exception{
            final String prefix="can_dbc_sync_"+(sequence++)+"_";context=new ContextWrapper(getTargetContext()){@Override public Context getApplicationContext(){return this;}@Override public SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences(prefix+name,mode);}};
            context.getSharedPreferences("can_bridge",0).edit().clear().putBoolean("enabled",true).putString("mode","tcp").putString("host","127.0.0.1").putInt("port",peer.server.getLocalPort()).commit();
            Object listener=java.lang.reflect.Proxy.newProxyInstance(activity.getClassLoader(),new Class<?>[]{listenerType},(p,m,a)->{if(m.getName().equals("frame"))frames.incrementAndGet();return null;});Object reference=java.lang.reflect.Proxy.newProxyInstance(activity.getClassLoader(),new Class<?>[]{referenceType},(p,m,a)->{if(m.getName().equals("bytes"))return (reads.getAndIncrement()==0?first:later).clone();return null;});
            Constructor<?> constructor=bridgeType.getDeclaredConstructor(Context.class,listenerType,referenceType);constructor.setAccessible(true);bridge=constructor.newInstance(context,listener,reference);
        }
        String summary()throws Exception{Method m=bridgeType.getDeclaredMethod("summary");m.setAccessible(true);return (String)m.invoke(bridge);}
        void checkPeer(Peer peer)throws Exception{if(peer.error!=null)throw peer.error;}
        @Override public void close()throws IOException{try{Method m=bridgeType.getDeclaredMethod("close");m.setAccessible(true);m.invoke(bridge);context.getSharedPreferences("can_bridge",0).edit().clear().commit();}catch(Exception e){throw new IOException(e);}}
    }
    void scenarios()throws Exception{
        byte[] selected=raw("selected"),other=raw("another-selection");String hash=sha(selected),different=sha(other);
        try(Peer peer=new Peer(hash,selected,false);Client client=new Client(peer,selected,selected)){await(()->client.summary().contains("DBC à jour"),"Identical DBC checked at connection");check(peer.begins==0&&peer.gets==0,"Identical DBC produces no upload or download");settingsWithoutPublish(client);client.checkPeer(peer);}
        try(Peer peer=new Peer("",selected,false);Client client=new Client(peer,selected,other)){await(()->peer.commits==1,"Empty ESP receives DBC automatically");check(Arrays.equals(peer.received,selected)&&client.reads.get()==1,"Comparison and upload use the same immutable snapshot");await(()->client.frames.get()>0,"CAN remains live during upload");client.checkPeer(peer);}
        try(Peer peer=new Peer(different,selected,false);Client client=new Client(peer,selected,selected)){await(()->peer.commits==1,"Different ESP receives Android selection");peer.reconnect();await(()->peer.connections>=2&&client.reads.get()>=2&&client.summary().contains("DBC à jour"),"Reconnection compares hashes again");check(peer.begins==1&&peer.commits==1&&peer.gets==0,"Unchanged DBC is not republished on reconnection");client.checkPeer(peer);}
        try(Peer peer=new Peer(different,selected,true);Client client=new Client(peer,selected,selected)){await(()->peer.commits==1,"Interrupted upload restarts on a new session");check(peer.connections>=2&&peer.begins==2&&Arrays.equals(peer.received,selected),"Stale upload never continues on replacement transport");client.checkPeer(peer);}
        try(Peer peer=new Peer(different,selected,false)){peer.dropCommitReply=true;try(Client client=new Client(peer,selected,selected)){await(()->peer.connections>=2&&client.summary().contains("DBC à jour"),"Lost commit ACK recovered by next hello hash");check(peer.begins==1&&peer.commits==1,"Committed DBC not republished after lost acknowledgment");client.checkPeer(peer);}}
        try(Peer peer=new Peer("invalid-hash",selected,false);Client client=new Client(peer,selected,selected)){await(()->client.summary().contains("DBC :"),"Invalid metadata is reported");check(peer.begins==0&&peer.gets==0,"Malformed hash cannot overwrite anything");}
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();ClassLoader loader=activity.getClassLoader();bridgeType=loader.loadClass("com.fensoft.c4.CanBridge");listenerType=loader.loadClass("com.fensoft.c4.CanBridge$Listener");referenceType=loader.loadClass("com.fensoft.c4.CanBridge$DbcReference");headlessSelection();scenarios();overlayKeyTests();
        result.putString("stream","PASS automatic DBC TCP sync and floating KEY countdown/pulse/cancellation/session isolation\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable e){result.putString("stream","FAIL "+e+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
