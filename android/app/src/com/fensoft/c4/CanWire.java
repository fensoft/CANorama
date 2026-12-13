package com.fensoft.c4;
import java.io.*;
import java.security.*;
import java.util.zip.*;
/** Transport-independent, bounded protocol primitives. */
final class CanWire {
 static boolean serialPreHelloNoise(boolean serial,boolean handshaken,String type){return serial&&!handshaken&&!"hello".equals(type)&&!"error".equals(type)&&!"bootloader".equals(type)&&!"usb_beacon".equals(type);}
 static final int RAW_LIMIT=2*1024*1024, ZIP_LIMIT=1024*1024;
 // ROM banners can precede application startup when opening the native USB port.
 static boolean serialConsoleLine(String line){String value=line.replaceAll("\\x1B\\[[0-9;]*m","").trim();return value.isEmpty()||value.startsWith("ESP-ROM:")||value.startsWith("Build:")||value.startsWith("rst:")||value.startsWith("Saved PC:")||value.matches("Core[0-9]+ Saved PC:.*")||value.startsWith("SPIWP:")||value.startsWith("mode:")||value.startsWith("load:")||value.startsWith("entry ")||value.matches("[EWI] \\([0-9]+\\).*");}
 static boolean failedHeartbeat(String type,String rid){return "error".equals(type)&&"heartbeat".equals(rid);}
 // Native USB Serial/JTAG multiplexes firmware console text and JSON objects.
 static boolean acceptProtocolLine(String line,boolean serial,boolean handshaken){return protocolCandidate(line)||(!serial&&handshaken);}
 static boolean protocolCandidate(String line){return line.trim().startsWith("{");}
 // Presence is not a hello, heartbeat, identity or session-ready transition.
 static final class UsbPresence {
  boolean seen;
  boolean accept(boolean serial,String type,Object version,Object uptime,Object phase)throws IOException {
   if(!"usb_beacon".equals(type))return false;
   if(!serial||!(version instanceof Integer||version instanceof Long)||((Number)version).longValue()!=1||!(uptime instanceof String)||!(phase instanceof String))throw new IOException("Invalid USB presence beacon");
   String counter=(String)uptime;
   if(!counter.matches("[0-9]{1,20}")||counter.length()==20&&counter.compareTo("18446744073709551615")>0||!("starting".equals(phase)||"ready".equals(phase)))throw new IOException("Invalid USB presence beacon");
   seen=true;return true;
  }
 }
 static boolean dbcUploadRequired(String local,String remote)throws IOException {if(local==null||!local.matches("[0-9a-f]{64}")||remote==null||!remote.isEmpty()&&!remote.matches("[0-9a-f]{64}"))throw new IOException("Empreinte DBC invalide");return !local.equals(remote);}
 interface Output extends Closeable {void write(byte[] bytes)throws IOException;}
 interface Guard {void check()throws IOException;}
 /** A token always denotes one physical connection, including its own writer lock. */
 static final class Session {
  final long generation;final Output output;final Object writer=new Object();
  volatile boolean active=true;boolean ready;final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();
  Session(long generation,Output output){this.generation=generation;this.output=output;}
 }
 static final class Sessions {
  private static final java.util.concurrent.ScheduledExecutorService WATCHDOG=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"can-write-deadline");t.setDaemon(true);return t;});
  private Session current;private long generation;private final long timeout;
  Sessions(){this(5000);}
  Sessions(long timeout){this.timeout=timeout;}
  synchronized Session attach(Output output)throws IOException {if(current!=null)throw new IOException("Session précédente encore active");current=new Session(++generation,output);return current;}
  synchronized Session capture(boolean ready)throws IOException {if(current==null||!current.active||(ready&&!current.ready))throw new IOException("Liaison CAN indisponible");return current;}
  synchronized void require(Session token)throws IOException {if(token==null||token!=current||!token.active)throw new IOException("Session CAN remplacée ; commande non rejouée");}
  synchronized void ready(Session token)throws IOException {require(token);token.ready=true;}
  synchronized boolean isCurrent(Session token){return token!=null&&token==current&&token.active;}
  /** Invalidation never waits for a writer. Physical close is deliberately separate. */
  synchronized Session detach(){Session old=current;current=null;if(old!=null)old.active=false;return old;}
  void close(Session token){if(token==null)return;synchronized(this){if(current==token)current=null;token.active=false;}if(token.closed.compareAndSet(false,true))try{token.output.close();}catch(IOException ignored){}}
  void write(Session token,byte[] bytes)throws IOException {
   write(token,bytes,()->{});
  }
  void write(Session token,byte[] bytes,Guard guard)throws IOException {
   if(token==null)throw new IOException("Aucune session CAN");
   synchronized(token.writer){
    require(token);guard.check();
    java.util.concurrent.ScheduledFuture<?> deadline=WATCHDOG.schedule(()->close(token),timeout,java.util.concurrent.TimeUnit.MILLISECONDS);
    try{token.output.write(bytes);require(token);}finally{deadline.cancel(false);}
   }
  }
 }
 interface Line {void line(String line)throws IOException;}
 static final class Lines {
  private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  void feed(byte[] data,Line consumer)throws IOException {for(byte b:data){if(b==10){byte[] line=bytes.toByteArray();bytes.reset();int n=line.length;if(n>0&&line[n-1]==13)n--;consumer.line(new String(line,0,n,"UTF-8"));}else{if(bytes.size()>=2048)throw new IOException("Ligne protocole > 2048 octets");bytes.write(b);}}}
 }
 static final class Cursor {
  interface Consumer {void frame(long date,boolean historical)throws IOException;}
  String boot;long seq,source,wall;
  Cursor(String boot,long seq){this.boot=boot;this.seq=seq;}
  void hello(String boot,long oldest,long clock,long date){if(!this.boot.equals(boot)){this.boot=boot;seq=Math.max(0,oldest-1);}else if(seq<oldest-1)seq=oldest-1;source=clock;wall=date;}
  boolean accept(long next){return next==seq+1;}
  void consumed(long next){seq=next;}
  void consume(long next,long timestamp,boolean historical,Consumer consumer)throws IOException {if(next<=seq)return;if(!accept(next))throw new IOException("Séquence CAN non contiguë");consumer.frame(wall(timestamp),historical);consumed(next);}
  void gap(long oldest){if(oldest>seq+1)seq=oldest-1;}
  long wall(long timestamp){return wall+(timestamp-source)/1000;}
 }
 static void keys(int value){if(value<0||value>15)throw new IllegalArgumentException("KEY : entier de 0 à 15 requis");}
 static final class Frame {int id,dlc;boolean extended;String data;}
 static Frame frame(String bus,String text)throws IOException {
  if(!"Confort".equals(bus)&&!"Chargeur CD".equals(bus))throw new IOException("Bus invalide");
  String[] fields=text.trim().split("·",-1);if(fields.length!=3||!fields[0].trim().matches("(?i)0x[0-9a-f]{1,8}")||!fields[1].trim().matches("[0-8]"))throw new IOException("Trame invalide");
  Frame f=new Frame();f.id=Integer.parseInt(fields[0].trim().substring(2),16);f.extended=fields[0].trim().length()==10||f.id>2047;f.dlc=Integer.parseInt(fields[1].trim());f.data=fields[2].trim().replaceAll("\\s+","").toUpperCase(java.util.Locale.ROOT);
  if(f.id<0||f.id>0x1fffffff||!f.data.matches("[0-9A-F]{"+(f.dlc*2)+"}"))throw new IOException("Trame invalide");return f;
 }
 static final class Archive {final byte[] gzip;final String hash;final int size;Archive(byte[] zip,String sha,int size){gzip=zip;hash=sha;this.size=size;}}
 static Archive archive(byte[] raw)throws IOException {if(raw.length>RAW_LIMIT)throw new IOException("DBC > 2 Mio");ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPOutputStream zip=new GZIPOutputStream(out)){zip.write(raw);}if(out.size()>ZIP_LIMIT)throw new IOException("Archive DBC > 1 Mio");return new Archive(out.toByteArray(),sha(raw),raw.length);}
 static byte[] unpack(byte[] gzip,String hash,int size)throws IOException {if(gzip.length>ZIP_LIMIT||size<0||size>RAW_LIMIT)throw new IOException("Taille DBC invalide");ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPInputStream zip=new GZIPInputStream(new ByteArrayInputStream(gzip))){byte[] b=new byte[4096];int n;while((n=zip.read(b))!=-1){if(out.size()+n>size)throw new IOException("Expansion DBC invalide");out.write(b,0,n);}}byte[] raw=out.toByteArray();if(raw.length!=size||!sha(raw).equals(hash))throw new IOException("SHA-256/taille DBC invalide");try{java.nio.charset.StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(raw));}catch(java.nio.charset.CharacterCodingException e){throw new IOException("DBC UTF-8 invalide",e);}return raw;}
 static String sha(byte[] bytes)throws IOException {try{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}catch(NoSuchAlgorithmException e){throw new IOException(e);}}
}
