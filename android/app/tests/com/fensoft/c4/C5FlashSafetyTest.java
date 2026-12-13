package com.fensoft.c4;
import java.io.*;
import java.util.*;
public final class C5FlashSafetyTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 interface Work{void run()throws Exception;}
 static void fail(Work w)throws Exception{try{w.run();}catch(IOException e){return;}throw new AssertionError("Expected refusal");}
 static byte[] image(int revision)throws Exception{
  byte[] b=new byte[304];b[0]=(byte)0xe9;b[1]=1;b[3]=0x40;b[12]=23;b[15]=(byte)revision;b[16]=(byte)(revision>>>8);b[17]=(byte)revision;b[18]=(byte)(revision>>>8);C5RomProtocol.put32(b,28,256);C5RomProtocol.put32(b,32,0xabcd5432);byte[] name="RT3_CAN_bridge".getBytes("US-ASCII");System.arraycopy(name,0,b,80,name.length);byte[] version="1.0.0".getBytes("US-ASCII");System.arraycopy(version,0,b,48,version.length);int xor=0xef;for(int i=32;i<288;i++)xor^=b[i]&255;b[303]=(byte)xor;return b;
 }
 public static void main(String[] args)throws Exception{
  for(int r:new int[]{1,100,102}){byte[] b=image(r);C5RomFlasher.validateImage(b,C5RomFlasher.digest("SHA-256",b),"RT3_CAN_bridge",r);}
  byte[] b=image(1);fail(()->C5RomFlasher.validateImage(b,"00","RT3_CAN_bridge",1));fail(()->C5RomFlasher.validateImage(b,C5RomFlasher.digest("SHA-256",b),"Other",1));fail(()->C5RomFlasher.validateImage(b,C5RomFlasher.digest("SHA-256",b),"RT3_CAN_bridge",100));
  b[40]^=1;fail(()->C5RomFlasher.validateImage(b,C5RomFlasher.digest("SHA-256",b),"RT3_CAN_bridge",1));
  C5RomFlasher.validateSecurity(23,0,0,1);C5RomFlasher.validateSecurity(23,0,0,100);C5RomFlasher.validateSecurity(23,0,0,102);
  fail(()->C5RomFlasher.validateSecurity(13,0,0,1));fail(()->C5RomFlasher.validateSecurity(23,1,0,1));fail(()->C5RomFlasher.validateSecurity(23,0,1,1));fail(()->C5RomFlasher.validateSecurity(23,0,0,101));
  System.out.println("C5FlashSafetyTest passed");
 }
}
