package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.os.Build;
import android.util.Base64;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** One service-owned connection. Commands are never queued across sessions. */
final class CanBridge implements Closeable {
 interface Listener {void frame(String bus,String frame,long date,boolean historical);void state(boolean connected,String status);}
 interface DbcReference {byte[] bytes()throws Exception;}
 interface KeyTarget extends KeyTestSequence.Binding {void pulse(KeyTestSequence run)throws Exception;void release(CanWire.Guard guard)throws Exception;}
 private static final String USB_PERMISSION="com.fensoft.c4.CAN_USB_PERMISSION";
 private final Context context;private final Listener listener;private final SharedPreferences prefs;
 private final DbcReference reference;private volatile String dbcStatus="";
 private volatile CanWire.Session pulseSession;private volatile boolean pulseSupported;private KeyTestOverlay keyTestOverlay;
 private final Object lifecycle=new Object();
 private final CanWire.Sessions sessions=new CanWire.Sessions();
 private volatile boolean stopped;private volatile Thread thread;private volatile long lifecycleVersion;
 private volatile String permissionRequested="",status="Déconnecté",lastError="";private volatile boolean connected;
 private final java.util.concurrent.atomic.AtomicLong request=new java.util.concurrent.atomic.AtomicLong();
 private final Map<String,Reply> pending=new ConcurrentHashMap<>();
 private final ExecutorService dbc=Executors.newSingleThreadExecutor();
 private final ExecutorService captures=Executors.newSingleThreadExecutor();
 private final ExecutorService plugins=Executors.newSingleThreadExecutor();
 private volatile CanWire.Session pluginSession;
 private volatile CanWire.Session pluginCollectionsSession;
 private volatile CanWire.Session pluginLogSession;
 private volatile String pluginStatus="Plugin : non connecté";
 private volatile String captureStatus="";
 private final BroadcastReceiver receiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(USB_PERMISSION.equals(i.getAction())&&i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false))restart();else if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(i.getAction()))restart();}};
 CanBridge(Context c,Listener listener){this(c,listener,()->VehicleDbc.getInstance(c.getApplicationContext()).bridgeBytes());}
 CanBridge(Context c,Listener listener,DbcReference reference){context=c.getApplicationContext();this.listener=listener;this.reference=reference;prefs=context.getSharedPreferences("can_bridge",0);IntentFilter filter=new IntentFilter(USB_PERMISSION);filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);context.registerReceiver(receiver,filter);restart();}
 private static final class Reply {
  final CanWire.Session session;private final CountDownLatch ready=new CountDownLatch(1);private JSONObject value;private Exception error;
  Reply(CanWire.Session session){this.session=session;}
  void complete(JSONObject m){value=m;ready.countDown();}
  void fail(Exception e){error=e;ready.countDown();}
  JSONObject await()throws Exception {if(!ready.await(12,TimeUnit.SECONDS))throw new IOException("Délai de réponse dépassé ; commande non rejouée");if(error!=null)throw error;return value;}
 }
 private interface Link extends CanWire.Output {int read(byte[] b)throws IOException;}
 private static final class Connection {
  final CanWire.Session token;final Link link;final CanWire.Cursor cursor;boolean hello,captureSupported,captureStarted,pluginSupported,pluginStarted,pluginCollections,pluginLogs;
  Connection(CanWire.Session token,Link link,CanWire.Cursor cursor){this.token=token;this.link=link;this.cursor=cursor;}
 }
 String summary(){return I18n.message(status+(dbcStatus.isEmpty()?"":"\n"+dbcStatus)+(captureStatus.isEmpty()?"":"\n"+captureStatus)+(lastError.isEmpty()?"":"\n"+lastError));}
 private void state(boolean up,String text){connected=up;status=text;if(!up)dbcStatus="";listener.state(up,text);}
 private void dbcState(CanWire.Session session,String text)throws IOException{synchronized(lifecycle){sessions.require(session);dbcStatus=text;}}
 void restart(){
  Thread oldThread,next=null;CanWire.Session old;long version;
  synchronized(lifecycle){
   if(stopped)return;version=++lifecycleVersion;oldThread=thread;thread=null;old=sessions.detach();pulseSession=null;pulseSupported=false;
   if(prefs.getBoolean("enabled",false)){final long ownerVersion=version;next=new Thread(()->run(ownerVersion),"can-bridge");thread=next;}
  }
  if(oldThread!=null)oldThread.interrupt();disconnect(old);state(false,next==null?"Déconnecté":"Connexion…");
  if(next!=null)next.start();
 }
 private void disconnect(CanWire.Session token){
  if(pluginSession==token){pluginSession=null;pluginStatus="Plugin : non connecté";}
  if(pluginCollectionsSession==token)pluginCollectionsSession=null;
  if(pluginLogSession==token)pluginLogSession=null;
  sessions.close(token);
  for(Map.Entry<String,Reply> entry:pending.entrySet())if(entry.getValue().session==token&&pending.remove(entry.getKey(),entry.getValue()))entry.getValue().fail(new IOException("Liaison fermée ; commande non rejouée"));
 }
 private boolean owns(long version){return !stopped&&lifecycleVersion==version&&thread==Thread.currentThread();}
 private void run(long version){
  Thread owner=Thread.currentThread();int failures=0;
  while(owns(version)&&!owner.isInterrupted()){
   Connection connection=null;
   try{
    Link opened=open();
    synchronized(lifecycle){
     if(owns(version))connection=new Connection(sessions.attach(opened),opened,new CanWire.Cursor(prefs.getString("boot",""),prefs.getLong("seq",0)));
    }
    if(connection==null){opened.close();return;}
    final Connection session=connection;CanWire.Cursor cursor=session.cursor;
    send(session.token,new JSONObject().put("type","hello").put("version",1).put("boot",cursor.boot).put("after",Long.toString(cursor.seq)));
    CanWire.Lines lines=new CanWire.Lines();byte[] buffer=new byte[512];
    long lastRx=android.os.SystemClock.elapsedRealtime(),lastPing=lastRx,lastHello=lastRx,openedAt=lastRx;
    while(owns(version)&&!owner.isInterrupted()&&sessions.isCurrent(session.token)){
     int n=opened.read(buffer);if(n<0)throw new EOFException("Source déconnectée");
     if(n>0){lastRx=android.os.SystemClock.elapsedRealtime();lines.feed(Arrays.copyOf(buffer,n),value->line(value,session));}
     long now=android.os.SystemClock.elapsedRealtime();
     if(!session.hello&&now-openedAt>15000)throw new IOException("Handshake CAN absent");
     if(!session.hello&&now-lastHello>=1000){send(session.token,new JSONObject().put("type","hello").put("version",1).put("boot",cursor.boot).put("after",Long.toString(cursor.seq)));lastHello=now;}
     if(now-lastRx>15000)throw new IOException("Source silencieuse");
     if(now-lastPing>=5000){send(session.token,new JSONObject().put("type","ping").put("rid","heartbeat"));lastPing=now;}
     if(connected)failures=0;
    }
   }catch(Exception e){if(!owns(version))return;lastError=e.getMessage()==null?e.toString():e.getMessage();state(false,"Reconnexion : "+lastError);}
   finally{if(connection!=null)disconnect(connection.token);}
   if(!owns(version))return;
   try{Thread.sleep(Math.min(30000,1000L<<Math.min(5,failures++)));}catch(InterruptedException e){return;}
  }
 }
 private void line(String line,Connection connection)throws IOException {
  sessions.require(connection.token);CanWire.Cursor cursor=connection.cursor;
  if(!connection.hello&&!CanWire.protocolCandidate(line))return;
  try{
   JSONObject m=new JSONObject(line);String type=m.getString("type");
   if(!connection.hello&&!type.equals("hello")&&!type.equals("error"))throw new IOException("Handshake hello attendu");
   if(type.equals("hello")){
    if(connection.hello)throw new IOException("Hello répété");connection.hello=true;
    if(m.getInt("version")!=1)throw new IOException("Version protocole incompatible");
    cursor.hello(m.getString("boot"),decimal(m,"oldest"),decimal(m,"clock_us"),System.currentTimeMillis());saveCursor(connection);
    synchronized(lifecycle){sessions.require(connection.token);pulseSession=connection.token;pulseSupported=Boolean.TRUE.equals(m.opt("key_pulse"));}
    connection.captureSupported=Boolean.TRUE.equals(m.opt("capture_gzip"));
    connection.pluginSupported=Boolean.TRUE.equals(m.opt("esp_plugins"));
    connection.pluginCollections=m.optInt("esp_plugins_version",1)>=2;
    connection.pluginLogs=Boolean.TRUE.equals(m.opt("plugin_logs"));
    dbc.execute(()->syncDbc(connection.token,m.optJSONObject("dbc")));
   }else if(type.equals("gap")){
    cursor.gap(decimal(m,"oldest"));saveCursor(connection);lastError="Lacune CAN : "+m.optString("lost")+" pertes";
   }else if(type.equals("ready")){
    if(!cursor.boot.equals(m.getString("boot")))throw new IOException("Boot incohérent");sessions.ready(connection.token);state(true,"Connecté · "+prefs.getString("mode","tcp"));
    if(connection.captureSupported&&!connection.captureStarted){connection.captureStarted=true;captures.execute(()->recoverCaptures(connection.token));}
    if(connection.pluginSupported&&!connection.pluginStarted){connection.pluginStarted=true;pluginSession=connection.token;pluginCollectionsSession=connection.pluginCollections?connection.token:null;pluginLogSession=connection.pluginLogs?connection.token:null;syncPluginNow();}
    else if(!connection.pluginSupported)pluginStatus="Plugin : firmware incompatible";
   }else if(type.equals("can")){
    if(!cursor.boot.equals(m.getString("boot")))throw new IOException("Boot CAN incohérent");long seq=decimal(m,"seq");
    if(seq<=cursor.seq){ackReceived(connection);return;}if(!cursor.accept(seq))throw new IOException("Séquence CAN non contiguë");
    String bus=m.getString("bus"),data=m.getString("data");int id=integer(m,"id"),dlc=integer(m,"dlc");Object ext=m.get("extended");
    if(!(ext instanceof Boolean)||!Arrays.asList("Confort","Chargeur CD").contains(bus)||id<0||id>((Boolean)ext?0x1fffffff:0x7ff)||dlc<0||dlc>8||!data.matches("[0-9A-F]{"+(dlc*2)+"}")||!(m.get("historical") instanceof Boolean)||!Arrays.asList("rx","tx").contains(m.getString("direction")))throw new IOException("Trame CAN invalide");
    StringBuilder frame=new StringBuilder(String.format(Locale.ROOT,(Boolean)ext?"0x%08X · %d · ":"0x%03X · %d · ",id,dlc));
    for(int i=0;i<data.length();i+=2){if(i>0)frame.append(' ');frame.append(data.substring(i,i+2));}
    cursor.consume(seq,decimal(m,"timestamp_us"),m.getBoolean("historical"),(date,historical)->{sessions.require(connection.token);listener.frame(bus,frame.toString(),date,historical);});
    saveCursor(connection);ackReceived(connection);
   }else{
    Reply result=pending.get(m.optString("rid"));
    if(result!=null&&result.session==connection.token&&pending.remove(m.optString("rid"),result)){
     if(type.equals("error"))result.fail(new IOException(m.optString("code")+": "+m.optString("message")));else result.complete(m);
    }
   }
  }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Protocole invalide",e);}
 }
 private static long decimal(JSONObject m,String key)throws Exception {Object v=m.get(key);if(!(v instanceof String)||!((String)v).matches("[0-9]+"))throw new IOException("Compteur invalide : "+key);return Long.parseLong((String)v);}
 private static int integer(JSONObject m,String key)throws Exception {Object v=m.get(key);if(!(v instanceof Number))throw new IOException("Entier requis : "+key);double n=((Number)v).doubleValue();if(Double.isNaN(n)||Double.isInfinite(n)||n!=Math.rint(n)||n<Integer.MIN_VALUE||n>Integer.MAX_VALUE)throw new IOException("Entier invalide : "+key);return (int)n;}
 private void saveCursor(Connection connection)throws IOException {
  synchronized(lifecycle){sessions.require(connection.token);CanWire.Cursor cursor=connection.cursor;if(!prefs.edit().putString("boot",cursor.boot).putLong("seq",cursor.seq).commit())throw new IOException("Curseur CAN non enregistré");}
 }
 private void ackReceived(Connection connection)throws Exception {send(connection.token,new JSONObject().put("type","received").put("seq",Long.toString(connection.cursor.seq)));}
 private void send(CanWire.Session session,JSONObject m)throws IOException {byte[] bytes=(m.toString()+"\n").getBytes("UTF-8");if(bytes.length>2049)throw new IOException("Commande trop longue");sessions.write(session,bytes);}
 private JSONObject call(CanWire.Session session,JSONObject m)throws Exception {
  return call(session,m,null);
 }
 private JSONObject call(CanWire.Session session,JSONObject m,CanWire.Guard guard)throws Exception {
  sessions.require(session);String rid="a"+request.incrementAndGet();Reply future=new Reply(session);m.put("rid",rid);pending.put(rid,future);
  try{if(guard==null)send(session,m);else{byte[] bytes=(m.toString()+"\n").getBytes("UTF-8");if(bytes.length>2049)throw new IOException("Commande trop longue");sessions.write(session,bytes,guard);}JSONObject response=future.await();sessions.require(session);return response;}finally{pending.remove(rid,future);}
 }
 void sendFrame(String bus,String frame)throws Exception {
  CanWire.Session session=sessions.capture(true);CanWire.Frame f=CanWire.frame(bus,frame);
  call(session,new JSONObject().put("type","send").put("bus",bus).put("id",f.id).put("extended",f.extended).put("dlc",f.dlc).put("data",f.data));
 }
 void keys(int value)throws Exception {keys(sessions.capture(true),value);}
 private void keys(CanWire.Session session,int value)throws Exception {keys(session,value,null);}
 private void keys(CanWire.Session session,int value,CanWire.Guard guard)throws Exception {CanWire.keys(value);JSONObject ack=call(session,new JSONObject().put("type","keys").put("value",value),guard);if(integer(ack,"value")!=value)throw new IOException("Accusé KEY incohérent");}
 KeyTarget captureKeyTarget(boolean requirePulse)throws IOException {
  final CanWire.Session accepted=sessions.capture(true);synchronized(lifecycle){sessions.require(accepted);if(requirePulse&&(pulseSession!=accepted||!pulseSupported))throw new IOException("Mettez à jour ESP / Windows pour les impulsions KEY temporisées");}
  return new KeyTarget(){public boolean current(){return connected&&sessions.isCurrent(accepted);}public void release(CanWire.Guard guard)throws Exception{keys(accepted,0,guard);}public void pulse(KeyTestSequence run)throws Exception{
   JSONObject ack=call(accepted,new JSONObject().put("type","keys_pulse").put("value",run.mask).put("duration_ms",KeyTestSequence.PULSE_MS),()->{if(!run.maySend(android.os.SystemClock.elapsedRealtime()))throw new IOException("Test KEY annulé ou expiré");});
   if(integer(ack,"value")!=run.mask||integer(ack,"duration_ms")!=KeyTestSequence.PULSE_MS)throw new IOException("Accusé impulsion KEY incohérent");
  }};
 }
 private byte[] activeRaw()throws Exception {return reference.bytes();}
 String pluginSummary(){return I18n.message(pluginStatus);}
 interface PluginTask {String run(EspPluginTransfer.Peer peer)throws Exception;}
 interface PluginResult {void done(String value,String error);}
 private EspPluginTransfer.Peer pluginTarget(final CanWire.Session token)throws IOException {
  return pluginTarget(token,"default");
 }
 private EspPluginTransfer.Peer pluginTarget(final CanWire.Session token,final String pluginId)throws IOException {
  sessions.require(token);
  if(pluginSession!=token)throw new IOException("Mettez à jour le firmware ESP / Windows pour les plugins");
  if(!pluginId.matches("[a-z0-9_-]{1,48}"))throw new IOException("Identifiant plugin invalide");
  if(!"default".equals(pluginId)&&pluginCollectionsSession!=token)throw new IOException("Mettez à jour le firmware ESP pour plusieurs plugins");
  return new EspPluginTransfer.Peer(){
   public boolean collections(){return pluginCollectionsSession==token;}
   public EspPluginTransfer.Peer forPlugin(String id)throws Exception{return pluginTarget(token,id);}
   public List<String> ids()throws Exception {
    if(!collections())return info().size==0?Collections.emptyList():Collections.singletonList("default");
    List<String> ids=new ArrayList<>();
    for(int offset=0;offset<=16;){
     JSONObject r=call(token,new JSONObject().put("type","plugin_list").put("offset",offset).put("limit",2));
     if(!"plugin_list".equals(r.getString("type"))||!(r.get("eof") instanceof Boolean))throw new IOException("Catalogue ESP invalide");
     if(!r.optString("error").isEmpty())throw new IOException(r.getString("error"));
     JSONArray list=r.getJSONArray("plugins");if(list.length()>2)throw new IOException("Page de catalogue trop grande");
     for(int n=0;n<list.length();n++){String id=list.getJSONObject(n).getString("plugin_id");if(!id.matches("[a-z0-9_-]{1,48}")||ids.contains(id))throw new IOException("Identité de plugin invalide");ids.add(id);}
     if(ids.size()>16)throw new IOException("Trop de plugins ESP");
     if(r.getBoolean("eof"))return ids;
     if(list.length()==0)throw new IOException("Catalogue ESP incomplet");offset+=list.length();
    }
    throw new IOException("Catalogue ESP trop grand");
   }
   public EspPluginLog.Page logs(String boot,long after)throws Exception {
    if(pluginLogSession!=token)throw new IOException("Mettez à jour le firmware pour le journal des plugins");
    JSONObject r=exchange(new JSONObject().put("type","plugin_log").put("boot",boot).put("after",Long.toString(after)).put("limit",4));
    if(!"plugin_log".equals(r.getString("type"))||!(r.get("gap") instanceof Boolean))throw new IOException("Journal ESP invalide");
    JSONArray list=r.getJSONArray("events");if(list.length()>4)throw new IOException("Page de journal trop grande");List<EspPluginLog.Entry> events=new ArrayList<>();
    for(int n=0;n<list.length();n++){JSONObject item=list.getJSONObject(n);events.add(new EspPluginLog.Entry(decimal(item,"seq"),decimal(item,"timestamp_us"),item.getString("event"),item.getString("message")));}
    return new EspPluginLog.Page(r.getString("boot"),decimal(r,"next"),decimal(r,"latest"),r.getBoolean("gap"),events);
   }
   private JSONObject exchange(JSONObject q)throws Exception {
    JSONObject r=call(token,q.put("plugin_id",pluginId));
    if(collections()&&!pluginId.equals(r.getString("plugin_id")))throw new IOException("Accusé d’un autre plugin");return r;
   }
   private JSONObject request(String type)throws Exception{return exchange(new JSONObject().put("type",type));}
   private EspPluginTransfer.Info decode(JSONObject value)throws Exception {
    if(value==null)throw new IOException("Métadonnées plugin absentes");
    if(!(value.get("enabled") instanceof Boolean)||!(value.get("suspended") instanceof Boolean))throw new IOException("État plugin invalide");
    return new EspPluginTransfer.Info(value.getString("hash"),integer(value,"size"),value.getBoolean("enabled"),value.getBoolean("suspended"),value.getString("backend"),value.getString("error"));
   }
   public EspPluginTransfer.Info info()throws Exception {JSONObject r=request("plugin_info");if(!"plugin_info".equals(r.getString("type")))throw new IOException("Réponse plugin invalide");return decode(r);}
   public void begin(String hash,int size)throws Exception {JSONObject r=exchange(new JSONObject().put("type","plugin_begin").put("hash",hash).put("size",size));if(integer(r,"offset")!=0)throw new IOException("Début plugin invalide");}
   public int chunk(int offset,byte[] data)throws Exception {return integer(exchange(new JSONObject().put("type","plugin_chunk").put("offset",offset).put("data",Base64.encodeToString(data,Base64.NO_WRAP))),"offset");}
   public EspPluginTransfer.Info commit()throws Exception {return decode(request("plugin_commit").getJSONObject("plugin"));}
   public EspPluginTransfer.Block get(String hash,int offset,int length)throws Exception {
    JSONObject r=exchange(new JSONObject().put("type","plugin_get").put("hash",hash).put("offset",offset).put("length",length));
    if(!"plugin_chunk".equals(r.getString("type"))||!(r.get("eof") instanceof Boolean))throw new IOException("Bloc plugin invalide");
    return new EspPluginTransfer.Block(integer(r,"offset"),Base64.decode(r.getString("data"),Base64.NO_WRAP),r.getBoolean("eof"),r.getString("hash"));
   }
   public EspPluginTransfer.Info run(boolean enabled)throws Exception {JSONObject r=exchange(new JSONObject().put("type","plugin_run").put("enabled",enabled));EspPluginTransfer.Info info=decode(r.getJSONObject("plugin"));if(info.enabled!=enabled)throw new IOException("Accusé exécution plugin incohérent");return info;}
   public void delete()throws Exception {if(!collections())throw new IOException("Firmware multi-plugin requis pour supprimer");if(!"ack".equals(request("plugin_delete").getString("type")))throw new IOException("Suppression plugin non confirmée");}
  };
 }
 void syncPluginNow(){
  final EspPluginTransfer.Peer peer;final CanWire.Session owner;
  try{owner=sessions.capture(true);peer=pluginTarget(owner);}catch(IOException e){pluginStatus="Plugin : "+e.getMessage();return;}
  plugins.execute(()->{
   try{int changed=EspPluginStore.syncAll(context,peer);sessions.require(owner);pluginStatus="Collection synchronisée · "+changed+" plugin(s) mis à jour";}
   catch(Exception e){if(sessions.isCurrent(owner))pluginStatus="Plugin : "+e.getMessage();}
  });
 }
 void pluginTask(Activity activity,PluginTask task,PluginResult result){
  final EspPluginTransfer.Peer peer;final CanWire.Session owner;
  try{owner=sessions.capture(true);peer=pluginTarget(owner);}catch(IOException e){result.done(null,e.getMessage());return;}
  plugins.execute(()->{
   String value=null,error=null;
   try{value=task.run(peer);sessions.require(owner);pluginStatus="Plugin : opération terminée";}catch(Exception e){error=e.getMessage()==null?e.toString():e.getMessage();if(sessions.isCurrent(owner))pluginStatus="Plugin : "+error;}
   final String output=value,failure=error;
   activity.runOnUiThread(()->{if(!activity.isDestroyed())result.done(output,failure);});
  });
 }
 private void syncDbc(CanWire.Session session,JSONObject info){
  try{
   sessions.require(session);if(info==null)throw new IOException("Métadonnées DBC absentes");String hash=info.getString("hash");if(!hash.isEmpty()&&!hash.matches("[0-9a-f]{64}"))throw new IOException("Empreinte DBC invalide");
   dbcState(session,"Vérification de la DBC sélectionnée…");byte[] selected=activeRaw();if(selected==null||selected.length==0||selected.length>CanWire.RAW_LIMIT)throw new IOException("Taille de la DBC sélectionnée invalide");byte[] snapshot=selected.clone();sessions.require(session);
   if(!CanWire.dbcUploadRequired(CanWire.sha(snapshot),hash)){dbcState(session,"DBC à jour");return;}
   dbcState(session,"Envoi automatique de la DBC vers ESP / Windows…");publish(session,snapshot);dbcState(session,"DBC envoyée automatiquement");
  }catch(Exception e){try{dbcState(session,"DBC : "+e.getMessage());}catch(IOException retired){}}
 }
 private void publish(CanWire.Session session,byte[] snapshot)throws Exception {
  sessions.require(session);CanWire.Archive a=CanWire.archive(snapshot);
  call(session,new JSONObject().put("type","dbc_begin").put("hash",a.hash).put("size",a.size).put("compressed",a.gzip.length));
  for(int offset=0;offset<a.gzip.length;){int n=Math.min(768,a.gzip.length-offset);JSONObject ack=call(session,new JSONObject().put("type","dbc_chunk").put("offset",offset).put("data",Base64.encodeToString(Arrays.copyOfRange(a.gzip,offset,offset+n),Base64.NO_WRAP)));offset+=n;if(ack.getInt("offset")!=offset)throw new IOException("Offset DBC invalide");}
  JSONObject ack=call(session,new JSONObject().put("type","dbc_commit"));if(!a.hash.equals(ack.getJSONObject("dbc").getString("hash")))throw new IOException("Accusé DBC invalide");
 }
 private File captureDirectory(){return new File(context.getFilesDir(),"can-captures");}
 private void captureState(CanWire.Session session,String text)throws IOException {synchronized(lifecycle){sessions.require(session);captureStatus=text;}}
 private void recoverCaptures(CanWire.Session session){
  try{
   for(;;){
    sessions.require(session);JSONObject info=call(session,new JSONObject().put("type","capture_next"));
    if(!"capture_info".equals(info.getString("type"))||!(info.get("eof") instanceof Boolean))throw new IOException("Réponse archive invalide");
    if(info.getBoolean("eof")){captureState(session,"Archives autonomes : "+CanCaptureArchive.completed(captureDirectory()).length+" récupérées (export ZIP)");return;}
    final String name=info.getString("name"),hash=info.getString("sha256");final int size=integer(info,"compressed");
    captureState(session,"Récupération des archives autonomes…");
    CanCaptureArchive.recover(captureDirectory(),name,size,hash,(offset,length)->{
     sessions.require(session);JSONObject block=call(session,new JSONObject().put("type","capture_get").put("name",name).put("offset",offset).put("length",length));
     if(!"capture_chunk".equals(block.getString("type"))||!name.equals(block.getString("name"))||integer(block,"offset")!=offset||!(block.get("eof") instanceof Boolean))throw new IOException("Bloc capture incohérent");
     byte[] bytes=Base64.decode(block.getString("data"),Base64.NO_WRAP);
     if(block.getBoolean("eof")!=(offset+bytes.length==size))throw new IOException("Fin de capture incohérente");return bytes;
    },CanBridge::syncCaptureDirectory);
    sessions.require(session);
    JSONObject ack=call(session,new JSONObject().put("type","capture_delete").put("name",name).put("sha256",hash));
    if(!"ack".equals(ack.getString("type"))||!name.equals(ack.getString("name")))throw new IOException("Accusé capture invalide");
   }
  }catch(Exception e){try{captureState(session,"Archives autonomes : "+e.getMessage());}catch(IOException retired){}}
 }
 private static void syncCaptureDirectory(File directory)throws IOException {
  if(directory==null||!directory.isDirectory())throw new IOException("Dossier des captures indisponible");
  try{
   // Opening a directory read-only is supported since API 21. O_DIRECTORY is
   // not part of Android's public OsConstants API on our minimum SDK.
   FileDescriptor fd=android.system.Os.open(directory.getAbsolutePath(),android.system.OsConstants.O_RDONLY,0);
   try{android.system.Os.fsync(fd);}finally{android.system.Os.close(fd);}
  }catch(android.system.ErrnoException e){throw new IOException("Persistance du dossier des captures impossible",e);}
 }
 static void exportCaptured(Activity activity,android.net.Uri uri){
  new Thread(()->{
   String result;
   try(OutputStream out=activity.getContentResolver().openOutputStream(uri)){
    if(out==null)throw new IOException("Destination indisponible");
    CanCaptureArchive.exportZip(new File(activity.getFilesDir(),"can-captures"),out);result="Archives gzip exportées";
   }catch(Exception e){result="Export impossible : "+e.getMessage();}
   final String text=result;activity.runOnUiThread(()->Toast.makeText(activity,text,Toast.LENGTH_LONG).show());
  },"can-captures-export").start();
 }
 private Link open()throws Exception {if(!prefs.getString("mode","tcp").equals("usb")){Socket socket=new Socket();socket.connect(new InetSocketAddress(prefs.getString("host","192.168.1.10"),prefs.getInt("port",29500)),5000);socket.setTcpNoDelay(true);socket.setSoTimeout(1000);return new Link(){public int read(byte[] b)throws IOException{try{return socket.getInputStream().read(b);}catch(SocketTimeoutException e){return 0;}}public void write(byte[] b)throws IOException{socket.getOutputStream().write(b);socket.getOutputStream().flush();}public void close()throws IOException{socket.close();}};}UsbManager manager=(UsbManager)context.getSystemService(Context.USB_SERVICE);String selected=prefs.getString("usb","");for(UsbDevice device:manager.getDeviceList().values())if(compatible(device)&&(selected.isEmpty()||selected.equals(device.getDeviceName()))){if(!manager.hasPermission(device)){Intent intent=new Intent(USB_PERMISSION).setPackage(context.getPackageName());int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?0x02000000:0);if(!permissionRequested.equals(device.getDeviceName())){permissionRequested=device.getDeviceName();manager.requestPermission(device,PendingIntent.getBroadcast(context,0,intent,flags));}throw new IOException("Autorisation USB requise");}return new UsbLink(manager,device);}throw new IOException("ESP32-C5 USB Serial/JTAG absent");}
 private static boolean compatible(UsbDevice d){if(d.getVendorId()!=0x303a||d.getProductId()!=0x1001)return false;for(int i=0;i<d.getInterfaceCount();i++)if(d.getInterface(i).getInterfaceClass()==10)return true;return false;}
 private static final class UsbLink implements Link {final UsbDeviceConnection connection;final UsbInterface data;final UsbEndpoint input,output;volatile boolean closed;
  UsbLink(UsbManager manager,UsbDevice device)throws IOException {connection=manager.openDevice(device);if(connection==null)throw new IOException("Ouverture USB refusée");UsbInterface found=null,control=null;UsbEndpoint in=null,out=null;for(int i=0;i<device.getInterfaceCount();i++){UsbInterface it=device.getInterface(i);if(it.getInterfaceClass()==2)control=it;if(it.getInterfaceClass()==10){found=it;for(int j=0;j<it.getEndpointCount();j++){UsbEndpoint ep=it.getEndpoint(j);if(ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK){if(ep.getDirection()==UsbConstants.USB_DIR_IN)in=ep;else out=ep;}}}}data=found;input=in;output=out;if(data==null||in==null||out==null||!connection.claimInterface(data,true)){connection.close();throw new IOException("Interface CDC-ACM indisponible");}if(control!=null){connection.claimInterface(control,true);byte[] coding={(byte)0x00,(byte)0xc2,1,0,0,0,8};connection.controlTransfer(0x21,0x20,0,control.getId(),coding,7,1000);connection.controlTransfer(0x21,0x22,3,control.getId(),null,0,1000);}}
  public int read(byte[] b)throws IOException {if(closed)throw new IOException("USB fermé");int n=connection.bulkTransfer(input,b,b.length,1000);return Math.max(0,n);}
  public void write(byte[] b)throws IOException {int offset=0;while(offset<b.length){int n=connection.bulkTransfer(output,b,offset,b.length-offset,2000);if(n<=0)throw new IOException("Écriture USB interrompue");offset+=n;}}
  public void close(){closed=true;connection.releaseInterface(data);connection.close();}}
 void settings(Activity activity,LinearLayout parent,Runnable refresh){
  SettingsUi.status(activity,parent,summary());
  button(activity,parent,I18n.t("Configurer USB / TCP"),()->configure(activity,refresh));
  button(activity,parent,prefs.getBoolean("enabled",false)?I18n.t("Déconnecter"):I18n.t("Connecter"),()->{prefs.edit().putBoolean("enabled",!prefs.getBoolean("enabled",false)).commit();permissionRequested="";restart();refresh.run();});
  SettingsUi.status(activity,parent,I18n.t("Synchronisation DBC automatique à la connexion")).setTag(null);
  button(activity,parent,I18n.t("Tester les sorties KEY"),()->{if(keyTestOverlay==null)keyTestOverlay=new KeyTestOverlay(context,this);keyTestOverlay.show(activity);});
  SettingsUi.status(activity,parent,I18n.t("Archives autonomes récupérées : ")+CanCaptureArchive.completed(captureDirectory()).length);
  button(activity,parent,I18n.t("Exporter les archives autonomes gzip (ZIP)"),()->activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE,"captures-can-gzip.zip"),703));
 }
 private void stopCurrent(){
  Thread oldThread;CanWire.Session old;
  synchronized(lifecycle){++lifecycleVersion;oldThread=thread;thread=null;old=sessions.detach();pulseSession=null;pulseSupported=false;}
  if(oldThread!=null)oldThread.interrupt();disconnect(old);
 }
 private static void button(Activity a,LinearLayout p,String label,Runnable task){SettingsUi.action(a,p,label,task);}
 private void configure(Activity a,Runnable refresh){LinearLayout fields=new LinearLayout(a);fields.setOrientation(1);Spinner mode=new Spinner(a);mode.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,I18n.labels(new String[]{"TCP IP:port","USB ESP32-C5 natif"})));mode.setSelection(prefs.getString("mode","tcp").equals("usb")?1:0);fields.addView(mode);EditText host=new EditText(a);host.setSingleLine();host.setHint(I18n.t("Adresse IP Windows"));host.setText(prefs.getString("host","192.168.1.10"));fields.addView(host);EditText port=new EditText(a);port.setInputType(2);port.setText(Integer.toString(prefs.getInt("port",29500)));fields.addView(port);ArrayList<String> devices=new ArrayList<>();for(UsbDevice d:((UsbManager)context.getSystemService(Context.USB_SERVICE)).getDeviceList().values())if(compatible(d))devices.add(d.getDeviceName());Spinner usb=new Spinner(a);usb.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,devices));int pos=devices.indexOf(prefs.getString("usb",""));if(pos>=0)usb.setSelection(pos);fields.addView(usb);new AlertDialog.Builder(a).setTitle(I18n.t("Transport CAN")).setView(fields).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Enregistrer"),(d,w)->{try{int n=Integer.parseInt(port.getText().toString());if(n<1||n>65535||host.getText().toString().trim().isEmpty())throw new IllegalArgumentException();stopCurrent();prefs.edit().putString("mode",mode.getSelectedItemPosition()==1?"usb":"tcp").putString("host",host.getText().toString().trim()).putInt("port",n).putString("usb",usb.getSelectedItem()==null?"":usb.getSelectedItem().toString()).putString("boot","").putLong("seq",0).commit();permissionRequested="";restart();refresh.run();}catch(Exception e){Toast.makeText(a,I18n.t("Adresse ou port invalide"),1).show();}}).show();}
 public void close(){synchronized(lifecycle){stopped=true;}stopCurrent();if(keyTestOverlay!=null)keyTestOverlay.shutdown();dbc.shutdownNow();captures.shutdownNow();plugins.shutdownNow();context.unregisterReceiver(receiver);state(false,"Arrêté");}
}
