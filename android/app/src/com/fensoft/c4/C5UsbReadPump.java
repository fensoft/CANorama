package com.fensoft.c4;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
/** Caller deadlines never cancel an in-flight USB IN. Bounded, lossless backpressure. */
final class C5UsbReadPump implements Closeable {
 interface Source extends Closeable {int read(byte[] packet)throws IOException;void cancel();}
 private static final byte[] END=new byte[0];
 private final Source source;private final ArrayBlockingQueue<byte[]> packets;private final Thread worker;
 private final AtomicBoolean closed=new AtomicBoolean();private volatile boolean done;private volatile IOException failure;
 private byte[] current;private int offset;
 C5UsbReadPump(Source source,int packetSize,int capacity){
  if(source==null||packetSize<=0||packetSize>16384||capacity<=0)throw new IllegalArgumentException();
  this.source=source;packets=new ArrayBlockingQueue<>(capacity);
  worker=new Thread(()->{
   try{while(!closed.get()){byte[] bytes=new byte[packetSize];int n=source.read(bytes);if(n<0)break;if(n>packetSize)throw new IOException("Invalid USB packet size");if(n>0)packets.put(n==bytes.length?bytes:Arrays.copyOf(bytes,n));}}
   catch(InterruptedException stopped){Thread.currentThread().interrupt();}
   catch(IOException error){if(!closed.get())failure=error;}
   finally{try{source.close();}catch(IOException ignored){}done=true;packets.offer(END);}
  },"c5-usb-in");worker.setDaemon(true);worker.start();
 }
 int read(byte[] out,int timeoutMs)throws IOException{
  if(out==null||out.length==0||timeoutMs<=0)throw new IllegalArgumentException();if(closed.get())return-1;
  if(current==null){
   if(done&&packets.isEmpty())return ended();
   try{current=packets.poll(timeoutMs,TimeUnit.MILLISECONDS);}catch(InterruptedException stopped){Thread.currentThread().interrupt();throw new IOException("USB read cancelled",stopped);}
   if(closed.get())return-1;if(current==null)return done?ended():0;if(current==END){current=null;return ended();}offset=0;
  }
  int n=Math.min(out.length,current.length-offset);System.arraycopy(current,offset,out,0,n);offset+=n;if(offset==current.length){current=null;offset=0;}return n;
 }
 private int ended()throws IOException{if(failure!=null)throw failure;return-1;}
 public void close(){
  if(!closed.compareAndSet(false,true))return;
  source.cancel();worker.interrupt();packets.offer(END);
  if(Thread.currentThread()!=worker)try{worker.join(2000);}catch(InterruptedException stopped){Thread.currentThread().interrupt();}
 }
}
