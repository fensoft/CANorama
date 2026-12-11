package com.fensoft.c4;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

public final class CanCaptureArchiveTest {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 interface Work {void run()throws Exception;}
 static void fails(Work work)throws Exception {try{work.run();throw new AssertionError("Expected failure");}catch(IOException expected){checks++;}}
 static String hash(byte[] bytes)throws Exception {StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format("%02x",b&255));return s.toString();}
 static byte[] gzip(byte[] raw)throws Exception {ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPOutputStream gz=new GZIPOutputStream(out)){gz.write(raw);}return out.toByteArray();}
 static File recover(File dir,String name,int size,String hash,CanCaptureArchive.Source source)throws Exception {
  return CanCaptureArchive.recover(dir,name,size,hash,source,directory->{});
 }
 public static void main(String[] args)throws Exception {
  File dir=Files.createTempDirectory("can-captures-test").toFile();
  String name="can-0123456789abcdef0123456789abcdef-0000000000000001.jsonl.gz";
  byte[] bytes=gzip("{\"type\":\"can\",\"historical\":true}\n".getBytes("UTF-8"));String sha=hash(bytes);
  int[] calls={0};
  CanCaptureArchive.Source source=(off,len)->{calls[0]++;check(len<=768,"bounded block");return Arrays.copyOfRange(bytes,off,Math.min(bytes.length,off+len));};
  File saved=recover(dir,name,bytes.length,sha,source);
  check(Arrays.equals(bytes,Files.readAllBytes(saved.toPath())),"gzip persisted unchanged");
  int count=calls[0];recover(dir,name,bytes.length,sha,source);check(calls[0]==count,"durable copy reused after lost deletion reply");
  fails(()->recover(dir,"../outside",bytes.length,sha,source));
  Files.delete(saved.toPath());
  fails(()->recover(dir,name,bytes.length,String.join("",Collections.nCopies(64,"0")),source));
  check(!saved.exists(),"wrong hash not published");
  fails(()->recover(dir,name,bytes.length,sha,(off,len)->new byte[0]));
  fails(()->recover(dir,name,bytes.length,sha,(off,len)->{throw new IOException("detached");}));
  check(!saved.exists()&&!new File(dir,name+".part").exists(),"disconnect leaves no published partial archive");
  byte[] bad=bytes.clone();bad[bad.length-8]^=1;
  fails(()->recover(dir,name,bad.length,hash(bad),(off,len)->Arrays.copyOfRange(bad,off,Math.min(bad.length,off+len))));
  byte[] oversized=gzip(new byte[1024*1024+1]);
  fails(()->recover(dir,name,oversized.length,hash(oversized),(off,len)->Arrays.copyOfRange(oversized,off,Math.min(oversized.length,off+len))));
  fails(()->CanCaptureArchive.recover(dir,name,bytes.length,sha,source,directory->{throw new IOException("directory sync failed");}));
  ArrayList<File> synced=new ArrayList<>();
  CanCaptureArchive.recover(dir,name,bytes.length,sha,source,directory->synced.add(directory));
  check(synced.contains(dir)&&synced.contains(dir.getParentFile()),"durable recovery syncs filename and parent directory, including retry");
  ByteArrayOutputStream zip=new ByteArrayOutputStream();CanCaptureArchive.exportZip(dir,zip);
  try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip.toByteArray()))){check(name.equals(in.getNextEntry().getName()),"export contains original named gzip");ByteArrayOutputStream copy=new ByteArrayOutputStream();byte[] buf=new byte[512];int n;while((n=in.read(buf))!=-1)copy.write(buf,0,n);check(Arrays.equals(bytes,copy.toByteArray()),"export bytes identical");check(in.getNextEntry()==null,"only completed files exported");}
  System.out.println("PASS "+checks+" capture archive checks");
 }
}
