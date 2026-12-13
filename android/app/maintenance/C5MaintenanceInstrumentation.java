package com.fensoft.c4;
import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Explicit operator maintenance over Android USB. Probe/inspect never erase flash. */
public final class C5MaintenanceInstrumentation extends Instrumentation {
 private Bundle arguments;private Context context;private UsbManager manager;private JSONObject report=new JSONObject();
 private String serial="";private UsbDevice device;private C5RomUsb transport;private boolean entered,resetUsed;private String configuredUsb="",initialPath="";private File output;private java.io.Closeable lease;private C5FirmwareRepository.Prepared prepared;private C5FirmwareBundle manifest;private C5FirmwareRepository.Source localSource;private int lastProgress=-10;
 @Override public void onCreate(Bundle args){super.onCreate(args);arguments=args==null?new Bundle():args;start();}
 private void log(String message){Bundle update=new Bundle();update.putString("stream",message+"\n");sendStatus(0,update);}
 private void require(boolean value,String message)throws IOException{if(!value)throw new IOException(message);}
 @Override public void onStart(){
  context=getTargetContext();manager=(UsbManager)context.getSystemService(Context.USB_SERVICE);String mode=arguments.getString("mode","probe");Bundle result=new Bundle();Throwable failure=null;
  try{
   output=new File(context.getExternalFilesDir(null),"c5-maintenance-result.json");report.put("mode",mode);if("flash".equals(mode)||"verify".equals(mode)||"cache".equals(mode)||"recovery-check".equals(mode)||"recovery-flash".equals(mode))prepareBundle();
   if("kernel-lease".equals(mode)){stopCan();log("USB fully released for kernel serial diagnostic (180 seconds)");SystemClock.sleep(180000);}else if("cache".equals(mode))cacheBundle();else if("health".equals(mode))health();else {
   configuredUsb=context.getSharedPreferences("can_bridge",0).getString("usb","");stopCan();boolean initialAwaitBoot=Boolean.parseBoolean(arguments.getString("awaitBoot","false"));if(initialAwaitBoot)log("READY: waiting for USB attachment before acquiring the first boot messages");device=waitDevice(initialAwaitBoot?600000:(Boolean.parseBoolean(arguments.getString("noReset","false"))?45000:10000));if(Boolean.parseBoolean(arguments.getString("awaitReplug","false"))){serial=C5RomUsb.serial(device);device=waitForReplug(device);}initialPath=device.getDeviceName();serial=C5RomUsb.serial(device);report.put("usb_serial",serial);report.put("usb_path",initialPath);log("Exclusive Android USB acquired: "+initialPath);if(Boolean.parseBoolean(arguments.getString("clearPipes","false")))clearNativePipes();transport=new C5RomUsb(manager,device);checkEndpoints();if(Boolean.parseBoolean(arguments.getString("idleLines","false"))){transport.lines(false,false);log("CDC idle state: DTR/RTS released");}if(Boolean.parseBoolean(arguments.getString("hostReady","false"))){transport.lines(true,true);log("CDC host-open state asserted");}if(Boolean.parseBoolean(arguments.getString("dtrReady","false"))){transport.lines(true,false);log("CDC DTR asserted with RTS released");}
   if("rom-sync".equals(mode)){C5RomProtocol rom=new C5RomProtocol(trace(transport),()->false);rom.beginOperation(5000);rom.sync();report.put("rom_sync",true);report.put("security_info",java.util.Arrays.toString(rom.command(0x14,new byte[0],0,2000).data));log("ROM download mode positively identified without reset or flash");}else if("recovery-flash".equals(mode))recoveryFlash();else if("beacon-check".equals(mode))passiveBeacon();else if("recovery-check".equals(mode))recoveryCheck();else if("owned-probe".equals(mode)){report.put("usb_fd",((UsbDeviceConnection)field(transport,"connection")).getFileDescriptor());log("USB connection open exclusively; 20 seconds for process/reader audit");SystemClock.sleep(20000);probe();}else if("probe".equals(mode))probe();
   else if("inspect".equals(mode)||"flash".equals(mode)||"verify".equals(mode)){
    C5RomFlasher flasher=null;C5RomFlasher.Inspection inspected=null;
    for(int attempt=0;attempt<3;attempt++){
     entered=!Boolean.parseBoolean(arguments.getString("noReset","false"));resetUsed=entered;try{
      if(!Boolean.parseBoolean(arguments.getString("noReset","false"))){
       transport.lines(true,true);SystemClock.sleep(100);
       transport.lines(true,false);transport.lines(false,false);SystemClock.sleep(100);
       transport.lines(true,false);transport.lines(true,false);SystemClock.sleep(100);
       transport.lines(true,true);transport.lines(false,true);transport.lines(false,true);SystemClock.sleep(100);
       transport.lines(false,true);transport.lines(false,false);
      }else log("Using operator-selected ROM mode; USB reset lines untouched");
     }catch(IOException reenumerated){log("ROM entry: "+reenumerated.getMessage());}SystemClock.sleep(700+attempt*300);
     // Native USB Serial/JTAG remains enumerated on this board. Keep the port
     // open across reset, as esptool does; reopening changes CDC control state.
     if(attempt==1||!manager.getDeviceList().containsKey(device.getDeviceName())){transport.close();device=waitDevice(45000);transport=new C5RomUsb(manager,device);}
     flasher=new C5RomFlasher(trace(transport),()->false,(written,total)->{int percent=(int)((long)written*100/total);if(percent>=lastProgress+10){lastProgress=percent;log("Flash "+percent+" %");}});
     try{inspected=flasher.inspect();entered=true;resetUsed=true;break;}catch(IOException sync){if(attempt==2||!sync.getMessage().startsWith("ROM sync failed"))throw sync;log("Retrying read-only ROM entry; no erase has occurred");transport.close();device=waitDevice(45000);transport=new C5RomUsb(manager,device);checkEndpoints();if(Boolean.parseBoolean(arguments.getString("idleLines","false"))){transport.lines(false,false);log("CDC idle state: DTR/RTS released");}if(Boolean.parseBoolean(arguments.getString("hostReady","false")))transport.lines(true,true);SystemClock.sleep(500);}
    }
    require(inspected!=null,"ROM identity unavailable");Field romField=C5RomFlasher.class.getDeclaredField("rom");romField.setAccessible(true);report.put("rom_download_port",((C5RomProtocol)romField.get(flasher)).readRegister(inspected.device.revision==1?0x4085f51c:0x4085f514));describe(inspected);log("ROM inspection: revision "+inspected.device.revision+", version "+inspected.version+", device "+inspected.deviceId);if("flash".equals(mode)||"verify".equals(mode))installOrVerify(flasher,inspected,"flash".equals(mode));else {report.put("nvs_md5",flasher.preservedDataDigest(0x9000,0x6000));report.put("littlefs_md5",flasher.preservedDataDigest(0x200000,0xe00000));log("Read-only NVS/LittleFS MD5 validated");C5RomFlasher.Inspection repeated=flasher.inspect();require(repeated.deviceId.equals(inspected.deviceId)&&repeated.elfSha256.equals(inspected.elfSha256),"ROM session changed after data check");log("ROM session stable after long data verification");}
   }else throw new IOException("Unsupported maintenance mode");
   }

  }catch(Throwable error){failure=error;log("MAINTENANCE FAILED: "+error);}
  finally{
   try{
    if(entered){if(transport==null){device=waitDevice(10000);transport=new C5RomUsb(manager,device);}transport.startApplication();SystemClock.sleep(600);}
    if(transport!=null){transport.close();transport=null;}
    if(resetUsed){UsbDevice restored=waitDevice(45000);android.content.SharedPreferences prefs=context.getSharedPreferences("can_bridge",0);String current=prefs.getString("usb","");
     UsbDevice previousDevice=manager.getDeviceList().get(configuredUsb);boolean pinned=report.optString("device_id").equals(arguments.getString("expectedId",""))&&!report.optString("device_id").isEmpty();boolean stale=previousDevice==null||!C5RomUsb.compatible(previousDevice);
     if(!configuredUsb.isEmpty()&&current.equals(configuredUsb)&&(configuredUsb.equals(initialPath)||(pinned&&stale))){require(serial.equals(C5RomUsb.serial(restored)),"Reset device serial changed");require(prefs.edit().putString("usb",restored.getDeviceName()).commit(),"Cannot refresh USB selection");report.put("restored_usb_path",restored.getDeviceName());}
    }
   }catch(Throwable cleanup){if(failure==null)failure=cleanup;log("USB restore failed: "+cleanup);}
   if(transport!=null)transport.close();
   try{if(lease!=null)lease.close();}catch(Throwable resume){if(failure==null)failure=resume;log("CAN resume failed: "+resume);}
  }
  if(failure==null&&("recovery-check".equals(mode)||"recovery-flash".equals(mode))){try{observeRecoveryBoot();health();}catch(Throwable error){failure=error;log("Recovery health failed: "+error);}}
  try{report.put("operation_state","finished");report.put("success",failure==null);if(failure!=null){report.put("error",failure.toString());JSONArray causes=new JSONArray();for(Throwable cause=failure;cause!=null;cause=cause.getCause())causes.put(cause.toString());report.put("error_chain",causes);}if(output!=null){try(FileOutputStream file=new FileOutputStream(output)){file.write(report.toString(2).getBytes("UTF-8"));file.getFD().sync();}}}catch(Exception write){failure=write;log("Report failed: "+write);}
  result.putString("stream",(failure==null?"PASS":"FAIL")+" C5 maintenance "+mode+"\n"+report.toString()+"\n");finish(failure==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
 }
 private Object field(Object owner,String name)throws Exception{Field value=owner.getClass().getDeclaredField(name);value.setAccessible(true);return value.get(owner);}
 private void clearNativePipes()throws Exception{
  UsbDeviceConnection raw=manager.openDevice(device);require(raw!=null,"USB open for pipe reset failed");List<UsbInterface> claimed=new ArrayList<>();
  try{
   for(int i=0;i<device.getInterfaceCount();i++){UsbInterface iface=device.getInterface(i);if(iface.getInterfaceClass()==2||iface.getInterfaceClass()==10){require(raw.claimInterface(iface,true),"Cannot claim pipe reset interface");claimed.add(iface);}}
   Method ioctl=null;for(Method m:android.system.Os.class.getDeclaredMethods())if(m.getName().equals("ioctlInt")&&m.getParameterTypes().length==3){ioctl=m;break;}
   require(ioctl!=null,"Native ioctlInt unavailable");ioctl.setAccessible(true);Constructor<?> arg=ioctl.getParameterTypes()[2].getDeclaredConstructor(int.class);arg.setAccessible(true);
   try(ParcelFileDescriptor duplicate=ParcelFileDescriptor.fromFd(raw.getFileDescriptor())){
    for(int ep:new int[]{0x81,0x01}){Object result=ioctl.invoke(null,duplicate.getFileDescriptor(),(int)0x80045515,arg.newInstance(ep));report.put("usb_clear_pipe_"+ep,result);log("Native USB pipe toggle reset "+ep+": "+result);}
   }
  }finally{for(UsbInterface iface:claimed)raw.releaseInterface(iface);raw.close();}
 }
 private UsbDevice waitForReplug(UsbDevice previous)throws Exception{
  require(!serial.isEmpty(),"USB serial required before replug observation");report.put("before_replug_path",previous.getDeviceName());log("READY: unplug ESP USB, wait five seconds, reconnect to head unit; listening before enumeration");long end=SystemClock.elapsedRealtime()+180000;
  while(manager.getDeviceList().containsKey(previous.getDeviceName())&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(25);
  require(!manager.getDeviceList().containsKey(previous.getDeviceName()),"No USB unplug observed");report.put("usb_detach_observed",true);log("ESP USB detach observed; waiting for same serial");UsbDevice next=waitDevice(90000);report.put("usb_reattach_observed",true);log("Same ESP reattached: "+next.getDeviceName());return next;
 }
 private boolean awaitRecoveryBoot()throws Exception{
  report.put("stage","await-physical-boot");log("Waiting up to 90 seconds for ESP RESET/EN, without BOOT");
  C5RomProtocol.Transport port=trace(transport);CanWire.Lines lines=new CanWire.Lines();byte[] bytes=new byte[64];int[] found={0};long end=SystemClock.elapsedRealtime()+90000,last=0;
  while(SystemClock.elapsedRealtime()<end&&found[0]==0){
   long now=SystemClock.elapsedRealtime();if(now-last>=1000){port.write("{\"type\":\"hello\",\"version\":1,\"boot\":\"\",\"after\":\"0\"}\n".getBytes("US-ASCII"));last=now;}
   int n=port.read(bytes,100);if(n<0)throw new IOException("ESP detached during reset observation");if(n>0)lines.feed(Arrays.copyOf(bytes,n),line->{if(!line.startsWith("{"))return;try{JSONObject m=new JSONObject(line);if("bootloader".equals(m.optString("type"))){require(m.optInt("protocol")==1&&"C5BL1".equals(m.optString("loader")),"Unexpected loader");port.write(C5RecoveryWire.command(1,"HOLD").getBytes("US-ASCII"));found[0]=1;log("Physical bootloader announcement captured and held");}else if("hello".equals(m.optString("type"))&&m.optJSONObject("firmware")!=null){String id=m.getJSONObject("firmware").optString("device_id").replace(":","").toLowerCase(Locale.ROOT);require(id.equals(arguments.getString("expectedId")),"Unexpected application USB identity");found[0]=2;log("Valid application hello captured; recovery will be requested over USB");}}catch(JSONException partial){log("Partial startup JSON ignored");}});
  }
  require(found[0]!=0,"No bootloader or application hello after attachment");return found[0]==1;
 }
 private void recoveryCheck()throws Exception{
  boolean await=Boolean.parseBoolean(arguments.getString("awaitBoot","false"))||Boolean.parseBoolean(arguments.getString("awaitReplug","false"));boolean fromApplication=!await;if(await)fromApplication=!awaitRecoveryBoot();report.put("stage","recovery-connect");C5RecoveryClient client=new C5RecoveryClient(trace(transport),()->false);JSONObject announced=client.connect(fromApplication);report.put("stage","recovery-identity");JSONObject identity=announced.getJSONObject("firmware");
  String id=identity.getString("device_id").replace(":","").toLowerCase(Locale.ROOT);
  require(id.equals(arguments.getString("expectedId")),"Recovery device ID changed");require(identity.getInt("revision")==Integer.parseInt(arguments.getString("expectedRevision")),"Recovery revision changed");
  require(identity.getString("version").equals(arguments.getString("expectedVersion"))&&identity.getString("app_elf_sha256").equals(arguments.getString("expectedElf")),"Recovery app identity changed");require(identity.getString("partition_table_sha256").equals(arguments.getString("expectedPartition")),"Recovery table identity changed");require(announced.getBoolean("app_valid"),"Installed application is invalid");
  ByteArrayOutputStream table=new ByteArrayOutputStream();for(int at=0;at<4096;at+=256)table.write(client.read(0x10000+at,256));require(C5FirmwareBundle.digest(table.toByteArray()).equals(arguments.getString("expectedPartition")),"Actual recovery table differs");
  report.put("device_id",id);report.put("recovery_announcement",announced);report.put("recovery_partitions",client.request("PARTITIONS").getJSONArray("partitions"));report.put("recovery_table_verified",true);report.put("no_reset_lines",true);report.put("flash_performed",false);
  // Keep the positively pinned loader held. The normal CAN owner must detect it,
  // send BOOT itself and expose Booting before reporting Connected.
  resetUsed=true;log("C5BL1 identity/partition reads verified without ROM/reset/flash; returning held loader to normal CAN owner");
 }
 private String protectedPrefix(C5RecoveryClient client)throws Exception{
  java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");for(int at=0x2000;at<0x20000;at+=256)sha.update(client.read(at,256));return C5RecoveryWire.hex(sha.digest());
 }
 private void saveProgress()throws Exception{
  report.put("operation_state","running");try(FileOutputStream file=new FileOutputStream(output)){file.write(report.toString(2).getBytes("UTF-8"));file.getFD().sync();}
 }
 private void recoveryFlash()throws Exception{
  recoveryCheck();
  C5RecoveryClient client=new C5RecoveryClient(trace(transport),()->false);JSONObject held=client.connect(false);JSONObject id=held.getJSONObject("firmware");
  C5UpdatePolicy.Device actual=new C5UpdatePolicy.Device(id.getInt("revision"),id.getInt("flash_bytes"),id.getInt("app_offset"),id.getInt("app_partition_size"),id.getString("partition_table_sha256"),C5UpdatePolicy.PROJECT,id.getString("version"),id.getString("app_elf_sha256"),id.getString("device_id").replace(":",""),id.getBoolean("secure_boot"),id.getBoolean("flash_encryption"));
  require(actual.id.equals(arguments.getString("expectedId"))&&actual.elfSha256.equals(arguments.getString("expectedElf"))&&actual.version.equals(arguments.getString("expectedVersion")),"Pinned recovery identity changed before write");
  require(!C5FirmwareVersion.development(actual.version)||Boolean.parseBoolean(arguments.getString("replaceDevelopment","false")),"Explicit development replacement required");
  C5UpdatePolicy.Profile profile=C5UpdatePolicy.select(manifest.profiles,actual);byte[] image=prepared.image(profile);C5RomFlasher.validateImage(image,profile.imageSha256,C5UpdatePolicy.PROJECT,actual.revision);
  String before=protectedPrefix(client);report.put("before_protected_sha256",before);report.put("stage","recovery-app-write");report.put("target_elf_sha256",profile.elfSha256);report.put("target_sha256",profile.imageSha256);log("Protected loader/table/NVS/PHY prefix verified; explicit app-only C5BL1 write starts");
  report.remove("flash_performed");report.put("flash_attempted",true);report.put("flash_outcome","unknown_or_partial");saveProgress();
  client.flash(image,profile,(written,total)->{int percent=(int)((long)written*100/total);if(percent>=lastProgress+10){lastProgress=percent;log("C5BL1 flash "+percent+" %");}});
  report.put("flash_performed",true);report.put("flash_outcome","verified");report.put("image_verified",true);saveProgress();require(before.equals(protectedPrefix(client)),"Loader/table/NVS/PHY changed");report.put("protected_prefix_unchanged",true);log("C5BL1 END SHA and unchanged protected prefix verified");
  client.boot(()->log("Booting verified application for identity proof"));JSONObject boot=bootHello();JSONObject identity=boot.getJSONObject("firmware");require(profile.version.equals(identity.getString("version"))&&profile.elfSha256.equals(identity.getString("app_elf_sha256"))&&actual.id.equals(identity.getString("device_id").replace(":","")),"Booted image does not match local target");report.put("boot",boot);
  C5RecoveryClient again=new C5RecoveryClient(trace(transport),()->false);JSONObject observed=again.connect(true);require(profile.elfSha256.equals(observed.getJSONObject("firmware").getString("app_elf_sha256")),"Reopened loader sees wrong installed image");
  cacheBundle();report.put("flash_performed",true);report.put("stage","return-held-to-normal-owner");log("New application boot identity proved and cached; held loader returns to normal CAN owner");
 }
 private void passiveBeacon()throws Exception{
  report.put("application_tx_bytes",0);JSONArray messages=new JSONArray();long end=SystemClock.elapsedRealtime()+28000;CanWire.Lines lines=new CanWire.Lines();byte[] buffer=new byte[64];C5RomProtocol.Transport port=trace(transport);
  while(SystemClock.elapsedRealtime()<end&&messages.length()<3){int n=port.read(buffer,100);if(n<0)throw new IOException("USB detached during passive beacon test");if(n>0)lines.feed(Arrays.copyOf(buffer,n),line->{if(!line.startsWith("{"))return;try{JSONObject m=new JSONObject(line);if("usb_beacon".equals(m.optString("type"))){require(m.getInt("version")==1,"Unknown beacon version");messages.put(m);log("Passive ESP beacon: "+m);}}catch(JSONException truncated){log("Ignored partial startup line while passively listening");}});}
  report.put("beacons",messages);require(messages.length()>=2,"No repeated ESP beacon received without hello");
 }
 private void observeRecoveryBoot()throws Exception{
  long deadline=SystemClock.elapsedRealtime()+30000;boolean booting=false;JSONArray states=new JSONArray();String last="";
  while(SystemClock.elapsedRealtime()<deadline){CanBridge bridge=SimulationService.canBridge;if(bridge!=null){String state=(String)field(bridge,"status");if(!state.equals(last)){states.put(state);last=state;log("Recovery connection: "+I18n.message(state));}if("Booting…".equals(state))booting=true;if(Boolean.TRUE.equals(field(bridge,"connected"))){require(booting,"Connected without observable Booting state");report.put("recovery_states",states);report.put("booting_observed",true);return;}}SystemClock.sleep(10);}
  report.put("recovery_states",states);throw new IOException("Normal CAN owner did not boot the held recovery loader");
 }
 private void health()throws Exception{
  String language=I18n.language(context),localized=I18n.message("Reconnexion : Handshake ESP requis : Handshake requis");report.put("ui_language",language);report.put("translated_reconnect",localized);if("en".equals(language))require("Reconnecting: CAN Gateway handshake required: Handshake required".equals(localized),"Connection status contains untranslated French: "+localized);
  String target=arguments.getString("targetVersion","1.2.0");long end=SystemClock.elapsedRealtime()+30000;CanBridge bridge=null;C5FirmwareUpdater updater=null;
  JSONArray warmup=new JSONArray();report.put("warmup",warmup);long lastSample=0,readySince=0,lastGeneration=-1;
  while(SystemClock.elapsedRealtime()<end){bridge=SimulationService.canBridge;if(bridge!=null){updater=(C5FirmwareUpdater)field(bridge,"firmware");if(SystemClock.elapsedRealtime()-lastSample>=2000){JSONObject data=new JSONObject();data.put("enabled",context.getSharedPreferences("can_bridge",0).getBoolean("enabled",false));data.put("status",field(bridge,"status"));data.put("error",field(bridge,"lastError"));data.put("dbc",field(bridge,"dbcStatus"));data.put("plugin",field(bridge,"pluginStatus"));data.put("phase",field(updater,"phase"));data.put("version",updater.reportedVersion());data.put("target",updater.versionLabel());data.put("pending",String.valueOf(((java.util.Map<?,?>)field(bridge,"pending")).keySet()));warmup.put(data);lastSample=SystemClock.elapsedRealtime();}if(Boolean.TRUE.equals(field(bridge,"connected"))&&target.equals(updater.reportedVersion())&&"current".equals(field(updater,"phase"))){long active=(Long)field(field(bridge,"sessions"),"generation");if(active!=lastGeneration){lastGeneration=active;readySince=SystemClock.elapsedRealtime();}if(SystemClock.elapsedRealtime()-readySince>=2000)break;}else{readySince=0;lastGeneration=-1;}}SystemClock.sleep(200);}
  require(bridge!=null&&updater!=null&&Boolean.TRUE.equals(field(bridge,"connected"))&&target.equals(updater.reportedVersion())&&"current".equals(field(updater,"phase")),"CAN/current firmware did not become ready");
  long lifecycle=(Long)field(bridge,"lifecycleVersion");JSONArray samples=new JSONArray();long begin=SystemClock.elapsedRealtime();String baselineBoot=context.getSharedPreferences("can_bridge",0).getString("boot","");String baselineError=(String)field(bridge,"lastError");long baselineGeneration=(Long)field(field(bridge,"sessions"),"generation");report.put("samples",samples);report.put("baseline_error",baselineError);
  for(int n=0;n<7;n++){
   JSONObject observed=new JSONObject();observed.put("elapsed_ms",SystemClock.elapsedRealtime()-begin);observed.put("connected",field(bridge,"connected"));observed.put("status",field(bridge,"status"));observed.put("last_error",field(bridge,"lastError"));observed.put("lifecycle",field(bridge,"lifecycleVersion"));observed.put("session_generation",field(field(bridge,"sessions"),"generation"));observed.put("boot",context.getSharedPreferences("can_bridge",0).getString("boot",""));observed.put("dbc_status",field(bridge,"dbcStatus"));observed.put("plugin_status",field(bridge,"pluginStatus"));observed.put("capture_status",field(bridge,"captureStatus"));observed.put("pending",String.valueOf(((java.util.Map<?,?>)field(bridge,"pending")).keySet()));samples.put(observed);
   require(bridge==SimulationService.canBridge&&Boolean.TRUE.equals(field(bridge,"connected")),"CAN disconnected during health observation");require(lifecycle==((Long)field(bridge,"lifecycleVersion")),"CAN owner restarted during health observation");require(target.equals(updater.reportedVersion())&&target.equals(updater.versionLabel()),"Firmware version/target changed");
   require(baselineBoot.equals(observed.getString("boot")),"ESP rebooted during observation");require(observed.getString("last_error").equals(baselineError),"New CAN error: "+observed.getString("last_error"));require(baselineGeneration==((Long)field(field(bridge,"sessions"),"generation")),"CAN session reconnected during observation");
   JSONObject sample=new JSONObject();sample.put("elapsed_ms",SystemClock.elapsedRealtime()-begin);sample.put("status",field(bridge,"status"));sample.put("last_error",field(bridge,"lastError"));samples.put(sample);log("Health "+(n*5)+" s: "+I18n.message((String)field(bridge,"status"))+", firmware "+updater.reportedVersion());if(n<6)SystemClock.sleep(5000);
  }
  report.put("ui_connection_status",SimulationService.snapshot().optString("canConnection"));report.put("firmware_version",updater.reportedVersion());report.put("target_version",updater.versionLabel());report.put("observed_ms",SystemClock.elapsedRealtime()-begin);report.put("lifecycle",lifecycle);report.put("samples",samples);report.put("firmware_info",new JSONArray(java.util.Arrays.asList(updater.information())));require(new File(context.getFilesDir(),"c5-firmware/"+target+".bundle").isFile(),"Verified local firmware cache missing");
 }
 private C5RomProtocol.Transport trace(C5RomProtocol.Transport port){return new C5RomProtocol.Transport(){boolean syncing;int saved;
  public void write(byte[] packet)throws IOException{syncing=packet.length>2&&(packet[2]&255)==8;port.write(packet);try{report.put("usb_tx_bytes",report.optInt("usb_tx_bytes")+packet.length);}catch(Exception ignored){}}
  public int read(byte[] bytes,int timeout)throws IOException{byte[] packet=new byte[Math.min(64,bytes.length)];int count=port.read(packet,timeout);if(count>0){System.arraycopy(packet,0,bytes,0,count);try{report.put("usb_rx_bytes",report.optInt("usb_rx_bytes")+count);if(report.optString("usb_rx_prefix").length()<1024){StringBuilder raw=new StringBuilder();for(int i=0;i<count;i++)raw.append(String.format(Locale.ROOT,"%02x",bytes[i]&255));report.put("usb_rx_prefix",report.optString("usb_rx_prefix")+raw);}}catch(Exception ignored){}}if(syncing&&count>0&&saved<512){StringBuilder value=new StringBuilder();for(int n=0;n<Math.min(count,512-saved);n++)value.append(String.format(Locale.ROOT,"%02x",bytes[n]&255));try{report.put("rom_sync_rx",report.optString("rom_sync_rx")+value);}catch(Exception ignored){}saved+=count;}return count;}
 };}
 private void checkEndpoints()throws Exception{
  UsbDeviceConnection connection=(UsbDeviceConnection)field(transport,"connection");
  for(String name:new String[]{"input","output"}){UsbEndpoint endpoint=(UsbEndpoint)field(transport,name);byte[] status=new byte[2];int count=connection.controlTransfer(0x82,0,0,endpoint.getAddress(),status,2,1000);report.put("usb_"+name+"_status",count==2?(status[0]&255):-1);report.put("usb_"+name+"_packet",endpoint.getMaxPacketSize());
   if(count==2&&(status[0]&1)!=0){require(connection.controlTransfer(0x02,1,0,endpoint.getAddress(),null,0,1000)>=0,"Cannot clear stalled USB endpoint");log("Cleared stalled USB "+name+" endpoint");}
  }
 }
 private void stopCan()throws Exception{
  long end=SystemClock.elapsedRealtime()+15000;while(SimulationService.canBridge==null&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(50);
  CanBridge bridge=SimulationService.canBridge;require(bridge!=null,"CAN service unavailable");lease=bridge.pauseForOperatorMaintenance();SystemClock.sleep(2500);log("Normal CAN reader paused; foreground service and preferences preserved");
 }
 private UsbDevice waitDevice(long timeout)throws IOException{
  long end=SystemClock.elapsedRealtime()+timeout;String requested="";
  while(SystemClock.elapsedRealtime()<end){List<UsbDevice> devices=new ArrayList<>();UsbDevice selected=null;
   for(UsbDevice candidate:manager.getDeviceList().values())if(C5RomUsb.compatible(candidate)){devices.add(candidate);if(!serial.isEmpty()&&manager.hasPermission(candidate)&&serial.equals(C5RomUsb.serial(candidate)))selected=candidate;}
   if(selected==null){require(devices.size()<=1,"Ambiguous USB C5 devices");if(devices.size()==1)selected=devices.get(0);}
   if(selected!=null){if(manager.hasPermission(selected)){require(serial.isEmpty()||serial.equals(C5RomUsb.serial(selected)),"USB serial changed");return selected;}
    if(!requested.equals(selected.getDeviceName())){requested=selected.getDeviceName();int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?0x02000000:0);manager.requestPermission(selected,PendingIntent.getBroadcast(context,918,new Intent("com.fensoft.c4.MAINTENANCE_USB").setPackage(context.getPackageName()),flags));}}
   SystemClock.sleep(100);
  }throw new IOException("USB C5/permission timeout");
 }
 private void probe()throws Exception{
  JSONArray messages=new JSONArray();boolean helloSeen=false;ByteArrayOutputStream line=new ByteArrayOutputStream();byte[] buffer=new byte[2048];long start=SystemClock.elapsedRealtime(),lastHello=0;
  while(SystemClock.elapsedRealtime()-start<12000&&messages.length()<32){long now=SystemClock.elapsedRealtime();if(now-lastHello>1000){transport.write((helloSeen?"{\"type\":\"ping\",\"rid\":\"heartbeat\"}\n":"{\"type\":\"hello\",\"version\":1,\"boot\":\"\",\"after\":\"0\"}\n").getBytes("UTF-8"));lastHello=now;}
   int read=transport.read(buffer,100);for(int n=0;n<read;n++){if(buffer[n]==10){String text=new String(line.toByteArray(),"UTF-8").trim();line.reset();if(!text.isEmpty()){messages.put(text);if(text.startsWith("{")){try{if("hello".equals(new JSONObject(text).optString("type")))helloSeen=true;}catch(Exception ignored){}}log("USB RX: "+text);}}else{require(line.size()<8192,"Oversized USB diagnostic line");line.write(buffer[n]);}}
  }report.put("messages",messages);require(messages.length()>0,"No USB application reply");
 }
 private void prepareBundle()throws Exception{
  require("local-build".equals(arguments.getString("operator")),"Explicit operator context required");String version=arguments.getString("targetVersion","");String pinnedIndex=arguments.getString("bundleSha","");require(pinnedIndex.matches("[0-9a-f]{64}"),"Pinned local index digest missing");
  String selected=C5FirmwareRepository.version(context.getSharedPreferences("c5_firmware_updates",0).getString("version",""),C5FirmwareBundle.installedVersion(context));require(version.equals(selected),"Selected Android target differs from local target");report.put("selected_target",selected);
  boolean embedded=false;try(InputStream input=context.getAssets().open("firmware/index.json")){embedded=true;require(C5FirmwareBundle.digest(C5FirmwareRepository.readBounded(input,131072)).equals(pinnedIndex),"A divergent embedded bundle would override local cache");}catch(FileNotFoundException missing){}report.put("embedded_bundle",embedded);
  File directory=new File(context.getExternalFilesDir(null),"c5-local-bundle");
  localSource=(asset,limit)->{File file=new File(directory,"firmware-index.json".equals(asset)?"index.json":asset);byte[] raw;try(InputStream input=new FileInputStream(file)){raw=C5FirmwareRepository.readBounded(input,limit);}if("firmware-index.json".equals(asset)&&!C5FirmwareBundle.digest(raw).equals(pinnedIndex))throw new IOException("Transferred index digest changed");return raw;};
  prepared=C5FirmwareRepository.load(version,new File(context.getFilesDir(),"unused-maintenance-staging"),localSource,(asset,limit)->{throw new IOException("Network is not a local maintenance source");},C5FirmwareBundle::parse);manifest=(C5FirmwareBundle)prepared.manifest;log("Both local profiles verified before USB maintenance");
 }
 private void installOrVerify(C5RomFlasher flasher,C5RomFlasher.Inspection actual,boolean write)throws Exception{
  require(actual.deviceId.equals(arguments.getString("expectedId")),"Pinned device identity changed");require(actual.version.equals(arguments.getString("expectedVersion")),"Pinned current version changed");require(actual.elfSha256.equals(arguments.getString("expectedElf")),"Pinned current ELF changed");require(actual.partitionTableSha256.equals(arguments.getString("expectedPartition")),"Pinned partition table changed");require(actual.device.revision==Integer.parseInt(arguments.getString("expectedRevision","-1")),"Pinned silicon revision changed");require(C5UpdatePolicy.PROJECT.equals(actual.project),"Unknown project");
  C5UpdatePolicy.Device running=new C5UpdatePolicy.Device(actual.device.revision,actual.device.flashBytes,C5UpdatePolicy.APP_OFFSET,C5UpdatePolicy.APP_SIZE,actual.partitionTableSha256,actual.project,actual.version,actual.elfSha256,actual.deviceId,false,false);
  C5UpdatePolicy.Profile profile=C5UpdatePolicy.select(manifest.profiles,running);byte[] image=prepared.image(profile);report.put("target_version",profile.version);report.put("target_sha256",profile.imageSha256);
  if(write){
   report.put("stage","before-data");String nvs=flasher.preservedDataDigest(0x9000,0x6000),fs=flasher.preservedDataDigest(0x200000,0xe00000);report.put("before_nvs_md5",nvs);report.put("before_littlefs_md5",fs);log("NVS and LittleFS digests saved; app-only flash begins");
   C5RomFlasher.Expected expected=new C5RomFlasher.Expected(profile.imageSha256,C5UpdatePolicy.PROJECT,actual.device.revision,actual.partitionTableSha256,actual.deviceId,actual.elfSha256,actual.version);report.put("stage","write-application");
   flasher.flashLocalMaintenance(image,expected,Boolean.parseBoolean(arguments.getString("replaceDevelopment","false")));report.put("image_verified",true);log("Written application MD5 verified");report.put("stage","verify-data");
   require(nvs.equals(flasher.preservedDataDigest(0x9000,0x6000)),"NVS digest changed");require(fs.equals(flasher.preservedDataDigest(0x200000,0xe00000)),"LittleFS digest changed");report.put("nvs_md5",nvs);report.put("littlefs_md5",fs);report.put("data_preserved",true);log("NVS/LittleFS unchanged");
  }else{
   require(profile.version.equals(actual.version)&&profile.elfSha256.equals(actual.elfSha256),"Read-only verification does not match installed target");report.put("stage","read-only-application");flasher.verifyApplicationDigest(image);report.put("image_verified",true);report.put("read_only_verification",true);log("Installed application MD5 matches local image; no flash performed");
   report.put("stage","read-only-data");report.put("nvs_md5",flasher.preservedDataDigest(0x9000,0x6000));report.put("littlefs_md5",flasher.preservedDataDigest(0x200000,0xe00000));
  }
  report.put("stage","boot-and-cache");
  transport.startApplication();entered=false;transport.close();transport=null;SystemClock.sleep(500);device=waitDevice(45000);transport=new C5RomUsb(manager,device);
  JSONObject hello=bootHello();JSONObject identity=hello.getJSONObject("firmware");require(profile.version.equals(identity.getString("version"))&&profile.elfSha256.equals(identity.getString("app_elf_sha256")),"Booted firmware does not match local image");require(actual.deviceId.equals(identity.getString("device_id").replace(":","").toLowerCase(Locale.ROOT)),"Booted device identity changed");report.put("boot",hello);log("Boot hello verified: "+profile.version+" "+profile.id);
  C5FirmwareRepository.Prepared cached=C5FirmwareRepository.replaceLocal(profile.version,new File(context.getFilesDir(),"c5-firmware"),localSource,C5FirmwareBundle::parse);
  require(((C5FirmwareBundle)cached.manifest).fingerprint.equals(manifest.fingerprint),"Local cache differs from flashed bundle");context.getSharedPreferences("c5_firmware_updates",0).edit().putString("local_version",profile.version).putString("local_fingerprint",manifest.fingerprint).commit();report.put("local_cache_ready",true);if(SimulationService.canBridge!=null)SimulationService.canBridge.operatorFirmwareCacheChanged();
 }
 private void cacheBundle()throws Exception{
  String version=arguments.getString("targetVersion","");C5FirmwareRepository.Prepared cached=C5FirmwareRepository.replaceLocal(version,new File(context.getFilesDir(),"c5-firmware"),localSource,C5FirmwareBundle::parse);
  require(((C5FirmwareBundle)cached.manifest).fingerprint.equals(manifest.fingerprint),"Provisioned cache differs from verified source");
  require(context.getSharedPreferences("c5_firmware_updates",0).edit().putString("local_version",version).putString("local_fingerprint",manifest.fingerprint).commit(),"Cannot save local provenance");
  report.put("local_cache_ready",true);if("cache".equals(arguments.getString("mode")))report.put("usb_opened",false);report.put("target_version",version);report.put("bundle_sha256",manifest.fingerprint);
  if(SimulationService.canBridge!=null)SimulationService.canBridge.operatorFirmwareCacheChanged();log("cache".equals(arguments.getString("mode"))?"Both local profiles cached and verified; no USB/flash operation":"Both local profiles cached and verified after application deployment");
 }
 private JSONObject bootHello()throws Exception{
  ByteArrayOutputStream line=new ByteArrayOutputStream();byte[] buffer=new byte[2048];long end=SystemClock.elapsedRealtime()+30000,last=0;
  while(SystemClock.elapsedRealtime()<end){long now=SystemClock.elapsedRealtime();if(now-last>1000){transport.write("{\"type\":\"hello\",\"version\":1,\"boot\":\"\",\"after\":\"0\"}\n".getBytes("UTF-8"));last=now;}
   int count=transport.read(buffer,100);for(int n=0;n<count;n++){if(buffer[n]==10){String text=new String(line.toByteArray(),"UTF-8").trim();line.reset();if(text.startsWith("{")){JSONObject message=new JSONObject(text);if("hello".equals(message.optString("type")))return message;}}else{require(line.size()<8192,"Oversized boot hello");line.write(buffer[n]);}}
  }throw new IOException("Updated application hello timeout");
 }
 private void describe(C5RomFlasher.Inspection i)throws Exception{
  report.put("revision",i.device.revision);report.put("flash_bytes",i.device.flashBytes);report.put("device_id",i.deviceId);report.put("project",i.project);report.put("version",i.version);report.put("elf_sha256",i.elfSha256);report.put("partition_sha256",i.partitionTableSha256);
 }
}
