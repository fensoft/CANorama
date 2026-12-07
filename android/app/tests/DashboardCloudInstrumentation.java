package com.fensoft.c4.cloudbackuptest;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.*;
import java.lang.reflect.*;
import java.net.URL;
import java.security.cert.Certificate;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Fake only the HTTPS socket boundary; exercise production validation and wire encoding. */
public final class DashboardCloudInstrumentation extends Instrumentation {
    static final String ID="97e85a02-cefd-4f4e-9bed-17e5f44374d1", DEVICE="car / one";
    Class<?> client,document,opener,backup;
    static final class Connection extends HttpsURLConnection {
        int status=200;String response="{}",address;boolean disconnected,networkFailure;ByteArrayOutputStream body=new ByteArrayOutputStream();
        Connection()throws Exception{super(new URL("https://ha.example"));}
        public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}public void connect(){}
        public String getCipherSuite(){return "TLS_TEST";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode()throws IOException{if(networkFailure)throw new IOException("secret network detail");return status;}public InputStream getInputStream(){return new ByteArrayInputStream(response.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        public OutputStream getOutputStream(){return body;}
    }
    interface Action{void run()throws Exception;}
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void rejected(Action a)throws Exception{try{a.run();}catch(InvocationTargetException e){if(e.getCause() instanceof IOException)return;throw e;}throw new AssertionError("Expected IOException");}
    Object create(Connection c,String server,String token,String device)throws Exception{
        Object proxy=Proxy.newProxyInstance(opener.getClassLoader(),new Class<?>[]{opener},(p,m,a)->{c.address=a[0].toString();check(c.address.startsWith("https://ha.example/base/api/c4_vts/dashboard-backups"),"HTTPS base path");return c;});
        Constructor<?> ctor=client.getDeclaredConstructor(String.class,String.class,String.class,opener);ctor.setAccessible(true);return ctor.newInstance(server,token,device,proxy);
    }
    Object call(Object target,String name,Class<?>[] types,Object... args)throws Exception{Method m=target.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(target,args);}
    String hash(String text)throws Exception{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8"));StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(java.util.Locale.US,"%02x",b&255));return s.toString();}
    JSONObject metadata(String digest)throws Exception{return new JSONObject().put("id",ID).put("device_id",DEVICE).put("name","Cloud é").put("created_at","2026-12-06T12:00:00Z").put("sha256",digest).put("size",200).put("sections",new JSONArray("[\"overlays\"]"));}
    void tests()throws Exception{
        ClassLoader loader=getTargetContext().getClassLoader();client=loader.loadClass("com.fensoft.c4.DashboardCloudClient");backup=loader.loadClass("com.fensoft.c4.DashboardBackup");document=loader.loadClass("com.fensoft.c4.DashboardBackup$Document");opener=loader.loadClass("com.fensoft.c4.DashboardCloudClient$Opener");
        Method parse=backup.getDeclaredMethod("parse",String.class);parse.setAccessible(true);
        Object doc=parse.invoke(null,"{\"format\":\"CANorama.dashboard\",\"version\":2,\"columns\":8,\"rows\":5,\"widgets\":[],\"overlays\":[],\"sections\":[\"overlays\"]}");
        String encoded=(String)call(doc,"encode",new Class<?>[0]),digest=hash(encoded);
        Connection c=new Connection();Object transport=create(c,"https://ha.example/base","secret",DEVICE);
        c.response=new JSONObject().put("id",ID).put("sha256",digest).put("created",true).toString();
        call(transport,"upload",new Class<?>[]{String.class,String.class,document},ID,"Cloud é",doc);
        JSONObject sent=new JSONObject(c.body.toString("UTF-8"));check(sent.getString("document").equals(encoded)&&sent.getString("sha256").equals(digest),"Exact document string hash");check(sent.getString("device_id").equals(DEVICE)&&sent.getString("id").equals(ID),"Stable identifiers");
        check(c.getRequestProperty("Authorization").equals("Bearer secret")&&!c.getInstanceFollowRedirects()&&!c.getUseCaches()&&c.disconnected,"Authenticated noncached no-redirect connection closed");check(c.getRequestMethod().equals("POST"),"POST upload");
        for(String bad:new String[]{"{}",new JSONObject().put("id",ID).put("sha256",digest).put("created","true").toString(),new JSONObject().put("id",ID).put("sha256",new String(new char[64]).replace('\0','0')).put("created",true).toString()}){c.response=bad;rejected(()->call(transport,"upload",new Class<?>[]{String.class,String.class,document},ID,"Cloud",doc));}
        c.response=new JSONObject().put("items",new JSONArray().put(metadata(digest))).toString();check(((JSONArray)call(transport,"list",new Class<?>[0])).length()==1,"Validated list");check(c.address.equals("https://ha.example/base/api/c4_vts/dashboard-backups?device_id=car+%2F+one")&&c.getRequestMethod().equals("GET"),"Device query encoded, no credentials in URL");
        c.response=new JSONObject().put("items",new JSONArray().put(metadata(digest).put("sections",new JSONArray("[\"pages\",\"overlays\",\"favorites\"]")))).toString();check(((JSONArray)call(transport,"list",new Class<?>[0])).length()==1,"Cloud lists all three backup sections");
        c.response=new JSONObject().put("items",new JSONArray().put(metadata(digest)).put(metadata(digest))).toString();rejected(()->call(transport,"list",new Class<?>[0]));
        c.response=new JSONObject().put("items",new JSONArray().put(metadata(digest).put("size",2097153))).toString();rejected(()->call(transport,"list",new Class<?>[0]));
        c.response=new JSONObject().put("items",new JSONArray().put(metadata(digest).put("sections",new JSONArray("[\"unknown\"]")))).toString();rejected(()->call(transport,"list",new Class<?>[0]));
        JSONObject foreign=metadata(digest).put("device_id","other");c.response=new JSONObject().put("items",new JSONArray().put(foreign)).toString();rejected(()->call(transport,"list",new Class<?>[0]));
        c.response=metadata(digest).put("document",encoded).toString();Object downloaded=call(transport,"download",new Class<?>[]{String.class},ID);check(call(downloaded,"encode",new Class<?>[0]).equals(encoded),"Partial backup round trip");
        c.response=metadata(digest).put("document",encoded+" ").toString();rejected(()->call(transport,"download",new Class<?>[]{String.class},ID));
        c.response=metadata(hash("{}")).put("document","{}").toString();rejected(()->call(transport,"download",new Class<?>[]{String.class},ID));
        c.response=metadata(digest).put("document",encoded).put("device_id","other").toString();rejected(()->call(transport,"download",new Class<?>[]{String.class},ID));
        c.response=metadata(digest).put("document",encoded).put("id","97e85a02-cefd-4f4e-9bed-17e5f44374d2").toString();rejected(()->call(transport,"download",new Class<?>[]{String.class},ID));
        rejected(()->call(transport,"download",new Class<?>[]{String.class},"../escape"));
        for(int status:new int[]{301,302,307,401,403,404,500}){c.status=status;rejected(()->call(transport,"list",new Class<?>[0]));}c.status=200;
        c.response=new String(new char[256*1024+1]).replace('\0',' ');rejected(()->call(transport,"list",new Class<?>[0]));
        c.networkFailure=true;c.disconnected=false;rejected(()->call(transport,"list",new Class<?>[0]));check(c.disconnected,"Network error disconnects socket");
        rejected(()->create(new Connection(),"http://ha.example","secret",DEVICE));rejected(()->create(new Connection(),"https://ha.example/base","",DEVICE));rejected(()->create(new Connection(),"https://ha.example/base","secret",""));
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{tests();result.putString("stream","PASS dashboard cloud transport\n");finish(-1,result);}catch(Throwable e){result.putString("stream",android.util.Log.getStackTraceString(e));finish(0,result);}}
}
