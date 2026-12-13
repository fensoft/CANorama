package com.fensoft.c4;
import java.io.*;
import java.util.*;
public final class C5RomProtocolTest {
 static void check(boolean b) { if(!b)throw new AssertionError(); }
 interface Work { void run() throws Exception; }
 static void fail(Work w) throws Exception { try{w.run();}catch(IOException e){return;}throw new AssertionError("Expected failure"); }
 static final class Fake implements C5RomProtocol.Transport {
  byte[] reply; int position; int writes; boolean timeout; int opcode=8; int status; boolean malformed,padding;
  public void write(byte[] packet) {writes++;byte[] body=new byte[12];body[0]=1;body[1]=(byte)opcode;body[2]=4;body[8]=(byte)status;if(padding){body[10]=0x37;body[11]=0x31;}reply=C5RomProtocol.slip(body);position=0;if(malformed)reply=new byte[]{(byte)192,1,(byte)219,0,(byte)192};}
  public int read(byte[] out,int ms){if(timeout||position==reply.length)return 0;out[0]=reply[position++];return 1;}
 }
 public static void main(String[] args)throws Exception {
  check(Arrays.equals(C5RomProtocol.slip(new byte[]{(byte)192,(byte)219}),new byte[]{(byte)192,(byte)219,(byte)220,(byte)219,(byte)221,(byte)192}));
  check(C5RomProtocol.checksum(new byte[]{1,2,3})==0xef);
  Fake f=new Fake();C5RomProtocol p=new C5RomProtocol(f,()->false);p.sync();check(f.writes==1);
  f.opcode=9;fail(()->p.command(8,new byte[0],0,10));
  f.opcode=8;f.status=1;fail(()->p.command(8,new byte[0],0,10));
  f.status=0;f.malformed=true;fail(()->p.command(8,new byte[0],0,10));
  f.malformed=false;f.padding=true;p.command(8,new byte[0],0,10);f.padding=false;
  int beforeTimeout=f.writes;f.timeout=true;fail(()->p.sync());check(f.writes==beforeTimeout+3);
  int before=f.writes;fail(()->new C5RomProtocol(f,()->true).sync());check(f.writes==before);
  System.out.println("C5RomProtocolTest passed");
 }
}
