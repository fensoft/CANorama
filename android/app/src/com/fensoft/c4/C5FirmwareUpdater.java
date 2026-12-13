package com.fensoft.c4;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One connection-owner executes firmware updates while the normal CAN session is closed. */
final class C5FirmwareUpdater {
    interface ConnectionState {void accept(String text);}
    private final Context context;private final UsbManager manager;private final SharedPreferences preferences;
    private final String permissionAction;private final Set<String> attempts=new HashSet<>();
    private volatile boolean busy;private volatile String phase="",detail="";private volatile int progress=-1;
    private C5FirmwareBundle bundle;private String bundleVersion="";private Thread loader;private long generation,lastLoad;private boolean closed;private final Runnable prepared;
    private volatile String observedVersion="",observedId="",observedRevision="";
    private C5UpdatePolicy.Profile pending;private String pendingId="";
    C5FirmwareUpdater(Context context,String permissionAction,Runnable prepared){this.prepared=prepared;this.context=context.getApplicationContext();this.permissionAction=permissionAction;manager=(UsbManager)context.getSystemService(Context.USB_SERVICE);preferences=context.getSharedPreferences("c5_firmware_updates",0);}
    boolean busy(){return busy;}
    String status(){if(C5FirmwareVersion.development(observedVersion)||"development".equals(phase))return CanLinkTexts.get(context,"dev");String key=phase;if(key.isEmpty())return "";return C5UpdateTexts.get(context,key)+(progress>=0?" "+progress+" %":"")+("failed".equals(key)?C5UpdateTexts.diagnostic(detail):"");}
    String settingsStatus(){
        if(C5FirmwareVersion.development(observedVersion)||!"failed".equals(phase))return status();
        if(bundle==null)return CanLinkTexts.get(context,"fw_unavailable");
        String message=C5UpdateTexts.get(context,"failed").trim();return message.endsWith(":")?message.substring(0,message.length()-1).trim():message;
    }
    private String selectedVersion()throws IOException{return C5FirmwareRepository.version(preferences.getString("version",""),C5FirmwareBundle.installedVersion(context));}
    private synchronized C5FirmwareBundle bundle(){
        if(closed)return null;
        final String version;try{version=selectedVersion();}catch(IOException e){phase="failed";detail=e.getMessage();return null;}
        if(bundle!=null&&version.equals(bundleVersion))return bundle;
        long now=System.currentTimeMillis();
        if(loader!=null||(lastLoad!=0&&now>=lastLoad&&now-lastLoad<60000))return null;
        lastLoad=now;phase="fetching";progress=-1;final long token=++generation;
        loader=new Thread(()->{
            boolean notify=false;
            try{
                C5FirmwareBundle loaded=C5FirmwareBundle.load(context,version);
                synchronized(this){
                    if(closed||token!=generation)return;
                    bundle=loaded;bundleVersion=version;phase="ready";detail="";
                    notify=!C5FirmwareVersion.development(observedVersion);
                }
            }catch(Exception e){synchronized(this){if(!closed&&token==generation){phase="failed";detail=e.getMessage();}}}
            finally{synchronized(this){if(token==generation)loader=null;}}
            if(notify){synchronized(this){if(closed||token!=generation)return;}prepared.run();}
        },"CANorama-firmware-source");loader.start();return null;
    }
    synchronized void close(){closed=true;generation++;if(loader!=null)loader.interrupt();loader=null;}
    private synchronized void resetSource(){generation++;if(loader!=null)loader.interrupt();loader=null;bundle=null;bundleVersion="";lastLoad=0;pending=null;pendingId="";attempts.clear();}
    private void observe(C5UpdatePolicy.Device device){observedVersion=device.version;observedId=device.id;observedRevision=Integer.toString(device.revision);}
    synchronized boolean shouldInspect(JSONObject hello,UsbDevice device){
        if(busy||closed)return false;
        JSONObject identity=hello.optJSONObject("firmware");C5UpdatePolicy.Device running=null;
        try{
            if(identity!=null){running=running(identity);observe(running);if(C5FirmwareVersion.development(running.version)){phase="development";detail="";progress=-1;pending=null;pendingId="";return false;}}
            else {observedVersion="";observedId="";observedRevision="";if("development".equals(phase))phase="identity";}
            if(bundle()==null)return false;
            if(running!=null){
                C5UpdatePolicy.Profile selected=C5UpdatePolicy.select(bundle.profiles,running);
                if(pending!=null){
                    boolean verified=pending.id.equals(selected.id)&&pendingId.equals(running.id)&&pending.elfSha256.equals(running.elfSha256)&&pending.version.equals(running.version);
                    phase=verified?"current":"failed";detail=verified?"":"Running firmware did not match the verified update";pending=null;pendingId="";progress=-1;return false;
                }
                if(!C5UpdatePolicy.needsUpdate(selected,running)){phase="current";progress=-1;return false;}
            }else if(pending!=null){phase="failed";detail="Updated firmware did not report its identity";pending=null;pendingId="";return false;}
        }catch(Exception e){phase="failed";detail=e.getMessage();return false;}
        String identityKey=identity==null?"":normalizeId(identity.optString("device_id"));String serial=C5RomUsb.serial(device);
        if(identityKey.isEmpty()&&serial.isEmpty()){phase="identity";return false;}
        String key=attemptKey(identityKey,serial);long last=preferences.getLong("failed."+key,0),now=System.currentTimeMillis();
        return !attempts.contains(key)&&(last==0||now<last||now-last>=6*60*60*1000L);
    }
    private String attemptKey(String id,String serial){return bundle.fingerprint+":"+(id.isEmpty()?serial:id);}
    void update(UsbDevice original,JSONObject hello,C5RomProtocol.Cancellation cancellation,ConnectionState connectionState)throws IOException{
        JSONObject identity=hello==null?null:hello.optJSONObject("firmware");
        if(identity!=null&&identity.optInt("recovery_loader")==1&&identity.optInt("app_offset")==C5UpdatePolicy.RECOVERY_APP_OFFSET){recovery(original,hello,true,cancellation,connectionState);return;}
        C5FirmwareBundle selectedBundle=bundle();if(selectedBundle==null)return;
        String serial=C5RomUsb.serial(original),expectedId="";JSONObject announced=hello==null?null:hello.optJSONObject("firmware");
        if(announced!=null)expectedId=normalizeId(announced.optString("device_id"));
        if(serial.isEmpty()&&expectedId.isEmpty())throw new IOException("Unidentified USB device cannot be updated automatically");
        if(serial.isEmpty()){int count=0;for(UsbDevice device:manager.getDeviceList().values())if(C5RomUsb.compatible(device))count++;if(count!=1)throw new IOException("Ambiguous USB identity before ROM entry");}
        final String key=selectedBundle.fingerprint+":"+(expectedId.isEmpty()?serial:expectedId);synchronized(this){if(busy||selectedBundle!=bundle())return;busy=true;attempts.add(key);}
        C5RomUsb transport=null;UsbDevice current=original;boolean entered=false,verifiedWrite=false;
        phase="checking";progress=-1;detail="";
        try{
            // The complete embedded/downloaded bundle was verified before closing CAN. Recheck before ROM entry.
            for(C5UpdatePolicy.Profile profile:selectedBundle.profiles){byte[] image=selectedBundle.image(context,profile);for(int revision:profile.revisions)C5RomFlasher.validateImage(image,profile.imageSha256,C5UpdatePolicy.PROJECT,revision);}
            check(cancellation);transport=new C5RomUsb(manager,current);entered=true;
            try{transport.enterDownload();}catch(IOException reenumerated){check(cancellation);/* A ROM entry reset can invalidate the USB handle. Sync below is the proof. */}
            transport.close();transport=null;current=awaitDevice(serial,cancellation);transport=new C5RomUsb(manager,current);
            C5RomFlasher flasher=new C5RomFlasher(transport,cancellation,(written,total)->{phase="writing";progress=total==0?0:(int)((long)written*100/total);});
            C5RomFlasher.Inspection inspected=flasher.inspect();
            if(!expectedId.isEmpty()&&!expectedId.equals(inspected.deviceId))throw new IOException("USB C5 identity changed");
            C5UpdatePolicy.Device actual=new C5UpdatePolicy.Device(inspected.device.revision,inspected.device.flashBytes,C5UpdatePolicy.APP_OFFSET,C5UpdatePolicy.APP_SIZE,inspected.partitionTableSha256,inspected.project,inspected.version,inspected.elfSha256,inspected.deviceId,false,false);
            C5UpdatePolicy.Profile profile=C5UpdatePolicy.select(selectedBundle.profiles,actual);
            observe(actual);
            if(C5FirmwareVersion.development(actual.version)){phase="development";progress=-1;return;}
            // Stable version alignment is automatic; development and unknown identities remain protected.
            if(!C5UpdatePolicy.needsUpdate(profile,actual)){phase="current";progress=-1;return;}
            byte[] image=selectedBundle.image(context,profile);
            C5RomFlasher.Expected expected=new C5RomFlasher.Expected(profile.imageSha256,C5UpdatePolicy.PROJECT,actual.revision,profile.partitionSha256,actual.id,actual.elfSha256,actual.version);
            preferences.edit().putString("last_device",actual.id).putString("last_bundle",selectedBundle.fingerprint).commit();
            flasher.flash(image,expected);verifiedWrite=true;pending=profile;pendingId=actual.id;phase="boot";progress=-1;
            preferences.edit().remove("failed."+key).apply();
        }catch(Exception e){phase="failed";progress=-1;detail=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();preferences.edit().putLong("failed."+key,System.currentTimeMillis()).apply();throw e instanceof IOException?(IOException)e:new IOException(detail,e);}
        finally{
          try{
            if(entered){
                try{if(transport==null&&manager.hasPermission(current))transport=new C5RomUsb(manager,current);if(transport!=null)transport.startApplication();}catch(Exception resetFailure){if(verifiedWrite){phase="failed";detail=resetFailure.getMessage();}}
            }
            if(transport!=null)transport.close();
            try{
                if(entered){UsbDevice restored=awaitDevice(serial,cancellation);SharedPreferences can=context.getSharedPreferences("can_bridge",0);if(!can.getString("usb","").isEmpty()&&!serial.isEmpty())can.edit().putString("usb",restored.getDeviceName()).commit();}
            }catch(Exception unavailable){if(verifiedWrite){phase="failed";detail=unavailable.getMessage();}}
          }finally{busy=false;}
        }
    }
    /** Same USB identity, but the permanent loader owns application writes (never ROM). */
    void recovery(UsbDevice original,JSONObject originalHello,boolean fromApplication,C5RomProtocol.Cancellation cancellation,ConnectionState connectionState)throws IOException{
        synchronized(this){if(busy||closed)throw new IOException("Firmware maintenance already active");busy=true;}
        phase="checking";progress=-1;detail="";String writeKey=null;
        try(C5RomUsb transport=new C5RomUsb(manager,original)){
            C5RecoveryClient client=new C5RecoveryClient(transport,cancellation);
            JSONObject announced=client.connect(fromApplication);connectionState.accept("Bootloader detected");
            C5UpdatePolicy.Device device=running(announced.getJSONObject("firmware"));observe(device);
            JSONObject expected=originalHello==null?null:originalHello.optJSONObject("firmware");
            if(expected==null||!device.id.equals(normalizeId(expected.optString("device_id")))||device.revision!=expected.getInt("revision")||!device.partitionSha256.equals(expected.getString("partition_table_sha256")))throw new IOException("Recovery device identity changed");
            boolean valid=announced.getBoolean("app_valid");
            C5FirmwareBundle selected=bundle();
            if(!valid){long deadline=SystemClock.elapsedRealtime()+60000;while(selected==null&&SystemClock.elapsedRealtime()<deadline){check(cancellation);Thread.sleep(150);selected=bundle();}}
            C5UpdatePolicy.Profile profile=null;
            if(selected!=null){try{profile=C5UpdatePolicy.select(selected.profiles,device);}catch(IllegalArgumentException incompatible){if(!valid)throw incompatible;detail=incompatible.getMessage();phase="failed";}}
            if(profile!=null&&C5UpdatePolicy.needsRecoveryUpdate(profile,device,valid)){
                String key=selected.fingerprint+":"+device.id;long failed=preferences.getLong("failed."+key,0),now=System.currentTimeMillis();
                synchronized(this){if(attempts.contains(key)||(failed!=0&&(now<failed||now-failed<6*60*60*1000L)))throw new IOException("Recovery update already attempted; use Retry explicitly");attempts.add(key);}writeKey=key;
                byte[] image=selected.image(context,profile);C5RomFlasher.validateImage(image,profile.imageSha256,C5UpdatePolicy.PROJECT,device.revision);
                // Read back the real table rather than trusting an announcement alone.
                java.io.ByteArrayOutputStream table=new java.io.ByteArrayOutputStream();for(int at=0;at<4096;at+=256)table.write(client.read(0x10000+at,256));
                if(!C5FirmwareBundle.digest(table.toByteArray()).equals(profile.partitionSha256))throw new IOException("Recovery partition table digest differs");
                phase="writing";connectionState.accept("Updating firmware…");
                client.flash(image,profile,(written,total)->progress=(int)((long)written*100/total));
                pending=profile;pendingId=device.id;
                preferences.edit().remove("failed."+key).apply();writeKey=null;
            }else if(!valid)throw new IOException("No compatible firmware available for recovery");
            client.boot(()->connectionState.accept("Booting…"));
        }catch(Exception e){phase="failed";detail=e.getMessage()==null?e.toString():e.getMessage();if(writeKey!=null)preferences.edit().putLong("failed."+writeKey,System.currentTimeMillis()).apply();throw e instanceof IOException?(IOException)e:new IOException(detail,e);}
        finally{busy=false;progress=-1;}
    }
    private UsbDevice awaitDevice(String serial,C5RomProtocol.Cancellation cancellation)throws IOException{
        long deadline=SystemClock.elapsedRealtime()+45000;String requested="";
        while(SystemClock.elapsedRealtime()<deadline){
            check(cancellation);List<UsbDevice> candidates=new ArrayList<>();UsbDevice selected=null;
            for(UsbDevice candidate:manager.getDeviceList().values())if(C5RomUsb.compatible(candidate)){candidates.add(candidate);if(!serial.isEmpty()&&manager.hasPermission(candidate)&&serial.equals(C5RomUsb.serial(candidate)))selected=candidate;}
            if(selected==null){if(candidates.size()>1)throw new IOException("Ambiguous USB devices after reset");if(candidates.size()==1)selected=candidates.get(0);}
            if(selected!=null){
                if(manager.hasPermission(selected)){if(!serial.isEmpty()&&!serial.equals(C5RomUsb.serial(selected)))throw new IOException("USB serial identity changed");return selected;}
                if(!requested.equals(selected.getDeviceName())){requested=selected.getDeviceName();int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?0x02000000:0);manager.requestPermission(selected,PendingIntent.getBroadcast(context,0,new Intent(permissionAction).setPackage(context.getPackageName()),flags));}
            }
            try{Thread.sleep(150);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("USB reconnect cancelled",e);}
        }
        throw new IOException("C5 USB reconnection or permission timed out");
    }
    private static void check(C5RomProtocol.Cancellation cancellation)throws IOException{if(cancellation.isCancelled()||Thread.currentThread().isInterrupted())throw new IOException("Firmware update cancelled");}
    private static String normalizeId(String value){String id=value==null?"":value.replace(":","").toLowerCase(Locale.ROOT);return id.matches("[0-9a-f]{12}")?id:"";}
    private static C5UpdatePolicy.Device running(JSONObject value)throws Exception{
        if(!"esp32c5".equals(value.getString("chip_family")))throw new IOException("Unknown firmware family");
        return new C5UpdatePolicy.Device(value.getInt("revision"),value.getInt("flash_bytes"),value.getInt("app_offset"),value.getInt("app_partition_size"),value.getString("partition_table_sha256"),C5UpdatePolicy.PROJECT,value.getString("version"),value.getString("app_elf_sha256"),normalizeId(value.getString("device_id")),value.getBoolean("secure_boot"),value.getBoolean("flash_encryption"));
    }
    String versionLabel(){try{return selectedVersion();}catch(IOException e){return "-";}}
    void prepare(){if(!C5FirmwareVersion.development(observedVersion))bundle();}
    String[][] information(){
        String unknown=CanLinkTexts.get(context,"unknown");C5FirmwareBundle current; synchronized(this){current=bundle;}
        return new String[][]{
            {C5UpdateTexts.get(context,"version"),versionLabel()},
            {CanLinkTexts.get(context,"running_version"),observedVersion.isEmpty()?unknown:observedVersion},
            {CanLinkTexts.get(context,"revision"),observedRevision.isEmpty()?unknown:observedRevision},
            {CanLinkTexts.get(context,"identity"),observedId.isEmpty()?unknown:observedId},
            {CanLinkTexts.get(context,"source"),current==null?unknown:current.source},
            {CanLinkTexts.get(context,"status"),status()},
            {CanLinkTexts.get(context,"error"),C5UpdateTexts.diagnostic(detail)}
        };
    }
    String reportedVersion(){return observedVersion;}
    int progressPercent(){return progress;}
    String selectionOverride(){return preferences.getString("version","");}
    String androidVersion(){try{return C5FirmwareBundle.installedVersion(context);}catch(IOException e){return "-";}}
    synchronized void selectVersion(String requested)throws IOException{
        if(busy||closed)return;C5FirmwareRepository.version(requested,C5FirmwareBundle.installedVersion(context));
        preferences.edit().putString("version",requested).commit();resetSource();prepare();
    }
    synchronized void operatorCacheChanged(){if(!busy&&!closed){resetSource();prepare();}}
    void retry(boolean usb,Runnable restart){
        boolean reconnect=false;
        synchronized(this){
            if(busy||closed)return;
            if(C5FirmwareVersion.development(observedVersion)){phase="development";return;}
            attempts.clear();SharedPreferences.Editor editor=preferences.edit();for(String key:preferences.getAll().keySet())if(key.startsWith("failed."))editor.remove(key);editor.apply();
            lastLoad=0;reconnect=usb&&bundle()!=null;
        }
        if(reconnect)restart.run();
    }
}
