package com.fensoft.c4;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.security.SecureRandom;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Small bounded HTTPS client; candidate tokens never enter persistent storage here. */
final class SyncPairing {
    static final class Pending {
        final String server,device,token;
        final JSONObject info;
        final long deadline;
        volatile boolean submitted;
        Pending(String server,String device,JSONObject info,long now){this.server=server;this.device=device;this.info=info;this.token=newToken();this.deadline=now+600000;}
    }
    private static Pending retained;
    static synchronized Pending pending(){return retained;}
    static synchronized Pending begin(String server,String device,JSONObject info,long now){
        if(retained!=null)throw new IllegalStateException("Une demande est déjà en attente");
        retained=new Pending(server,device,info,now);return retained;
    }
    static synchronized void clear(Pending request){if(retained==request)retained=null;}
    static boolean retryable(int status){return status==408||status==429||status>=500;}
    static final class Failure extends IOException {
        final int status;
        Failure(int status,String message){super(message);this.status=status;}
    }
    static String newToken(){
        byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);
        StringBuilder out=new StringBuilder(64);char[] hex="0123456789abcdef".toCharArray();
        for(byte b:bytes){out.append(hex[(b&255)>>>4]);out.append(hex[b&15]);}return out.toString();
    }
    static String validate(JSONObject response,String device)throws IOException {
        Object id=response.opt("id"),state=response.opt("status");
        if(!(id instanceof String)||((String)id).isEmpty()||((String)id).length()>128||!(state instanceof String))throw new IOException("Accusé d’appairage invalide");
        String status=(String)state;
        if(!status.equals("pending")&&!status.equals("accepted")&&!status.equals("rejected"))throw new IOException("État d’appairage inconnu");
        if(status.equals("accepted")){
            JSONObject account=response.optJSONObject("account");
            if(account==null||!device.equals(account.optString("device_id")))throw new IOException("Appareil accepté incohérent");
        }
        return status;
    }
    static JSONObject send(String server,String token,JSONObject info,boolean submit)throws Exception {
        HttpsURLConnection connection=(HttpsURLConnection)new URL(SyncAddress.endpoint(server,submit?"pairing/requests":"pairing/status")).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(8000);connection.setReadTimeout(8000);
            connection.setRequestMethod("POST");connection.setRequestProperty("Authorization","Bearer "+token);
            connection.setRequestProperty("Content-Type","application/json");connection.setRequestProperty("Cache-Control","no-store");connection.setDoOutput(true);
            byte[] body=(submit?info.toString():"{}").getBytes("UTF-8");connection.setFixedLengthStreamingMode(body.length);
            try(OutputStream output=connection.getOutputStream()){output.write(body);}
            int status=connection.getResponseCode();
            if(status!=200&&status!=201)throw new Failure(status,status==404?"Demande oubliée ou appairage indisponible : vérifiez la mise à jour HA, puis réessayez.":"Appairage indisponible (HTTP "+status+")");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream input=connection.getInputStream()){
                byte[] buffer=new byte[2048];int count;
                while((count=input.read(buffer))!=-1){if(bytes.size()+count>16384)throw new IOException("Réponse d’appairage trop volumineuse");bytes.write(buffer,0,count);}
            }
            return new JSONObject(bytes.toString("UTF-8"));
        } finally {connection.disconnect();}
    }
}
