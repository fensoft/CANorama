package com.fensoft.c4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Platform-independent, bounded transfer; a Peer is bound to ONE connection. */
final class EspPluginTransfer {
 static final int LIMIT=32768,CHUNK=768;
 static final class Definition {
  final String id;final byte[] raw;
  Definition(String id,byte[] raw){this.id=id;this.raw=raw.clone();}
 }
 static int syncAll(Peer peer,List<Definition> definitions)throws Exception {
  Set<String> known=new HashSet<>();int total=0;
  for(Definition d:definitions){if(!d.id.matches("[a-z0-9_-]{1,48}")||!known.add(d.id)||d.raw.length==0||d.raw.length>LIMIT)throw new IOException("Définition de plugin invalide");total+=d.raw.length;}
  if(definitions.size()>16||total>128*1024)throw new IOException("Catalogue trop grand");
  if(!peer.collections()&&(definitions.size()>1||(!definitions.isEmpty()&&!definitions.get(0).id.equals("default"))))throw new IOException("Mettez à jour le firmware ESP pour plusieurs plugins");
  for(String id:peer.ids())if(!known.contains(id))peer.forPlugin(id).delete();
  final Map<String,Integer> delta=new HashMap<>();
  for(Definition d:definitions){Info old=peer.forPlugin(d.id).info();validateInfo(old);delta.put(d.id,d.raw.length-old.size);}
  List<Definition> ordered=new ArrayList<>(definitions);Collections.sort(ordered,(a,b)->Integer.compare(delta.get(a.id),delta.get(b.id)));
  int changed=0;for(Definition d:ordered)if(sync(peer.forPlugin(d.id),d.raw))changed++;return changed;
 }
 static final class Info {
  final String hash,backend,error;final int size;final boolean enabled,suspended;final Boolean canWrite;
  Info(String hash,int size,boolean enabled,boolean suspended,String backend,String error){this(hash,size,enabled,suspended,backend,error,null);}
  Info(String hash,int size,boolean enabled,boolean suspended,String backend,String error,Boolean canWrite){this.hash=hash;this.size=size;this.enabled=enabled;this.suspended=suspended;this.backend=backend;this.error=error;this.canWrite=canWrite;}
 }
 static final class Block {
  final int offset;final byte[] data;final boolean eof;final String hash;
  Block(int offset,byte[] data,boolean eof,String hash){this.offset=offset;this.data=data;this.eof=eof;this.hash=hash;}
 }
 interface Peer {
  default boolean collections(){return false;}
  default Peer forPlugin(String id)throws Exception {if("default".equals(id))return this;throw new IOException("Firmware multi-plugin requis");}
  default void delete()throws Exception {throw new IOException("Firmware multi-plugin requis pour supprimer");}
  default List<String> ids()throws Exception{return info().size==0?Collections.emptyList():Collections.singletonList("default");}
  default EspPluginLog.Page logs(String boot,long after)throws Exception {throw new IOException("Mettez à jour le firmware pour le journal des plugins");}
  Info info()throws Exception;
  void begin(String hash,int size)throws Exception;
  int chunk(int offset,byte[] data)throws Exception;
  Info commit()throws Exception;
  Block get(String hash,int offset,int length)throws Exception;
  Info run(boolean enabled)throws Exception;
 }
 static String hash(byte[] bytes)throws IOException {
  try {StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
  catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
 }
 static String stripComments(String text)throws IOException {
  StringBuilder out=new StringBuilder();boolean quoted=false,escape=false;int depth=0;
  for(int i=0;i<text.length();i++) {
   char c=text.charAt(i),next=i+1<text.length()?text.charAt(i+1):0;
   if(quoted){out.append(c);if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quoted=false;continue;}
   if(c=='"'){quoted=true;out.append(c);continue;}
   if(c=='/'&&next=='/'){out.append(' ');i+=2;while(i<text.length()&&text.charAt(i)!='\n')i++;if(i<text.length())out.append('\n');continue;}
   if(c=='/'&&next=='*'){
    out.append(' ');i+=2;
    while(i+1<text.length()&&!(text.charAt(i)=='*'&&text.charAt(i+1)=='/')){if(text.charAt(i)=='\n')out.append('\n');i++;}
    if(i+1>=text.length())throw new IOException("Commentaire non terminé");i++;continue;
   }
   if(c=='\'')throw new IOException("JSON : utilisez des guillemets doubles");
   if(c=='{'||c=='['){if(++depth>32)throw new IOException("Profondeur JSON limitée à 32");}
   else if(c=='}'||c==']'){if(--depth<0)throw new IOException("JSON incomplet");}
   out.append(c);
  }
  if(quoted||depth!=0)throw new IOException("JSON non terminé");return out.toString();
 }
 static void validateInfo(Info info)throws IOException {
  if(info==null||info.size<0||info.size>LIMIT||!(info.size==0?info.hash.isEmpty():info.hash.matches("[0-9a-f]{64}")))throw new IOException("Métadonnées plugin invalides");
 }
 static boolean sync(Peer peer,byte[] raw)throws Exception {
  if(raw==null||raw.length==0||raw.length>LIMIT)throw new IOException("Plugin limité à 32768 octets");
  byte[] snapshot=raw.clone();String expected=hash(snapshot);Info info=peer.info();validateInfo(info);
  if(expected.equals(info.hash)&&info.size==snapshot.length)return false;
  peer.begin(expected,snapshot.length);
  for(int off=0;off<snapshot.length;){int end=Math.min(snapshot.length,off+CHUNK);if(peer.chunk(off,Arrays.copyOfRange(snapshot,off,end))!=end)throw new IOException("Offset plugin incohérent");off=end;}
  Info ack=peer.commit();validateInfo(ack);
  if(!expected.equals(ack.hash)||ack.size!=snapshot.length)throw new IOException("Accusé plugin incohérent");
  return true;
 }
 static byte[] read(Peer peer)throws Exception {
  Info info=peer.info();validateInfo(info);if(info.size==0)throw new IOException("Aucun plugin sur l’ESP");
  ByteArrayOutputStream out=new ByteArrayOutputStream(info.size);
  while(out.size()<info.size){int off=out.size(),length=Math.min(CHUNK,info.size-off);Block b=peer.get(info.hash,off,length);
   if(b==null||b.offset!=off||!info.hash.equals(b.hash)||b.data.length!=length||b.eof!=(off+length==info.size))throw new IOException("Bloc plugin incohérent");
   out.write(b.data);
  }
  byte[] raw=out.toByteArray();if(!info.hash.equals(hash(raw)))throw new IOException("Empreinte plugin incohérente");return raw;
 }
}
