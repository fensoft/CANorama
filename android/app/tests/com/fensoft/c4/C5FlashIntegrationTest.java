package com.fensoft.c4;
import java.io.*;
import java.util.*;
public final class C5FlashIntegrationTest {
 static final class Fake implements C5RomProtocol.Transport {
  byte[] flash=new byte[0x1000000],reply;int pos;Map<Integer,Integer> regs=new HashMap<>();Set<Integer> readAddresses=new HashSet<>();int erases,written,end;boolean badDigest,broken,cancelAfterErase,paramsConfigured,calculatedDigest;int flags,chip=23,revision=1;boolean cancel;String device="";
  Fake()throws Exception{
   Arrays.fill(flash,(byte)255);byte[] old=app(1,"1.0.0",7);System.arraycopy(old,0,flash,65536,old.length);
   String[] names={"nvs","phy_init","factory","storage"};int[] types={1,1,0,1},sub={2,1,0,0x83},offset={0x9000,0xf000,0x10000,0x200000},size={0x6000,0x1000,0x1f0000,0xe00000};
   for(int i=0;i<4;i++){int a=0x8000+i*32;Arrays.fill(flash,a,a+32,(byte)0);flash[a]=(byte)0xaa;flash[a+1]=0x50;flash[a+2]=(byte)types[i];flash[a+3]=(byte)sub[i];C5RomProtocol.put32(flash,a+4,offset[i]);C5RomProtocol.put32(flash,a+8,size[i]);byte[] n=names[i].getBytes("US-ASCII");System.arraycopy(n,0,flash,a+12,n.length);}
   regs.put(0x4085f51c,3);regs.put(0x4085f514,3);regs.put(0x600b4844,0x12345678);regs.put(0x600b4848,0x9abc);
  }
  public void write(byte[] packet)throws IOException{
   if(broken)throw new IOException("disconnected");byte[] p=decode(packet);int op=p[1]&255,value=0;byte[] data=new byte[0];
   if(op==0x14){data=new byte[20];C5RomProtocol.put32(data,0,flags);C5RomProtocol.put32(data,12,chip);}
   if(op==10){int address=C5RomProtocol.u32(p,8);value=address==0x600b484c?(revision/100)<<4|revision%100:regs.getOrDefault(address,0);}
   if(op==9){int a=C5RomProtocol.u32(p,8),v=C5RomProtocol.u32(p,12);regs.put(a,v);if(a==0x60003000){int cmd=regs.getOrDefault(a+0x20,0)&255;int address=regs.getOrDefault(a+4,0);if(cmd==3)readAddresses.add(address);int out=cmd==0x9f?0x1840ef:C5RomProtocol.u32(flash,address);regs.put(a+0x58,out);regs.put(a,0);}}
   if(op==2){erases++;if(cancelAfterErase)cancel=true;C5RomProtocolTest.check(C5RomProtocol.u32(p,20)==65536);int n=C5RomProtocol.u32(p,8);C5RomProtocolTest.check(n>0&&n<=0x1f0000);Arrays.fill(flash,65536,65536+n,(byte)255);}
   if(op==3){int seq=C5RomProtocol.u32(p,12);byte[] block=Arrays.copyOfRange(p,24,p.length);C5RomProtocolTest.check(C5RomProtocol.u32(p,4)==C5RomProtocol.checksum(block));C5RomProtocolTest.check(block.length==1024);System.arraycopy(block,0,flash,65536+seq*1024,block.length);written+=block.length;}
   if(op==0x0b){paramsConfigured=true;C5RomProtocolTest.check(C5RomProtocol.u32(p,12)==0x1000000);}
   if(op==0x13){calculatedDigest=true;if(C5RomProtocol.u32(p,12)>0x100000&&(regs.getOrDefault(0x600b1c1c,0)&(1<<18))==0)broken=true;if(!paramsConfigured)throw new IOException("Flash geometry must be configured before ROM MD5");int start=C5RomProtocol.u32(p,8),length=C5RomProtocol.u32(p,12);data=C5RomFlasher.digest("MD5",Arrays.copyOfRange(flash,start,start+length)).getBytes("US-ASCII");if(badDigest)data[0]='x';}
   if(op==4)end++;
   byte[] response=new byte[12+data.length];response[0]=1;response[1]=(byte)op;response[2]=(byte)(4+data.length);C5RomProtocol.put32(response,4,value);System.arraycopy(data,0,response,8,data.length);if(calculatedDigest){response[response.length-2]=0x37;response[response.length-1]=0x31;}reply=C5RomProtocol.slip(response);pos=0;
  }
  public int read(byte[] b,int timeout){int n=Math.min(b.length,reply.length-pos);System.arraycopy(reply,pos,b,0,n);pos+=n;return n;}
 }
 static byte[] decode(byte[] p){ByteArrayOutputStream b=new ByteArrayOutputStream();for(int i=1;i<p.length-1;i++){int v=p[i]&255;if(v==219)v=(p[++i]&255)==220?192:219;b.write(v);}return b.toByteArray();}
 static byte[] app(int rev,String version,int elf)throws Exception{byte[] b=C5FlashSafetyTest.image(rev);byte[] v=version.getBytes("US-ASCII");Arrays.fill(b,48,80,(byte)0);System.arraycopy(v,0,b,48,v.length);Arrays.fill(b,176,208,(byte)elf);int xor=0xef;for(int i=32;i<288;i++)xor^=b[i]&255;b[303]=(byte)xor;return b;}
 static C5RomFlasher.Expected expected(C5RomFlasher.Inspection i,byte[] image)throws Exception{return new C5RomFlasher.Expected(C5RomFlasher.digest("SHA-256",image),i.project,i.device.revision,i.partitionTableSha256,i.deviceId,i.elfSha256,i.version);}
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();C5RomFlasher updater=new C5RomFlasher(f,()->f.cancel,null);C5RomFlasher.Inspection i=updater.inspect();C5RomProtocolTest.check(i.version.equals("1.0.0")&&i.deviceId.equals("9abc12345678"));
  // Normative C5 SPI address vectors: 24-bit address is LSB aligned (C3 inherited SPI_ADDR_REG_MSB=false).
  C5RomProtocolTest.check(f.readAddresses.contains(0x8000)&&f.readAddresses.contains(0x8ffc)&&f.readAddresses.contains(0x10000)&&f.readAddresses.contains(0x1011c));
  C5RomProtocolTest.check(!f.readAddresses.contains(0x800000));
  byte[] next=app(1,"1.1.0",8);C5RomFlasher.Expected e=expected(i,next);byte nvs=f.flash[0x9000],storage=f.flash[0x200000];updater.flash(next,e);C5RomProtocolTest.check(f.erases==1&&f.written==1024&&f.end==1&&f.flash[0x9000]==nvs&&f.flash[0x200000]==storage);for(int x=next.length;x<1024;x++)C5RomProtocolTest.check((f.flash[65536+x]&255)==255);
  i=updater.inspect();updater.flash(next,expected(i,next));C5RomProtocolTest.check(f.erases==1);
  final C5RomFlasher.Expected old=e;C5RomProtocolTest.fail(()->updater.flash(next,old));C5RomProtocolTest.check(f.erases==1);
  Fake lower=new Fake();C5RomFlasher lowerUpdater=new C5RomFlasher(lower,()->false,null);byte[] downgrade=app(1,"0.9.0",9);lowerUpdater.flash(downgrade,expected(lowerUpdater.inspect(),downgrade));C5RomProtocolTest.check(lower.erases==1);
  for(String development:new String[]{"v0.1.1-9-gc673ee6-dirty","1.0.0-dev","abcdef012-dirty","dev"}){
   Fake dev=new Fake();byte[] image=app(1,development,7);System.arraycopy(image,0,dev.flash,65536,image.length);C5RomFlasher devUpdater=new C5RomFlasher(dev,()->false,null);C5RomFlasher.Expected de=expected(devUpdater.inspect(),next);C5RomProtocolTest.fail(()->devUpdater.flash(next,de));C5RomProtocolTest.check(dev.erases==0&&dev.written==0);
  }
  Fake manual=new Fake();byte[] developmentImage=app(1,"1.0.0-dev",7);System.arraycopy(developmentImage,0,manual.flash,65536,developmentImage.length);C5RomFlasher manualUpdater=new C5RomFlasher(manual,()->false,null);C5RomFlasher.Expected manualPin=expected(manualUpdater.inspect(),next);
  C5RomProtocolTest.fail(()->manualUpdater.flashLocalMaintenance(next,manualPin,false));C5RomProtocolTest.check(manual.erases==0);
  manual.flash[0x9000]=0x42;manual.flash[0x200000]=0x24;
  String manualNvs=manualUpdater.preservedDataDigest(0x9000,0x6000),manualFs=manualUpdater.preservedDataDigest(0x200000,0xe00000);
  manualUpdater.flashLocalMaintenance(next,manualPin,true);C5RomProtocolTest.check(manual.erases==1&&manual.flash[0x9000]==0x42&&manual.flash[0x200000]==0x24);
  C5RomProtocolTest.check(manualNvs.equals(manualUpdater.preservedDataDigest(0x9000,0x6000))&&manualFs.equals(manualUpdater.preservedDataDigest(0x200000,0xe00000)));
  C5RomProtocolTest.fail(()->manualUpdater.preservedDataDigest(0,0x1000000));
  byte[] target=app(1,"1.2.0",9);C5RomFlasher.Expected pinned=expected(i,target);f.regs.put(0x600b4844,1);C5RomProtocolTest.fail(()->updater.flash(target,pinned));C5RomProtocolTest.check(f.erases==1);f.regs.put(0x600b4844,0x12345678);
  f.flash[0x8000+12]='X';C5RomProtocolTest.fail(()->updater.flash(target,pinned));C5RomProtocolTest.check(f.erases==1);f.flash[0x8000+12]='n';
  f.badDigest=true;C5RomProtocolTest.fail(()->updater.flash(target,pinned));C5RomProtocolTest.check(f.erases==2&&f.end==1);
  int before=f.erases;f.cancel=true;C5RomProtocolTest.fail(()->updater.flash(target,pinned));C5RomProtocolTest.check(f.erases==before);f.cancel=false;f.broken=true;C5RomProtocolTest.fail(()->updater.flash(target,pinned));C5RomProtocolTest.check(f.erases==before);
  for(int rev:new int[]{1,100,102}){Fake device=new Fake();device.revision=rev;C5RomProtocolTest.check(new C5RomFlasher(device,()->false,null).detect().revision==rev);}
  Fake recovery=new Fake();C5RomFlasher recoveryUpdater=new C5RomFlasher(recovery,()->recovery.cancel,null);byte[] same=app(1,"1.0.0",7);recovery.flash[65536+250]^=1;C5RomFlasher.Inspection partial=recoveryUpdater.inspect();recoveryUpdater.flash(same,expected(partial,same));C5RomProtocolTest.check(recovery.erases==1);
  Fake cancelDevice=new Fake();C5RomFlasher cancelUpdater=new C5RomFlasher(cancelDevice,()->cancelDevice.cancel,null);C5RomFlasher.Inspection ci=cancelUpdater.inspect();cancelDevice.cancelAfterErase=true;C5RomProtocolTest.fail(()->cancelUpdater.flash(next,expected(ci,next)));C5RomProtocolTest.check(cancelDevice.erases==1&&cancelDevice.written==0&&cancelDevice.end==0);
  Fake wrongHash=new Fake();C5RomFlasher hashUpdater=new C5RomFlasher(wrongHash,()->false,null);C5RomFlasher.Inspection hi=hashUpdater.inspect();C5RomFlasher.Expected he=expected(hi,next);C5RomFlasher.Expected wrongExpected=new C5RomFlasher.Expected(he.imageSha256,he.project,he.revision,new String(new char[64]).replace('\0','0'),he.deviceId,he.currentElfSha256,he.currentVersion);C5RomProtocolTest.fail(()->hashUpdater.flash(next,wrongExpected));C5RomProtocolTest.check(wrongHash.erases==0);
  C5RomProtocolTest.check(C5RomFlasher.compareVersions("1.0.0","v0.1.1-14-gabcdef-dirty")>0);C5RomProtocolTest.fail(()->C5RomFlasher.compareVersions("1.0.0","unknown"));
  System.out.println("C5FlashIntegrationTest passed");
 }
}
