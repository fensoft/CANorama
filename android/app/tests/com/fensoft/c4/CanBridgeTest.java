package com.fensoft.c4;
import java.io.*;
import java.util.*;
public class CanBridgeTest {
 public static void main(String[] args)throws Exception {
  usbPresence();
  List<String> lines=new ArrayList<>(); CanWire.Lines parser=new CanWire.Lines();
  parser.feed("{\"a\":".getBytes("UTF-8"),lines::add); parser.feed("1}\r\n{}\n".getBytes("UTF-8"),lines::add);
  check(lines.equals(Arrays.asList("{\"a\":1}","{}")),"fragmented/concatenated lines");
  check(!CanWire.protocolCandidate("ESP-ROM:esp32c5-eco1-20240726"),"ROM boot banner before hello");
  check(CanWire.protocolCandidate(" {\"type\":\"hello\"}"),"JSON hello after ROM banner");
  check(CanWire.serialConsoleLine("ESP-ROM:esp32c5-eco1-20240726"),"ROM banner is console noise even after handshake");
  check(CanWire.serialConsoleLine("rst:0x15 (USB_UART_CHIP_RESET)"),"Native reset log classified without JSON parsing");
  check(CanWire.serialConsoleLine("Core0 Saved PC:0x40800762"),"Native USB restart core log is not JSON");
  check(CanWire.serialConsoleLine(""),"Empty serial line after handshake is not JSON");
  check(CanWire.serialConsoleLine("\u001b[0;32mI (20) boot: app loaded\u001b[0m"),"Colored IDF boot log is console noise");
  check(!CanWire.serialConsoleLine("{\"type\":\"can\"}"),"Never discard protocol JSON");
  check(!CanWire.serialConsoleLine("unexpected garbage"),"Unknown post-handshake garbage remains an error");
  check(CanWire.failedHeartbeat("error","heartbeat"),"Re-handshake after microcontroller session reset");
  check(!CanWire.failedHeartbeat("error","a12"),"Do not disconnect for unrelated command failure");
  check(!CanWire.acceptProtocolLine("SPI mode:DIO, clock div:1",true,true),"USB console is separate from protocol after hello");
  check(!CanWire.acceptProtocolLine("Core0 Saved PC:0x40800762",true,true),"USB restart console does not force a JSON parse");
  check(!CanWire.acceptProtocolLine("arbitrary serial log",true,true),"Mixed USB console is not a malformed JSON frame");
  check(CanWire.acceptProtocolLine("unexpected garbage",false,true),"TCP protocol still rejects post-handshake garbage");
  check(CanWire.acceptProtocolLine("{broken JSON",true,true),"Malformed JSON-shaped USB data must still reach strict parser");
  check(CanWire.serialPreHelloNoise(true,false,"ready"),"Stale USB ready cannot establish a new session or force reopen");
  check(CanWire.serialPreHelloNoise(true,false,"pong"),"Old USB heartbeat is ignored before new hello");
  check(!CanWire.serialPreHelloNoise(false,false,"ready"),"TCP pre-hello protocol stays strict");
  check(!CanWire.serialPreHelloNoise(true,true,"ready"),"Real ready reaches the handshaken session");
  for(String type:new String[]{"hello","error","bootloader","usb_beacon"})check(!CanWire.serialPreHelloNoise(true,false,type),"Never suppress discovery/control: "+type);
  boolean rejected=false;try{parser.feed(new byte[2049],lines::add);}catch(IOException e){rejected=true;}check(rejected,"bounded lines");
  CanWire.Cursor c=new CanWire.Cursor("boot",5); c.hello("boot",3,10000000,20000);
  check(!c.accept(5),"dedup");check(c.accept(6),"contiguous");check(c.wall(8000000)==18000,"age uses clock snapshot");
  check(!c.accept(8),"gap not acknowledged");c.gap(8);check(c.accept(8),"announced gap");
  c.hello("new",12,30000000,70000);check(c.accept(12),"new boot starts oldest");
  final int[] logged={0},actions={0};
  c.consume(12,28000000,true,(date,historical)->{check(date==68000,"historical date");logged[0]++;if(!historical)actions[0]++;});
  c.consume(12,28000000,true,(date,historical)->{throw new AssertionError("duplicate dispatched");});
  check(logged[0]==1&&actions[0]==0&&c.seq==12,"history consumed once, no live actions");
  boolean failed=false;try{c.consume(13,30000000,false,(date,historical)->{throw new IOException("logger failed");});}catch(IOException e){failed=true;}
  check(failed&&c.seq==12,"failed consumer never acknowledged");
  c.consume(13,30000000,false,(date,historical)->{logged[0]++;if(!historical)actions[0]++;});
  check(logged[0]==2&&actions[0]==1&&c.seq==13,"live actions and consumption");
  byte[] raw="VERSION \"test\"\nBO_ 123 Test: 1 ECU\n SG_ Value : 0|8@1+ (1,0) [0|255] \"\" ECU\n".getBytes("UTF-8");
  String local=CanWire.sha(raw);
  check(!CanWire.dbcUploadRequired(local,local),"Identical DBC never republished");
  check(CanWire.dbcUploadRequired(local,""),"Empty ESP receives selected Android DBC");
  check(CanWire.dbcUploadRequired(local,CanWire.sha(new byte[]{1})),"Different ESP hash receives selected Android DBC");
  rejected=false;try{CanWire.dbcUploadRequired(local,"not-a-sha");}catch(IOException e){rejected=true;}check(rejected,"Malformed metadata does not authorize an overwrite");
  CanWire.Archive a=CanWire.archive(raw);check(Arrays.equals(raw,CanWire.unpack(a.gzip,a.hash,raw.length)),"gzip verified");
  byte[] altered=a.gzip.clone();altered[4]=42;check(Arrays.equals(raw,CanWire.unpack(altered,a.hash,raw.length)),"hash independent gzip header");
  rejected=false;try{CanWire.unpack(a.gzip,"00",raw.length);}catch(IOException e){rejected=true;}check(rejected,"hash validation");
  rejected=false;try{CanWire.unpack(a.gzip,a.hash,raw.length-1);}catch(IOException e){rejected=true;}check(rejected,"expansion/size validation");
  for(int n=0;n<16;n++)CanWire.keys(n);
  for(int n:new int[]{-1,16}){rejected=false;try{CanWire.keys(n);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"keys range");}
  DbcCatalogue types=new DbcCatalogue("BO_ 291 Standard: 1 ECU\n SG_ S : 0|4@1+ (1,0) [0|15] \"\" ECU\nBO_ 2147483939 Extended: 1 ECU\n SG_ E : 0|4@1+ (1,0) [0|15] \"\" ECU\n");
  check(types.decode("Confort","0x123 · 1 · 12").get(0).info.name.equals("S"),"standard frame type");
  check(types.decode("Confort","0x00000123 · 1 · 12").get(0).info.name.equals("E"),"extended frame same numeric id");
  check(types.encodeSignal("2147483939:E",3,"0x123 · 1 · F0").equals("0x00000123 · 1 · 03"),"encoder preserves type, avoids other type payload");
  check(!CanFivePressLearner.normalize("Confort","0x123 · 1 · 12").equals(CanFivePressLearner.normalize("Confort","0x00000123 · 1 · 12")),"raw association distinguishes frame type");
  CanWire.Frame empty=CanWire.frame("Confort","0x123 · 0 ·");check(empty.dlc==0&&empty.data.isEmpty()&&!empty.extended,"empty DLC relay");
  check(CanWire.frame("Chargeur CD","0x00000123 · 1 · AB").extended,"relay extended low identifier");
  sessionIsolationAndCancellation();
  keyTestCountdown();
  System.out.println("CanBridgeTest passed");
 }
 static void sessionIsolationAndCancellation()throws Exception {
  CanWire.Sessions sessions=new CanWire.Sessions();
  java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1),closed=new java.util.concurrent.CountDownLatch(1);
  CanWire.Output blocked=new CanWire.Output(){public void write(byte[] b)throws IOException {entered.countDown();try{if(!closed.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new IOException("writer not cancelled");}catch(InterruptedException e){throw new IOException(e);}}public void close(){closed.countDown();}};
  CanWire.Session first=sessions.attach(blocked);sessions.ready(first);
  CanWire.Session accepted=sessions.capture(true);
  Thread writer=new Thread(()->{try{sessions.write(first,new byte[]{1});}catch(IOException expected){}});writer.start();
  check(entered.await(1,java.util.concurrent.TimeUnit.SECONDS),"fake write entered");
  Thread cancel=new Thread(()->sessions.close(first));cancel.start();cancel.join(500);
  check(!cancel.isAlive()&&closed.getCount()==0,"disconnect closes blocked writer without waiting for write lock");
  final int[] writes={0};CanWire.Session second=sessions.attach(new CanWire.Output(){public void write(byte[] b){writes[0]++;}public void close(){}});sessions.ready(second);
  boolean rejected=false;try{sessions.write(accepted,new byte[]{2});}catch(IOException e){rejected=true;}
  check(rejected&&writes[0]==0,"accepted or queued command never moves to new session");
  rejected=false;try{sessions.require(accepted);}catch(IOException e){rejected=true;}
  check(rejected,"whole transaction rejects retired token");
  sessions.close(first);sessions.write(second,new byte[]{3});check(writes[0]==1,"stale close cannot close current session");
  writer.join(1000);check(!writer.isAlive(),"blocked writer released");sessions.close(second);
  CanWire.Sessions deadlineSessions=new CanWire.Sessions(60);
  java.util.concurrent.CountDownLatch deadlineClosed=new java.util.concurrent.CountDownLatch(1);
  CanWire.Session deadlineToken=deadlineSessions.attach(new CanWire.Output(){public void write(byte[] b)throws IOException {try{if(!deadlineClosed.await(2,java.util.concurrent.TimeUnit.SECONDS))throw new IOException("deadline did not close");}catch(InterruptedException e){throw new IOException(e);}}public void close(){deadlineClosed.countDown();}});
  final boolean[] timedOut={false};Thread deadlineWriter=new Thread(()->{try{deadlineSessions.write(deadlineToken,new byte[]{1});}catch(IOException e){timedOut[0]=true;}});deadlineWriter.start();deadlineWriter.join(500);
  check(!deadlineWriter.isAlive()&&timedOut[0]&&deadlineClosed.getCount()==0,"bounded write deadline closes transport independently");
  final java.util.List<Integer> sent=java.util.Collections.synchronizedList(new java.util.ArrayList<>());
  CanWire.Sessions transaction=new CanWire.Sessions();CanWire.Output original=new CanWire.Output(){public void write(byte[] b){sent.add((int)b[0]);}public void close(){}};
  CanWire.Session transfer=transaction.attach(original);transaction.ready(transfer);transaction.write(transfer,new byte[]{1});
  CanWire.Session retired=transaction.detach();transaction.close(retired);
  CanWire.Session replacement=transaction.attach(new CanWire.Output(){public void write(byte[] b){throw new AssertionError("old transfer reached replacement");}public void close(){}});transaction.ready(replacement);
  rejected=false;try{transaction.write(transfer,new byte[]{2});}catch(IOException e){rejected=true;}
  check(rejected&&sent.equals(java.util.Arrays.asList(1)),"DBC transaction cannot continue after reconnect");transaction.close(replacement);
 }
 static void usbPresence()throws Exception {
  CanWire.UsbPresence presence=new CanWire.UsbPresence();
  check(!presence.seen,"No presence before a beacon");
  check(!presence.accept(true,"pong",1,"0","ready"),"Non-beacons follow normal protocol routing");
  check(presence.accept(true,"usb_beacon",1,"18446744073709551615","starting")&&presence.seen,"USB beacon accepted before hello with unsigned uptime");
  check(presence.accept(true,"usb_beacon",1,"2000","ready"),"Late USB beacon is harmless after hello");
  Object[][] invalid={{false,1,"0","ready"},{true,2,"0","ready"},{true,1.0,"0","ready"},{true,"1","0","ready"},{true,1,0,"ready"},{true,1,"-1","ready"},{true,1,"18446744073709551616","ready"},{true,1,"1","other"}};
  for(Object[] fields:invalid){boolean rejected=false;CanWire.UsbPresence fresh=new CanWire.UsbPresence();try{fresh.accept((Boolean)fields[0],"usb_beacon",fields[1],fields[2],fields[3]);}catch(IOException e){rejected=true;}check(rejected&&!fresh.seen,"Invalid/TCP beacon cannot report presence");}
  CanWire.Sessions sessions=new CanWire.Sessions();CanWire.Session token=sessions.attach(new CanWire.Output(){public void write(byte[] b){}public void close(){}});
  presence.accept(true,"usb_beacon",1,"2001","ready");boolean rejected=false;try{sessions.capture(true);}catch(IOException e){rejected=true;}
  check(rejected&&!token.ready,"Presence never makes a CAN session ready");sessions.close(token);
 }
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static void keyTestCountdown()throws Exception{
  final boolean[] connected={true};KeyTestSequence run=new KeyTestSequence(1000,5,()->connected[0]);
  check(run.secondsRemaining(1000)==3&&run.secondsRemaining(2000)==2&&run.secondsRemaining(3000)==1,"Three-second countdown uses monotonic elapsed time");
  check(!run.claim(3999)&&run.claim(4000)&&!run.claim(4001),"Pulse is claimed once, never before three seconds");
  check(run.maySend(4000),"Claimed pulse can be sent");run.cancel();check(!run.maySend(4000),"Cancel prevents queued pulse");
  run=new KeyTestSequence(0,1,()->connected[0]);connected[0]=false;check(!run.claim(3000),"Disconnect cancels countdown");connected[0]=true;check(!run.claim(3001),"Reconnection cannot resurrect a cancelled press");
  run=new KeyTestSequence(0,1,()->true);check(!run.claim(4001),"A stalled countdown does not fire late");
  boolean rejected=false;try{new KeyTestSequence(0,0,()->true);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"Test requires at least one selected output");
  CanWire.Sessions sessions=new CanWire.Sessions();final int[] writes={0};CanWire.Session token=sessions.attach(new CanWire.Output(){public void write(byte[] b){writes[0]++;}public void close(){}});rejected=false;
  try{sessions.write(token,new byte[]{1},()->{throw new IOException("cancelled");});}catch(IOException e){rejected=true;}check(rejected&&writes[0]==0,"Cancellation is checked inside the actual writer boundary");sessions.close(token);
 }
}
