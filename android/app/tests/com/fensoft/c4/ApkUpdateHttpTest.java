package com.fensoft.c4;

import java.io.*;
import java.net.*;
import java.util.*;

public final class ApkUpdateHttpTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
    interface Checked{void run()throws Exception;}
    static void rejects(Checked task)throws Exception{checks++;try{task.run();}catch(IOException expected){return;}throw new AssertionError("accepted unsafe HTTP");}
    static final class Response extends HttpURLConnection {
        final int status;final String location;boolean disconnected;boolean fail;
        Response(int status,String location)throws Exception{super(new URL(UpdatePolicy.METADATA_URL));this.status=status;this.location=location;}
        public int getResponseCode()throws IOException{if(fail)throw new IOException("offline");return status;}
        public String getHeaderField(String key){return "Location".equals(key)?location:null;}
        public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}public void connect(){}
    }
    public static void main(String[] args)throws Exception{
        Response redirect=new Response(302,"https://release-assets.githubusercontent.com/file?token=test"),ok=new Response(200,null);
        Queue<Response> queue=new ArrayDeque<>();queue.add(redirect);queue.add(ok);
        HttpURLConnection c=ApkUpdateHttp.connect(UpdatePolicy.METADATA_URL,url->queue.remove());
        check(c==ok&&redirect.disconnected);check(!c.getInstanceFollowRedirects());check(c.getConnectTimeout()==15000&&c.getReadTimeout()==20000);check("identity".equals(c.getRequestProperty("Accept-Encoding")));
        Response escape=new Response(302,"https://attacker.example/file");int[] opened={0};
        rejects(()->ApkUpdateHttp.connect(UpdatePolicy.METADATA_URL,url->{opened[0]++;return escape;}));check(opened[0]==1&&escape.disconnected);
        Response offline=new Response(200,null);offline.fail=true;rejects(()->ApkUpdateHttp.connect(UpdatePolicy.METADATA_URL,url->offline));check(offline.disconnected);
        Response missing=new Response(404,null);rejects(()->ApkUpdateHttp.connect(UpdatePolicy.METADATA_URL,url->missing));check(missing.disconnected);
        Response loop=new Response(302,UpdatePolicy.METADATA_URL);rejects(()->ApkUpdateHttp.connect(UpdatePolicy.METADATA_URL,url->loop));
        rejects(()->ApkUpdateHttp.connect("http://github.com/fensoft/CANorama/releases/file",url->{throw new AssertionError("opened forbidden URL");}));
        System.out.println("PASS ApkUpdateHttpTest ("+checks+" checks)");
    }
}
