package com.fensoft.c4;
import java.util.*;
import java.io.*;
public final class EspPluginLifecycleTest {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 interface Work {void run()throws Exception;}
 static void fails(Work work,String reason)throws Exception {try{work.run();throw new AssertionError("expected "+reason);}catch(IOException e){check(e.getMessage().contains(reason),"original error: "+e);}}
 static final class Store implements EspPluginLifecycle.Removals {
  Set<String> ids=new HashSet<>();boolean fail;int writes,failOn;
  public Set<String> read(){return new HashSet<>(ids);}
  public void write(Set<String> value)throws Exception {writes++;if(fail||writes==failOn)throw new IOException("persistence");ids=new HashSet<>(value);}
  final Map<String,Long> generations=new HashMap<>();
  public long generation(String id){return generations.containsKey(id)?generations.get(id):0;}
  public void writeIntent(Set<String> value,String id,long generation)throws Exception {write(value);generations.put(id,generation);}
  final Map<String,Long> confirmed=new HashMap<>();boolean failConfirm;
  public long confirmedGeneration(String id){return confirmed.containsKey(id)?confirmed.get(id):-1;}
  public void confirm(String id,long generation)throws Exception {if(failConfirm)throw new IOException("confirmation persistence");confirmed.put(id,generation);}
 }
 static EspPluginLifecycle.Removals wrapper(Store store){return new EspPluginLifecycle.Removals(){
  public Set<String> read(){return store.read();}
  public void write(Set<String> ids)throws Exception {store.write(ids);}
  public long generation(String id){return store.generation(id);}
  public void writeIntent(Set<String> ids,String id,long generation)throws Exception {store.writeIntent(ids,id,generation);}
  public long confirmedGeneration(String id){return store.confirmedGeneration(id);}
  public void confirm(String id,long generation)throws Exception {store.confirm(id,generation);}
 };}
 static final class State {Map<String,byte[]> data=new HashMap<>();Set<String> running=new HashSet<>();Boolean writable;int deletes,begins,runs;boolean lostDelete,lostRun,failRun,failUpload,ignoreDelete;Work onRun,onDelete,onCommit;}
 static final class Peer implements EspPluginTransfer.Peer {
  final State s;final String id;byte[] upload;int offset;
  Peer(State s,String id){this.s=s;this.id=id;}
  public boolean collections(){return true;}
  public EspPluginTransfer.Peer forPlugin(String id){return new Peer(s,id);}
  public List<String> ids(){return new ArrayList<>(s.data.keySet());}
  public EspPluginTransfer.Info info()throws Exception {byte[] raw=s.data.get(id);return new EspPluginTransfer.Info(raw==null?"":EspPluginTransfer.hash(raw),raw==null?0:raw.length,s.running.contains(id),false,"real","",s.writable);}
  public void delete()throws Exception {s.deletes++;if(!s.ignoreDelete){s.data.remove(id);s.running.remove(id);}if(s.onDelete!=null)s.onDelete.run();if(s.lostDelete)throw new IOException("lost ACK");}
  public void begin(String hash,int size)throws Exception {s.begins++;if(s.failUpload)throw new IOException("upload failed");upload=new byte[size];offset=0;}
  public int chunk(int off,byte[] raw){System.arraycopy(raw,0,upload,off,raw.length);return offset=off+raw.length;}
  public EspPluginTransfer.Info commit()throws Exception {s.data.put(id,upload);s.running.remove(id);if(s.onCommit!=null)s.onCommit.run();return info();}
  public EspPluginTransfer.Block get(String hash,int off,int size){throw new AssertionError();}
  public EspPluginTransfer.Info run(boolean on)throws Exception {s.runs++;if(s.failRun)throw new IOException("run failed");if(on)s.running.add(id);else s.running.remove(id);if(s.onRun!=null)s.onRun.run();if(s.lostRun)throw new IOException("lost run ACK");return info();}
 }
 public static void main(String[] args)throws Exception {
  EspPluginTransfer.Definition a=new EspPluginTransfer.Definition("a",new byte[]{1}),b=new EspPluginTransfer.Definition("b",new byte[]{2});
  List<EspPluginTransfer.Definition> definitions=Arrays.asList(a,b);Store store=new Store();State s=new State();Peer peer=new Peer(s,null);
  EspPluginLifecycle.reconcile(peer,definitions,store);check(s.data.size()==2&&s.runs==0,"legacy installs without running");
  s.running.add("a");s.running.add("b");s.lostDelete=true;fails(()->EspPluginLifecycle.remove(peer,"a",store),"lost ACK");check(store.ids.contains("a")&&!s.running.contains("a")&&s.running.contains("b"),"durable intent before lost ACK, other plugin preserved");
  s.lostDelete=false;int deletes=s.deletes;EspPluginLifecycle.reconcile(new Peer(s,null),definitions,store);check(s.deletes==deletes+1&&!s.data.containsKey("a")&&s.runs==0,"reconnect retries orphan delete, no reinstall/run");
  s.writable=false;fails(()->EspPluginLifecycle.start(peer,a,store),"CAN non inscriptible");check(!s.data.containsKey("a")&&s.runs==0,"known readonly blocks before upload/run");
  s.writable=null;EspPluginLifecycle.start(peer,a,store);check(!store.ids.contains("a")&&s.running.contains("a"),"legacy unknown supported, ACK clears removal");
  store.fail=true;deletes=s.deletes;fails(()->EspPluginLifecycle.remove(peer,"a",store),"persistence");check(s.deletes==deletes&&s.running.contains("a"),"failed persistence sends no delete");store.fail=false;
  EspPluginLifecycle.remove(peer,"a",store);s.failRun=true;s.lostDelete=true;fails(()->EspPluginLifecycle.start(peer,a,store),"run failed");check(store.ids.contains("a")&&!s.data.containsKey("a")&&!s.running.contains("a"),"failed start cleanup does not mask error or clear marker");
  s.failRun=false;s.lostDelete=false;s.failUpload=true;fails(()->EspPluginLifecycle.start(peer,a,store),"upload failed");check(store.ids.contains("a"),"upload failure stays removed");s.failUpload=false;
  store.fail=true;fails(()->EspPluginLifecycle.start(peer,a,store),"persistence");check(!s.running.contains("a")&&!s.data.containsKey("a"),"failure clearing marker cleans installed/running state");
  check(new EspPluginTransfer.Info("",0,false,false,"","").canWrite==null,"six argument metadata remains unknown");
  check("detail".equals(EspPluginLifecycle.reason("invalid_or_unavailable: detail")),"strip only known generic prefix");
  check("invalid_or_unavailable_custom".equals(EspPluginLifecycle.reason("invalid_or_unavailable_custom")),"unknown protocol text preserved");
  Store fresh=new Store();State failed=new State();Peer failedPeer=new Peer(failed,null);failed.failRun=true;
  fails(()->EspPluginLifecycle.start(failedPeer,a,fresh),"run failed");check(fresh.ids.contains("a"),"failed first start durably opts out of legacy reinstall");
  failed.failRun=false;EspPluginLifecycle.reconcile(failedPeer,definitions,fresh);check(!failed.data.containsKey("a")&&failed.runs==1,"reconnect never retries failed Run");
  fresh.ids.remove("a");fresh.ids.add("b");failed.data.put("b",new byte[]{2});failed.lostDelete=true;
  fails(()->EspPluginLifecycle.reconcile(failedPeer,definitions,fresh),"lost ACK");check(fresh.ids.contains("b")&&!failed.data.containsKey("b"),"reconcile delete failure retains durable removal");
  Store clearFailure=new Store();State acked=new State();Peer ackedPeer=new Peer(acked,null);clearFailure.failOn=2;
  fails(()->EspPluginLifecycle.start(ackedPeer,a,clearFailure),"persistence");check(clearFailure.ids.contains("a")&&acked.runs==1&&acked.data.isEmpty()&&acked.running.isEmpty(),"failed durable clear after successful run ACK deletes and retains removal");
  clearFailure.failOn=0;acked.lostRun=true;fails(()->EspPluginLifecycle.start(ackedPeer,a,clearFailure),"lost run ACK");check(acked.running.isEmpty()&&clearFailure.ids.contains("a"),"lost run ACK cleans actual running plugin without rearming");
  acked.lostRun=false;acked.ignoreDelete=true;acked.data.put("a",new byte[]{1});fails(()->EspPluginLifecycle.remove(ackedPeer,"a",clearFailure),"non confirm");
  Store upgraded=new Store();upgraded.ids.add("retired_catalogue_id");State orphan=new State();Peer orphanPeer=new Peer(orphan,null);
  EspPluginLifecycle.reconcile(orphanPeer,definitions,upgraded);check(orphan.deletes==1&&orphan.data.size()==2&&orphan.runs==0,"removed ID no longer in catalogue still retries orphan cleanup even when absent from remote index");
  Store intents=new Store();State queue=new State();Peer queuePeer=new Peer(queue,null);
  EspPluginLifecycle.Ticket oldStart=EspPluginLifecycle.prepareStart(intents,"a");EspPluginLifecycle.Ticket newerStop=EspPluginLifecycle.prepareRemove(intents,"a");
  fails(()->EspPluginLifecycle.start(queuePeer,a,intents,oldStart),"remplac");check(queue.begins==0&&queue.runs==0&&intents.ids.contains("a"),"Stop before queued Start blocks all uploads and Run");
  EspPluginLifecycle.Ticket duringRun=EspPluginLifecycle.prepareStart(intents,"a");queue.onRun=()->EspPluginLifecycle.prepareRemove(intents,"a");
  fails(()->EspPluginLifecycle.start(queuePeer,a,intents,duringRun),"remplac");check(queue.data.isEmpty()&&queue.running.isEmpty()&&intents.ids.contains("a"),"newer Stop during Run ACK wins and old Start cleans up without clearing intent");
  queue.onRun=null;EspPluginLifecycle.Ticket oldStop=EspPluginLifecycle.prepareRemove(intents,"a"),newerStart=EspPluginLifecycle.prepareStart(intents,"a");int beforeDelete=queue.deletes;
  EspPluginLifecycle.remove(queuePeer,intents,oldStop);check(queue.deletes==beforeDelete,"old Stop does not delete or remark after newer Start");
  EspPluginLifecycle.start(queuePeer,a,intents,newerStart);check(queue.running.contains("a")&&!intents.ids.contains("a"),"newer queued Start succeeds after superseded Stop");
  EspPluginLifecycle.Removals wrapperA=wrapper(intents),wrapperB=wrapper(intents);
  EspPluginLifecycle.Ticket startA=EspPluginLifecycle.prepareStart(wrapperA,"a");queue.onRun=()->EspPluginLifecycle.prepareRemove(wrapperB,"b");
  EspPluginLifecycle.start(queuePeer,a,wrapperA,startA);check(intents.ids.contains("b")&&!intents.ids.contains("a"),"distinct wrappers: Start A ACK interleaved with Remove B never loses B intent");
  Store partial=new Store();State gone=new State();Peer gonePeer=new Peer(gone,null);gone.lostDelete=true;
  EspPluginLifecycle.Ticket partialStop=EspPluginLifecycle.prepareRemove(partial,"a");fails(()->EspPluginLifecycle.remove(gonePeer,partial,partialStop),"lost ACK");
  check(!EspPluginLifecycle.confirmed(partial,"a")&&gonePeer.forPlugin("a").info().size==0,"runtime absence never confirms failed filesystem removal");
  gone.lostDelete=false;EspPluginLifecycle.reconcile(gonePeer,Collections.singletonList(a),partial);check(EspPluginLifecycle.confirmed(partial,"a"),"reconcile delete ACK confirms current removal generation");
  EspPluginLifecycle.Ticket staleStop=EspPluginLifecycle.prepareRemove(partial,"a");EspPluginLifecycle.prepareRemove(partial,"a");EspPluginLifecycle.remove(gonePeer,partial,staleStop);check(!EspPluginLifecycle.confirmed(partial,"a"),"stale removal cannot confirm newer intent");
  EspPluginLifecycle.Ticket staleAck=EspPluginLifecycle.prepareRemove(partial,"a");gone.onDelete=()->EspPluginLifecycle.prepareRemove(wrapper(partial),"a");
  EspPluginLifecycle.remove(gonePeer,partial,staleAck);check(!EspPluginLifecycle.confirmed(partial,"a"),"old delete ACK arriving after newer Stop never confirms newer removal");
  gone.onDelete=null;partial.failConfirm=true;fails(()->EspPluginLifecycle.reconcile(gonePeer,Collections.singletonList(a),partial),"confirmation persistence");check(!EspPluginLifecycle.confirmed(partial,"a")&&gone.data.isEmpty(),"failed confirmation persistence stays pending despite absent runtime");
  partial.failConfirm=false;EspPluginLifecycle.reconcile(gonePeer,Collections.singletonList(a),partial);check(EspPluginLifecycle.confirmed(partial,"a"),"retry persists confirmation only after full ACK");
  Store installation=new Store();State receiveOnly=new State();receiveOnly.writable=false;Peer installPeer=new Peer(receiveOnly,null);
  EspPluginLifecycle.prepareRemove(installation,"a");
  EspPluginTransfer.Info installed=EspPluginLifecycle.install(installPeer,a,installation);
  check(installed.size==a.raw.length&&!installed.enabled&&receiveOnly.runs==0,"explicit install uploads in receive-only mode without Run");
  check(!installation.ids.contains("a"),"verified install clears removal intent durably");
  EspPluginLifecycle.reconcile(installPeer,Collections.singletonList(a),installation);check(receiveOnly.runs==0&&receiveOnly.data.containsKey("a"),"reconnect keeps explicitly installed plugin stopped");
  EspPluginLifecycle.remove(installPeer,"a",installation);EspPluginLifecycle.reconcile(installPeer,Collections.singletonList(a),installation);check(!receiveOnly.data.containsKey("a"),"Stop still removes after manual installation");
  EspPluginLifecycle.Ticket queuedInstall=EspPluginLifecycle.prepareInstall(installation,"a");EspPluginLifecycle.prepareRemove(installation,"a");int uploadsBefore=receiveOnly.begins;
  fails(()->EspPluginLifecycle.install(installPeer,a,installation,queuedInstall),"remplac");check(receiveOnly.begins==uploadsBefore&&receiveOnly.runs==0,"new Stop cancels queued install before upload");
  EspPluginLifecycle.Ticket activeInstall=EspPluginLifecycle.prepareInstall(installation,"a");receiveOnly.onCommit=()->EspPluginLifecycle.prepareRemove(installation,"a");
  fails(()->EspPluginLifecycle.install(installPeer,a,installation,activeInstall),"remplac");check(receiveOnly.data.isEmpty()&&installation.ids.contains("a")&&receiveOnly.runs==0,"Stop during install ACK cleans uploaded resource and stays off");
  receiveOnly.onCommit=null;Store installPersistFailure=new Store();installPersistFailure.failOn=2;
  fails(()->EspPluginLifecycle.install(installPeer,a,installPersistFailure),"persistence");check(receiveOnly.data.isEmpty()&&installPersistFailure.ids.contains("a")&&receiveOnly.runs==0,"failed install confirmation cleans file and never runs");
  installPersistFailure.failOn=0;receiveOnly.failUpload=true;fails(()->EspPluginLifecycle.install(installPeer,a,installPersistFailure),"upload failed");check(receiveOnly.data.isEmpty()&&receiveOnly.runs==0,"failed upload never enables execution");receiveOnly.failUpload=false;
  EspPluginLifecycle.Ticket installOnly=EspPluginLifecycle.prepareInstall(installation,"a");
  fails(()->EspPluginLifecycle.start(installPeer,a,installation,installOnly),"Identifiant");fails(()->EspPluginLifecycle.remove(installPeer,installation,installOnly),"Identifiant");
  check(receiveOnly.runs==0,"install ticket cannot be consumed as Run or Remove");
  System.out.println("PASS "+checks+" plugin lifecycle checks");
 }
}
