package com.fensoft.c4;
import java.io.*;
import java.util.*;

public final class EspPluginTest {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 interface Throwing {void run()throws Exception;}
 static void fails(Throwing action)throws Exception{boolean failed=false;try{action.run();}catch(IOException e){failed=true;}check(failed,"operation must reject invalid transfer");}
 static final class Peer implements EspPluginTransfer.Peer {
  byte[] bytes=new byte[0],staged;String hash="";int offset,begins;boolean badOffset,badHash,retired;
  public EspPluginTransfer.Info info()throws Exception {if(retired)throw new IOException("retired session");return new EspPluginTransfer.Info(hash,bytes.length,false,false,"simulated","");}
  public void begin(String hash,int size){begins++;staged=new byte[size];offset=0;}
  public int chunk(int off,byte[] block)throws Exception {if(retired)throw new IOException("retired session");check(off==offset&&block.length<=768,"sequential bounded chunks");System.arraycopy(block,0,staged,off,block.length);offset+=block.length;return badOffset?offset+1:offset;}
  public EspPluginTransfer.Info commit()throws Exception {bytes=staged;hash=badHash?String.join("",Collections.nCopies(64,"0")):EspPluginTransfer.hash(bytes);return info();}
  public EspPluginTransfer.Block get(String expected,int off,int length)throws Exception {info();return new EspPluginTransfer.Block(off,Arrays.copyOfRange(bytes,off,Math.min(bytes.length,off+length)),off+length>=bytes.length,badHash?"bad":hash);}
  public EspPluginTransfer.Info run(boolean enabled)throws Exception{return info();}
 }
 public static void main(String[] args)throws Exception {
  String jsonc="{ // comment\n\"url\":\"http://x/*literal*/\", /* multi\nline */ \"quote\":\"\\\"//\"}";
  String stripped=EspPluginTransfer.stripComments(jsonc);
  check(stripped.contains("http://x/*literal*/")&&stripped.contains("\\\"//"),"comments in strings retained");
  check(!stripped.contains("comment")&&!stripped.contains("multi"),"real comments stripped");
  fails(()->EspPluginTransfer.stripComments("{/*missing end"));
  String deep="0";for(int n=0;n<40;n++)deep="["+deep+"]";final String nested=deep;
  fails(()->EspPluginTransfer.stripComments(nested));
  // Android JSONObject accepts single quotes; do not let them hide nesting
  // from the strict-JSON preflight that protects the UI thread's stack.
  final String lenient="{'x\"':"+nested+",'y\"':1}";
  fails(()->EspPluginTransfer.stripComments(lenient));
  byte[] raw=new byte[2600];Arrays.fill(raw,(byte)' ');raw[0]='{';raw[2599]='}';
  Peer p=new Peer();check(EspPluginTransfer.sync(p,raw),"changed JSON uploaded");
  check(!EspPluginTransfer.sync(p,raw)&&p.begins==1,"same hash never rewrites storage");
  check(Arrays.equals(raw,EspPluginTransfer.read(p)),"download verifies and preserves bytes");
  p.badHash=true;fails(()->EspPluginTransfer.read(p));p.badHash=false;
  Peer wrong=new Peer();wrong.badOffset=true;fails(()->EspPluginTransfer.sync(wrong,raw));
  Peer bad=new Peer();bad.badHash=true;fails(()->EspPluginTransfer.sync(bad,raw));
  p.retired=true;fails(()->EspPluginTransfer.sync(p,raw));
  fails(()->EspPluginTransfer.sync(new Peer(),new byte[32769]));
  System.out.println("PASS "+checks+" ESP plugin checks");
 }
}
