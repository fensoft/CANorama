package com.fensoft.c4;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class C5UsbReadPumpTest {
 static void check(boolean value,String what){if(!value)throw new AssertionError(what);}
 static final class Source implements C5UsbReadPump.Source {
  final BlockingQueue<byte[]> packets=new LinkedBlockingQueue<>();final AtomicInteger reads=new AtomicInteger(),cancels=new AtomicInteger();final CountDownLatch entered=new CountDownLatch(1),closed=new CountDownLatch(1);
  public int read(byte[] out)throws java.io.IOException{reads.incrementAndGet();entered.countDown();try{byte[] packet=packets.take();if(packet.length==0)return-1;System.arraycopy(packet,0,out,0,packet.length);return packet.length;}catch(InterruptedException e){Thread.currentThread().interrupt();throw new java.io.IOException(e);}}
  public void cancel(){cancels.incrementAndGet();packets.offer(new byte[0]);}
  public void close(){closed.countDown();}
 }
 public static void main(String[] args)throws Exception{
  Source s=new Source();C5UsbReadPump pump=new C5UsbReadPump(s,64,4);check(s.entered.await(1,TimeUnit.SECONDS),"Initial IN request is active");byte[] out=new byte[64];
  check(pump.read(out,100)==0&&pump.read(out,100)==0,"Caller timeout does not end USB read");check(s.reads.get()==1&&s.cancels.get()==0,"No request cancellation/requeue on timeouts");
  byte[] packet=new byte[64];for(int i=0;i<64;i++)packet[i]=(byte)i;s.packets.put(packet);byte[] small=new byte[17];check(pump.read(small,1000)==17,"Partial consumer read");for(int i=0;i<17;i++)check(small[i]==i,"Partial data intact");check(pump.read(out,1000)==47,"Remainder preserved");for(int i=0;i<47;i++)check(out[i]==i+17,"Remainder intact");
  for(int i=0;i<20;i++)s.packets.put(new byte[]{(byte)i});Thread.sleep(100);check(s.reads.get()<=7,"Bounded queue backpressures source without drops");for(int i=0;i<20;i++){check(pump.read(out,1000)==1&&out[0]==i,"Ordered lossless queued packet");}
  AtomicInteger result=new AtomicInteger(99);Thread consumer=new Thread(()->{try{result.set(pump.read(new byte[64],5000));}catch(Exception e){throw new RuntimeException(e);}});consumer.start();Thread.sleep(50);pump.close();consumer.join(1000);check(!consumer.isAlive()&&result.get()==-1,"Close wakes blocked consumer");check(s.closed.await(1,TimeUnit.SECONDS)&&s.cancels.get()==1,"Native request cancelled and closed once");pump.close();check(s.cancels.get()==1,"Idempotent close");
  System.out.println("PASS persistent USB read: >200 ms silence without cancellation, lossless chunks/backpressure, bounded shutdown");
 }
}
