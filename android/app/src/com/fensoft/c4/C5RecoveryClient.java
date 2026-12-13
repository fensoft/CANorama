package com.fensoft.c4;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
/** Exclusive synchronous recovery client, never toggles DTR/RTS or runs a ROM stub. */
final class C5RecoveryClient {
 private final C5RomProtocol.Transport port;private final C5RomProtocol.Cancellation cancel;
 private final CanWire.Lines lines=new CanWire.Lines();private final ArrayDeque<JSONObject> inbox=new ArrayDeque<>();private int rid=10;private boolean synchronizing;private int startupDiscarded;
 C5RecoveryClient(C5RomProtocol.Transport port,C5RomProtocol.Cancellation cancel){this.port=port;this.cancel=cancel;}
 private void check()throws IOException{if(cancel.isCancelled()||Thread.currentThread().isInterrupted())throw new IOException("Recovery cancelled");}
 private void write(String command)throws IOException{check();port.write(command.getBytes(StandardCharsets.US_ASCII));}
 private JSONObject next(long deadline)throws IOException{
  byte[] bytes=new byte[64];while(System.nanoTime()<deadline){check();if(!inbox.isEmpty())return inbox.remove();int n=port.read(bytes,100);if(n<0)throw new EOFException("Recovery USB disconnected");if(n>0)lines.feed(Arrays.copyOf(bytes,n),line->{if(!line.startsWith("{"))return;try{JSONObject m=new JSONObject(line);String type=m.optString("type");if("bootloader".equals(type)||"bl_reply".equals(type)){if(inbox.size()>=32)throw new IOException("Excessive recovery messages");inbox.add(m);}}catch(JSONException bad){if(!C5RecoveryWire.startupNoiseAllowed(synchronizing,startupDiscarded,line.length()))throw new IOException("Malformed recovery JSON",bad);startupDiscarded+=line.length();}});}throw new IOException("Recovery response timed out");
 }
 JSONObject connect(boolean enterApplication)throws IOException{
  synchronizing=true;startupDiscarded=0;
  if(enterApplication){write("{\"type\":\"hello\",\"version\":1,\"boot\":\"\",\"after\":\"0\"}\n");write("{\"type\":\"recovery_enter\",\"version\":1,\"rid\":\"recovery\"}\n");}
  write(C5RecoveryWire.command(1,"HOLD"));write(C5RecoveryWire.command(2,"HELLO"));long end=System.nanoTime()+15000000000L;
  while(true){JSONObject m=next(end);if("bootloader".equals(m.optString("type"))){if(m.optInt("protocol")!=1||!"C5BL1".equals(m.optString("loader")))throw new IOException("Unsupported recovery loader");request("HOLD");synchronizing=false;return m;}}
 }
 JSONObject request(String operation)throws IOException{return exchange(C5RecoveryWire.command(++rid,operation),rid,10000);}
 private JSONObject exchange(String command,int id,int timeout)throws IOException{
  write(command);long deadline=System.nanoTime()+timeout*1000000L;while(true){JSONObject m=next(deadline);if(!"bl_reply".equals(m.optString("type"))||m.optInt("rid",-1)!=id)continue;if(!m.optBoolean("ok"))throw new IOException("Recovery: "+m.optString("error","command failed"));return m;}
 }
 byte[] read(int offset,int size)throws IOException{
  JSONObject m=exchange(C5RecoveryWire.read(++rid,offset,size),rid,10000);String raw=m.optString("data");if(m.optInt("offset",-1)!=offset||!raw.matches("[0-9a-f]{"+(size*2)+"}"))throw new IOException("Invalid recovery read reply");byte[] out=new byte[size];for(int i=0;i<size;i++)out[i]=(byte)Integer.parseInt(raw.substring(i*2,i*2+2),16);return out;
 }
 void flash(byte[] image,C5UpdatePolicy.Profile profile,C5RomFlasher.Progress progress)throws IOException{
  if(profile.appOffset!=C5UpdatePolicy.RECOVERY_APP_OFFSET||profile.appSize!=C5UpdatePolicy.RECOVERY_APP_SIZE||image.length!=profile.imageSize||(image.length&3)!=0||!C5FirmwareBundle.digest(image).equals(profile.imageSha256))throw new IOException("Recovery firmware layout/digest mismatch");
  request("BEGIN "+image.length+" "+profile.imageSha256);
  for(int at=0;at<image.length;at+=256){byte[] part=Arrays.copyOfRange(image,at,Math.min(image.length,at+256));exchange(C5RecoveryWire.data(++rid,at,part),rid,10000);progress.onProgress(at+part.length,image.length);}
  request("END");
 }
 void boot(Runnable sending)throws IOException{sending.run();request("BOOT");}
}
