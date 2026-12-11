package com.fensoft.c4;
import java.util.*;
import java.io.*;
public final class EspPluginSyncTest {
 static final class Memory implements EspPluginTransfer.Peer {
  final Map<String,byte[]> data;final String id;byte[] upload;int offset;
  Memory(Map<String,byte[]> data,String id){this.data=data;this.id=id;}
  public boolean collections(){return true;}
  public EspPluginTransfer.Peer forPlugin(String id){return new Memory(data,id);}
  public List<String> ids(){return new ArrayList<>(data.keySet());}
  public void delete(){data.remove(id);}
  public EspPluginTransfer.Info info()throws Exception {byte[] raw=data.get(id);return new EspPluginTransfer.Info(raw==null?"":EspPluginTransfer.hash(raw),raw==null?0:raw.length,false,false,"simulated","");}
  public void begin(String hash,int size)throws Exception {int total=size;for(Map.Entry<String,byte[]> e:data.entrySet())if(!e.getKey().equals(id))total+=e.getValue().length;if(total>128*1024)throw new IOException("aggregate quota exceeded before shrinking later plugin");upload=new byte[size];offset=0;}
  public int chunk(int off,byte[] raw)throws Exception {if(off!=offset)throw new IOException("offset");System.arraycopy(raw,0,upload,off,raw.length);return offset+=raw.length;}
  public EspPluginTransfer.Info commit()throws Exception {data.put(id,upload);return info();}
  public EspPluginTransfer.Block get(String hash,int offset,int size)throws Exception {throw new IOException("not used");}
  public EspPluginTransfer.Info run(boolean enabled)throws Exception {throw new IOException("sync must never start plugins");}
 }
 public static void main(String[] args)throws Exception {
  Map<String,byte[]> remote=new LinkedHashMap<>();remote.put("a",new byte[16384]);remote.put("b",new byte[32768]);remote.put("c",new byte[32768]);remote.put("d",new byte[32768]);remote.put("e",new byte[16384]);
  List<EspPluginTransfer.Definition> desired=new ArrayList<>();for(String id:remote.keySet())desired.add(new EspPluginTransfer.Definition(id,new byte[id.equals("a")?32768:id.equals("b")?16384:remote.get(id).length]));
  int changed=EspPluginTransfer.syncAll(new Memory(remote,null),desired);
  if(changed!=2||remote.get("a").length!=32768||remote.get("b").length!=16384)throw new AssertionError("shrink before grow, final catalogue exact");
  remote.put("unknown",new byte[8]);EspPluginTransfer.syncAll(new Memory(remote,null),desired);
  if(remote.containsKey("unknown"))throw new AssertionError("Android catalogue is authoritative");
  System.out.println("PASS 2 authoritative plugin sync checks");
 }
}
