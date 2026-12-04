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
 private static final String USB_PERMISSION="com.fensoft.c4.CAN_USB_PERMISSION";
 private final Context context;private final Listener listener;private final SharedPreferences prefs;
 private final Object lifecycle=new Object();
 private final CanWire.Sessions sessions=new CanWire.Sessions();
 private volatile boolean stopped;private volatile Thread thread;private volatile long lifecycleVersion;
 private volatile String permissionRequested="",status="Déconnecté",lastError="";private volatile boolean connected;
 private final java.util.concurrent.atomic.AtomicLong request=new java.util.concurrent.atomic.AtomicLong();
 private final Map<String,Reply> pending=new ConcurrentHashMap<>();
 private final ExecutorService dbc=Executors.newSingleThreadExecutor(),commands=Executors.newSingleThreadExecutor();
 private final BroadcastReceiver receiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(USB_PERMISSION.equals(i.getAction())&&i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false))restart();else if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(i.getAction()))restart();}};
 CanBridge(Context c,Listener listener){context=c.getApplicationContext();this.listener=listener;prefs=context.getSharedPreferences("can_bridge",0);IntentFilter filter=new IntentFilter(USB_PERMISSION);filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);context.registerReceiver(receiver,filter);restart();}
 private static final class Reply {
  final CanWire.Session session;private final CountDownLatch ready=new CountDownLatch(1);private JSONObject value;private Exception error;
  Reply(CanWire.Session session){this.session=session;}
  void complete(JSONObject m){value=m;ready.countDown();}
  void fail(Exception e){error=e;ready.countDown();}
  JSONObject await()throws Exception {if(!ready.await(12,TimeUnit.SECONDS))throw new IOException("Délai de réponse dépassé ; commande non rejouée");if(error!=null)throw error;return value;}
 }
 private interface Link extends CanWire.Output {int read(byte[] b)throws IOException;}
 private static final class Connection {
  final CanWire.Session token;final Link link;final CanWire.Cursor cursor;boolean hello;
  Connection(CanWire.Session token,Link link,CanWire.Cursor cursor){this.token=token;this.link=link;this.cursor=cursor;}
 }
 String summary(){return status+(lastError.isEmpty()?"":"\n"+lastError);}
 private void state(boolean up,String text){connected=up;status=text;listener.state(up,text);}
 void restart(){
  Thread oldThread,next=null;CanWire.Session old;long version;
  synchronized(lifecycle){
   if(stopped)return;version=++lifecycleVersion;oldThread=thread;thread=null;old=sessions.detach();
   if(prefs.getBoolean("enabled",false)){final long ownerVersion=version;next=new Thread(()->run(ownerVersion),"can-bridge");thread=next;}
  }
  if(oldThread!=null)oldThread.interrupt();disconnect(old);state(false,next==null?"Déconnecté":"Connexion…");
  if(next!=null)next.start();
 }
 private void disconnect(CanWire.Session token){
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
    dbc.execute(()->syncDbc(connection.token,m.optJSONObject("dbc")));
   }else if(type.equals("gap")){
    cursor.gap(decimal(m,"oldest"));saveCursor(connection);lastError="Lacune CAN : "+m.optString("lost")+" pertes";
   }else if(type.equals("ready")){
    if(!cursor.boot.equals(m.getString("boot")))throw new IOException("Boot incohérent");sessions.ready(connection.token);state(true,"Connecté · "+prefs.getString("mode","tcp"));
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
  sessions.require(session);String rid="a"+request.incrementAndGet();Reply future=new Reply(session);m.put("rid",rid);pending.put(rid,future);
  try{send(session,m);JSONObject response=future.await();sessions.require(session);return response;}finally{pending.remove(rid,future);}
 }
 void sendFrame(String bus,String frame)throws Exception {
  CanWire.Session session=sessions.capture(true);CanWire.Frame f=CanWire.frame(bus,frame);
  call(session,new JSONObject().put("type","send").put("bus",bus).put("id",f.id).put("extended",f.extended).put("dlc",f.dlc).put("data",f.data));
 }
 void keys(int value)throws Exception {keys(sessions.capture(true),value);}
 private void keys(CanWire.Session session,int value)throws Exception {CanWire.keys(value);JSONObject ack=call(session,new JSONObject().put("type","keys").put("value",value));if(integer(ack,"value")!=value)throw new IOException("Accusé KEY incohérent");}
 private byte[] activeRaw()throws Exception {return VehicleDbc.getInstance(context).bridgeBytes();}
 private void syncDbc(CanWire.Session session,JSONObject info){
  try{sessions.require(session);if(info==null)throw new IOException("Métadonnées DBC absentes");String hash=info.getString("hash");if(hash.isEmpty()){publish(session);return;}byte[] current=activeRaw();if(!CanWire.sha(current).equals(hash))downloadLatest(session,info);}
  catch(Exception e){if(sessions.isCurrent(session))lastError="DBC : "+e.getMessage();}
 }
 private void publish(CanWire.Session session)throws Exception {
  sessions.require(session);CanWire.Archive a=CanWire.archive(activeRaw());
  call(session,new JSONObject().put("type","dbc_begin").put("hash",a.hash).put("size",a.size).put("compressed",a.gzip.length));
  for(int offset=0;offset<a.gzip.length;){int n=Math.min(768,a.gzip.length-offset);JSONObject ack=call(session,new JSONObject().put("type","dbc_chunk").put("offset",offset).put("data",Base64.encodeToString(Arrays.copyOfRange(a.gzip,offset,offset+n),Base64.NO_WRAP)));offset+=n;if(ack.getInt("offset")!=offset)throw new IOException("Offset DBC invalide");}
  JSONObject ack=call(session,new JSONObject().put("type","dbc_commit"));if(!a.hash.equals(ack.getJSONObject("dbc").getString("hash")))throw new IOException("Accusé DBC invalide");
 }
 private static final class DbcChanged extends IOException {final JSONObject info;DbcChanged(JSONObject info){super("DBC modifiée pendant le transfert");this.info=info;}}
 private void downloadLatest(CanWire.Session session,JSONObject info)throws Exception {for(int attempt=0;attempt<3;attempt++){try{download(session,info);return;}catch(DbcChanged changed){info=changed.info;}}throw new IOException("DBC modifiée trop souvent ; ancienne référence conservée");}
 private void download(CanWire.Session session,JSONObject info)throws Exception {
  sessions.require(session);String hash=info.getString("hash");int compressed=info.getInt("compressed"),size=info.getInt("size");
  if(compressed<1||compressed>CanWire.ZIP_LIMIT||size<1||size>CanWire.RAW_LIMIT)throw new IOException("Tailles DBC hors limites");
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  while(out.size()<compressed){
   JSONObject part=call(session,new JSONObject().put("type","dbc_get").put("offset",out.size()).put("length",Math.min(768,compressed-out.size())));JSONObject meta=part.getJSONObject("dbc");
   if(!hash.equals(meta.getString("hash")))throw new DbcChanged(meta);
   if(meta.getInt("compressed")!=compressed||meta.getInt("size")!=size||part.getInt("offset")!=out.size())throw new IOException("Métadonnées DBC incohérentes");
   byte[] b=Base64.decode(part.getString("data"),Base64.DEFAULT);if(b.length==0||b.length>768||out.size()+b.length>compressed)throw new IOException("Bloc DBC invalide");out.write(b);
   if(part.getBoolean("eof")!=(out.size()==compressed))throw new IOException("Fin DBC invalide");
  }
  byte[] raw=CanWire.unpack(out.toByteArray(),hash,size);sessions.require(session);VehicleDbc.getInstance(context).installBridge(raw,hash);
 }
 private Link open()throws Exception {if(!prefs.getString("mode","tcp").equals("usb")){Socket socket=new Socket();socket.connect(new InetSocketAddress(prefs.getString("host","192.168.1.10"),prefs.getInt("port",29500)),5000);socket.setTcpNoDelay(true);socket.setSoTimeout(1000);return new Link(){public int read(byte[] b)throws IOException{try{return socket.getInputStream().read(b);}catch(SocketTimeoutException e){return 0;}}public void write(byte[] b)throws IOException{socket.getOutputStream().write(b);socket.getOutputStream().flush();}public void close()throws IOException{socket.close();}};}UsbManager manager=(UsbManager)context.getSystemService(Context.USB_SERVICE);String selected=prefs.getString("usb","");for(UsbDevice device:manager.getDeviceList().values())if(compatible(device)&&(selected.isEmpty()||selected.equals(device.getDeviceName()))){if(!manager.hasPermission(device)){Intent intent=new Intent(USB_PERMISSION).setPackage(context.getPackageName());int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?0x02000000:0);if(!permissionRequested.equals(device.getDeviceName())){permissionRequested=device.getDeviceName();manager.requestPermission(device,PendingIntent.getBroadcast(context,0,intent,flags));}throw new IOException("Autorisation USB requise");}return new UsbLink(manager,device);}throw new IOException("ESP32-C5 USB Serial/JTAG absent");}
 private static boolean compatible(UsbDevice d){if(d.getVendorId()!=0x303a||d.getProductId()!=0x1001)return false;for(int i=0;i<d.getInterfaceCount();i++)if(d.getInterface(i).getInterfaceClass()==10)return true;return false;}
 private static final class UsbLink implements Link {final UsbDeviceConnection connection;final UsbInterface data;final UsbEndpoint input,output;volatile boolean closed;
  UsbLink(UsbManager manager,UsbDevice device)throws IOException {connection=manager.openDevice(device);if(connection==null)throw new IOException("Ouverture USB refusée");UsbInterface found=null,control=null;UsbEndpoint in=null,out=null;for(int i=0;i<device.getInterfaceCount();i++){UsbInterface it=device.getInterface(i);if(it.getInterfaceClass()==2)control=it;if(it.getInterfaceClass()==10){found=it;for(int j=0;j<it.getEndpointCount();j++){UsbEndpoint ep=it.getEndpoint(j);if(ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK){if(ep.getDirection()==UsbConstants.USB_DIR_IN)in=ep;else out=ep;}}}}data=found;input=in;output=out;if(data==null||in==null||out==null||!connection.claimInterface(data,true)){connection.close();throw new IOException("Interface CDC-ACM indisponible");}if(control!=null){connection.claimInterface(control,true);byte[] coding={(byte)0x00,(byte)0xc2,1,0,0,0,8};connection.controlTransfer(0x21,0x20,0,control.getId(),coding,7,1000);connection.controlTransfer(0x21,0x22,3,control.getId(),null,0,1000);}}
  public int read(byte[] b)throws IOException {if(closed)throw new IOException("USB fermé");int n=connection.bulkTransfer(input,b,b.length,1000);return Math.max(0,n);}
  public void write(byte[] b)throws IOException {int offset=0;while(offset<b.length){int n=connection.bulkTransfer(output,b,offset,b.length-offset,2000);if(n<=0)throw new IOException("Écriture USB interrompue");offset+=n;}}
  public void close(){closed=true;connection.releaseInterface(data);connection.close();}}
 private interface AcceptedAction {void run(CanWire.Session session)throws Exception;}
 private void enqueue(Activity activity,ExecutorService worker,Runnable refresh,AcceptedAction action){
  final CanWire.Session accepted;
  try{accepted=sessions.capture(true);}catch(IOException e){lastError=e.getMessage();refresh.run();return;}
  worker.execute(()->{try{sessions.require(accepted);action.run(accepted);}catch(Exception e){lastError=e.getMessage();}activity.runOnUiThread(refresh);});
 }
 void settings(Activity activity,LinearLayout parent,Runnable refresh){
  SettingsUi.status(activity,parent,summary());
  button(activity,parent,"Configurer USB / TCP",()->configure(activity,refresh));
  button(activity,parent,prefs.getBoolean("enabled",false)?"Déconnecter":"Connecter",()->{prefs.edit().putBoolean("enabled",!prefs.getBoolean("enabled",false)).commit();permissionRequested="";restart();refresh.run();});
  button(activity,parent,"Publier la DBC sélectionnée sur ESP / Windows",()->enqueue(activity,dbc,refresh,session->{publish(session);lastError="DBC publiée";}));
  button(activity,parent,"Tester les sorties KEY (0–15)",()->{
   String[] values=new String[16];for(int i=0;i<16;i++)values[i]=Integer.toString(i);
   new AlertDialog.Builder(activity).setTitle("Masque KEY maintenu").setItems(values,(dialog,n)->enqueue(activity,commands,refresh,session->{keys(session,n);lastError="KEY appliqué : "+n;})).show();
  });
 }
 private void stopCurrent(){
  Thread oldThread;CanWire.Session old;
  synchronized(lifecycle){++lifecycleVersion;oldThread=thread;thread=null;old=sessions.detach();}
  if(oldThread!=null)oldThread.interrupt();disconnect(old);
 }
 private static void button(Activity a,LinearLayout p,String label,Runnable task){SettingsUi.action(a,p,label,task);}
 private void configure(Activity a,Runnable refresh){LinearLayout fields=new LinearLayout(a);fields.setOrientation(1);Spinner mode=new Spinner(a);mode.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,new String[]{"TCP IP:port","USB ESP32-C5 natif"}));mode.setSelection(prefs.getString("mode","tcp").equals("usb")?1:0);fields.addView(mode);EditText host=new EditText(a);host.setSingleLine();host.setHint("Adresse IP Windows");host.setText(prefs.getString("host","192.168.1.10"));fields.addView(host);EditText port=new EditText(a);port.setInputType(2);port.setText(Integer.toString(prefs.getInt("port",29500)));fields.addView(port);ArrayList<String> devices=new ArrayList<>();for(UsbDevice d:((UsbManager)context.getSystemService(Context.USB_SERVICE)).getDeviceList().values())if(compatible(d))devices.add(d.getDeviceName());Spinner usb=new Spinner(a);usb.setAdapter(new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,devices));int pos=devices.indexOf(prefs.getString("usb",""));if(pos>=0)usb.setSelection(pos);fields.addView(usb);new AlertDialog.Builder(a).setTitle("Transport CAN").setView(fields).setNegativeButton("Annuler",null).setPositiveButton("Enregistrer",(d,w)->{try{int n=Integer.parseInt(port.getText().toString());if(n<1||n>65535||host.getText().toString().trim().isEmpty())throw new IllegalArgumentException();stopCurrent();prefs.edit().putString("mode",mode.getSelectedItemPosition()==1?"usb":"tcp").putString("host",host.getText().toString().trim()).putInt("port",n).putString("usb",usb.getSelectedItem()==null?"":usb.getSelectedItem().toString()).putString("boot","").putLong("seq",0).commit();permissionRequested="";restart();refresh.run();}catch(Exception e){Toast.makeText(a,"Adresse ou port invalide",1).show();}}).show();}
 public void close(){synchronized(lifecycle){stopped=true;}stopCurrent();dbc.shutdownNow();commands.shutdownNow();context.unregisterReceiver(receiver);state(false,"Arrêté");}
}
