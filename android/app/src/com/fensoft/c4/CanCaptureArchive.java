package com.fensoft.c4;

import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Durable original captures. Never feed their frames into live actions/cursors. */
final class CanCaptureArchive {
 static final int MAX_GZIP=2*1024*1024,MAX_RAW=1024*1024;
 interface Source {byte[] read(int offset,int length)throws Exception;}
 interface Durability {void sync(File directory)throws Exception;}
 static boolean validName(String name){return name!=null&&name.matches("can-[0-9a-f]{32}-[0-9a-f]{16}\\.jsonl\\.gz");}
 static File recover(File directory,String name,int size,String hash,Source source,Durability durability)throws Exception {
  if(!validName(name)||size<18||size>MAX_GZIP||hash==null||!hash.matches("[0-9a-f]{64}"))throw new IOException("Métadonnées capture invalides");
  if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Dossier des captures indisponible");
  File target=new File(directory,name),part=new File(directory,name+".part");
  if(target.exists()){
   // A previous connection may have lost the remote deletion reply.
   validate(target,size,hash);durability.sync(directory);durability.sync(directory.getParentFile());return target;
  }
  try{
   try(FileOutputStream file=new FileOutputStream(part);BufferedOutputStream out=new BufferedOutputStream(file)){
    for(int offset=0;offset<size;){int length=Math.min(768,size-offset);byte[] bytes=source.read(offset,length);
     if(bytes==null||bytes.length==0||bytes.length>length)throw new IOException("Bloc capture incomplet");
     out.write(bytes);offset+=bytes.length;
    }
    out.flush();file.getFD().sync();
   }
   validate(part,size,hash);
   if(!part.renameTo(target))throw new IOException("Activation locale de la capture impossible");
   durability.sync(directory);durability.sync(directory.getParentFile());
   return target;
  }finally{if(part.exists())part.delete();}
 }
 private static void validate(File file,int size,String expected)throws Exception {
  if(file.length()!=size)throw new IOException("Taille capture incohérente");
  MessageDigest sha=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[4096];int n;
  try(InputStream in=new FileInputStream(file)){while((n=in.read(buffer))!=-1)sha.update(buffer,0,n);}
  StringBuilder hash=new StringBuilder();for(byte b:sha.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
  if(!hash.toString().equals(expected))throw new IOException("Empreinte capture invalide");
  // Reading through EOF checks gzip CRC/ISIZE before any remote deletion.
  int total=0;try(InputStream in=new GZIPInputStream(new FileInputStream(file))){while((n=in.read(buffer))!=-1){total+=n;if(total>MAX_RAW)throw new IOException("Capture décompressée trop volumineuse");}}
  if(total==0)throw new IOException("Capture vide");
 }
 static File[] completed(File directory){File[] files=directory.listFiles((dir,name)->validName(name));if(files==null)return new File[0];Arrays.sort(files,Comparator.comparing(File::getName));return files;}
 static void exportZip(File directory,OutputStream output)throws IOException {
  try(ZipOutputStream zip=new ZipOutputStream(output)){
   zip.setLevel(0);byte[] buffer=new byte[4096];
   for(File file:completed(directory)){
    zip.putNextEntry(new ZipEntry(file.getName()));
    try(InputStream in=new FileInputStream(file)){int n;while((n=in.read(buffer))!=-1)zip.write(buffer,0,n);}
    zip.closeEntry();
   }
  }
 }
}
