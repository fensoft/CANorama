package com.fensoft.c4;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Fake only the socket/storage boundaries; never opens GPS or a network socket. */
public final class FavoriteAddressesTest {
    static int checks;
    static final String DEVICE="car / one", ID="97e85a02-cefd-4f4e-9bed-17e5f44374d1";
    interface Action {void run()throws Exception;}
    static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    static void rejects(Action a)throws Exception{try{a.run();}catch(IOException expected){checks++;return;}throw new AssertionError("Expected rejection");}
    static JSONObject item()throws Exception{return new JSONObject().put("id",ID).put("name","Garage").put("address","12 rue du Test, Lyon").put("enabled",true).put("updated_at","2026-12-09T12:00:00Z");}
    static String response(JSONArray items)throws Exception{return new JSONObject().put("device_id",DEVICE).put("revision",2).put("items",items).toString();}
    static final class Connection extends HttpsURLConnection {
        int status=200;byte[] response;boolean disconnected,fail;String requested;ByteArrayOutputStream body=new ByteArrayOutputStream();
        Connection()throws Exception{super(new URL("https://ha.example"));response=FavoriteAddressesTest.response(new JSONArray().put(item())).getBytes(StandardCharsets.UTF_8);}
        public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}public void connect(){}
        public String getCipherSuite(){return "TLS_TEST";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode()throws IOException{if(fail)throw new IOException("secret bearer transport address");return status;}
        public InputStream getInputStream(){return new ByteArrayInputStream(response);}
        public OutputStream getOutputStream(){return body;}
    }
    static final class Memory implements FavoriteAddressesCache.Storage {
        String scope="",document="";long fetched;
        public String scope(){return scope;}public String document(){return document;}public long fetchedAt(){return fetched;}
        public boolean write(String s,String d,long t){scope=s;document=d;fetched=t;return true;}
    }
    public static void main(String[] args)throws Exception{
        Connection c=new Connection();FavoriteAddressesClient client=new FavoriteAddressesClient("https://HA.EXAMPLE:443/base/","secret",DEVICE,url->{c.requested=url.toString();return c;});
        FavoriteAddressesClient.Snapshot data=client.download();
        check(data.items.size()==1&&data.favorites().get("Garage").startsWith("12"),"validated enabled items");
        check(c.requested.equals("https://ha.example/base/api/c4_vts/favorite-addresses?device_id=car+%2F+one"),"normalized HTTPS/device query");
        check("Bearer secret".equals(c.getRequestProperty("Authorization"))&&!c.getInstanceFollowRedirects()&&!c.getUseCaches()&&c.disconnected,"authenticated no redirect/cache and disconnected");
        check(c.getRequestMethod().equals("GET"),"read only");
        for(int status:new int[]{301,302,307,401,403,404,500}){c.status=status;rejects(client::download);}c.status=200;
        for(Object revision:new Object[]{-1,1.5,"2",true})rejects(()->FavoriteAddressesClient.parse(new JSONObject(response(new JSONArray())).put("revision",revision).toString(),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(new JSONObject(response(new JSONArray())).put("device_id","other").toString(),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item()).put(item())),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item()).put(item().put("id","97e85a02-cefd-4f4e-9bed-17e5f44374d2").put("name","Garáge"))),DEVICE));
        for(String bad:new String[]{"https://waze.com/ul?q=secret","intent:foo","geo:1,2","www.example.org/x","12 rue\nTest",""})rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("address",bad))),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("enabled","true"))),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("id","not-uuid"))),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("updated_at","2026-02-31T12:00:00Z"))),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray())+"{}",DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray())+"\u0000{}",DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray()).replace("\"device_id\"","'device_id'"),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray()).replace("\"revision\":2","\"revision\":02"),DEVICE));
        rejects(()->FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("address","example.org/path"))),DEVICE));
        JSONArray tooMany=new JSONArray();for(int i=0;i<201;i++)tooMany.put(item());rejects(()->FavoriteAddressesClient.parse(response(tooMany),DEVICE));
        c.response=new byte[]{(byte)0xc3,0x28};rejects(client::download);
        c.response=new byte[FavoriteAddressesClient.MAX_BYTES+1];rejects(client::download);
        c.fail=true;try{client.download();throw new AssertionError();}catch(IOException error){check(!error.getMessage().contains("secret"),"transport errors sanitized");}c.fail=false;
        Memory storage=new Memory();String[] current={client.scope};FavoriteAddressesCache cache=new FavoriteAddressesCache(storage,()->current[0]);
        check(cache.store(client.scope,data,100),"cache installed atomically");check(cache.load(client.scope,DEVICE)!=null,"same account reads cache");
        c.status=403;rejects(client::download);check(cache.load(client.scope,DEVICE).snapshot.items.size()==1,"auth failure retains cache");
        FavoriteAddressesClient.Snapshot empty=FavoriteAddressesClient.parse(response(new JSONArray()),DEVICE);check(cache.store(client.scope,empty,101)&&cache.load(client.scope,DEVICE).snapshot.items.isEmpty(),"confirmed empty replaces old items");
        current[0]="new account";check(!cache.store(client.scope,data,102),"inflight old account cannot publish");check(cache.load("new account",DEVICE)==null,"new account never sees old list");
        current[0]=client.scope;check(cache.load(client.scope,DEVICE)==null,"old cache invalidated after account change");
        check(!client.scope.equals(new FavoriteAddressesClient("https://ha.example/base","changed",DEVICE,url->c).scope),"token hash scopes cache");
        check(!client.scope.equals(new FavoriteAddressesClient("https://ha.example/base","secret","other",url->c).scope),"device scopes cache");
        check(!client.scope.equals(new FavoriteAddressesClient("https://other.example/base","secret",DEVICE,url->c).scope),"server scopes cache");
        check(FavoriteAddressesClient.parse(response(new JSONArray().put(item().put("enabled",false))),DEVICE).favorites().isEmpty(),"disabled items never voice targets");
        String extra=new JSONObject(response(new JSONArray().put(item()))).put("unrelated_private_field","not needed").toString();
        check(!FavoriteAddressesClient.parse(extra,DEVICE).document.contains("unrelated_private_field"),"cache retains only validated contract fields");
        storage.scope=client.scope;storage.document=data.document;storage.fetched=100;
        check(cache.load("stale scope",DEVICE)==null&&storage.document.equals(data.document),"stale reader cannot clear current account cache");
        String previous=storage.document;
        FavoriteAddressesClient.Snapshot older=FavoriteAddressesClient.parse(new JSONObject(response(new JSONArray())).put("revision",1).toString(),DEVICE);
        check(cache.store(client.scope,older,103)&&storage.document.equals(previous),"late older revision cannot replace current cache");
        rejects(()->new FavoriteAddressesClient("http://ha.example","secret",DEVICE,url->c));
        final String[] queueData={""};String[] queueScope={client.scope};
        FavoriteAddressesOutbox.Storage queueStorage=new FavoriteAddressesOutbox.Storage(){public String read(String s){return queueData[0];}public boolean write(String s,String value){queueData[0]=value;return true;}};
        FavoriteAddressesOutbox queue=new FavoriteAddressesOutbox(queueStorage,()->queueScope[0]);
        FavoriteAddressesOutbox.Operation add=FavoriteAddressesOutbox.Operation.create(DEVICE,"add",ID,"Atelier","20 rue du Test",true);
        queue.enqueue(client.scope,DEVICE,add);String exact=queue.head(client.scope,DEVICE).payload;
        queue=new FavoriteAddressesOutbox(queueStorage,()->queueScope[0]);
        check(queue.head(client.scope,DEVICE).payload.equals(exact),"restart keeps exact operation UUID/body");
        FavoriteAddressesOutbox.Operation edit=FavoriteAddressesOutbox.Operation.create(DEVICE,"edit",ID,"Atelier modifié","21 rue du Test",false);
        queue.enqueue(client.scope,DEVICE,edit);
        check(queue.count(client.scope,DEVICE)==2&&queue.head(client.scope,DEVICE).payload.equals(exact),"FIFO appends never rewrite in-flight head");
        check(queue.overlay(client.scope,DEVICE,data).get(0).name.equals("Atelier modifié")&&!queue.overlay(client.scope,DEVICE,data).get(0).enabled,"pending FIFO overlay includes disabled edits");
        c.status=200;c.response=new JSONObject().put("operation_id","wrong").put("snapshot",new JSONObject(data.document)).toString().getBytes(StandardCharsets.UTF_8);
        rejects(()->client.apply(add));check(queue.count(client.scope,DEVICE)==2,"malformed ACK retains queue");
        for(int code:new int[]{401,403,409,500,307}){c.status=code;rejects(()->client.apply(add));check(queue.head(client.scope,DEVICE).payload.equals(exact),"failed ACK leaves exact retry head");}
        c.status=200;c.response=new JSONObject().put("operation_id",add.operationId).put("snapshot",new JSONObject(data.document)).toString().getBytes(StandardCharsets.UTF_8);c.body.reset();
        check(client.apply(add).revision==2&&c.requested.endsWith("/favorite-addresses/sync"),"validated sync acknowledgment snapshot");
        check(c.body.toString("UTF-8").equals(exact)&&c.getRequestMethod().equals("POST"),"retry sends exact persisted payload");
        check(!queue.acknowledge(client.scope,DEVICE,edit),"out-of-order ACK cannot remove head");
        check(queue.acknowledge(client.scope,DEVICE,add)&&queue.count(client.scope,DEVICE)==1,"only matching head dequeues");
        FavoriteAddressesOutbox.Operation remove=FavoriteAddressesOutbox.Operation.create(DEVICE,"remove",ID,null,null,false);queue.enqueue(client.scope,DEVICE,remove);
        check(new JSONObject(remove.payload).isNull("value")&&queue.overlay(client.scope,DEVICE,data).isEmpty(),"remove serialized null and pending overlay removes row");
        queueScope[0]="other account";check(!queue.acknowledge(client.scope,DEVICE,edit)&&queueData[0].contains(edit.operationId),"account switch never acknowledges or discards old queue");
        queueScope[0]=client.scope;queue.discard(client.scope,DEVICE);check(queue.count(client.scope,DEVICE)==0,"explicit queue discard persisted");
        for(String bad:new String[]{"//evil.example/path","12 rue du Test //evil.example"})rejects(()->FavoriteAddressesOutbox.Operation.create(DEVICE,"add",ID,"Atelier",bad,true));
        System.out.println("PASS "+checks+" favorite address transport/validation/cache checks");
    }
}
