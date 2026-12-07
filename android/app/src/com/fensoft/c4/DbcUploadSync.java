package com.fensoft.c4;

import android.content.*;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Uses the same HTTPS receiver and token as trip/capture synchronization. */
public final class DbcUploadSync {
    public static volatile String status="DBC backend : en attente de synchronisation";
    static volatile boolean failed;
    private DbcUploadSync(){}
    public static void queued(Context context){setStatus(context,"DBC backend : en attente d’envoi");}
    public static void configurationMissing(Context context){setStatus(context,"DBC backend : configurez la synchronisation HTTPS");}
    public static void request(Context context){
        try {Intent intent=new Intent(context,SimulationService.class).setAction(SimulationService.ACTION_SYNC_CAPTURES);if(android.os.Build.VERSION.SDK_INT>=26)context.startForegroundService(intent);else context.startService(intent);}
        catch(RuntimeException e){android.util.Log.w("C4","DBC enregistrée, envoi différé",e);}
    }
    public static void sendPending(Context context,String tripsEndpoint,String token,String device){
        failed=false;
        try(DbcUploadStore store=new DbcUploadStore(context)){
            String endpoint=DbcUploadStore.endpoint(tripsEndpoint);
            JSONObject payload;
            while((payload=store.pending(endpoint,device))!=null){
                setStatus(context,"DBC backend : envoi en cours…");
                byte[] bytes=payload.toString().getBytes("UTF-8");
                HttpsURLConnection connection=(HttpsURLConnection)new URL(endpoint).openConnection();
                try {
                    connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(8000);connection.setReadTimeout(8000);connection.setRequestMethod("POST");
                    connection.setRequestProperty("Authorization","Bearer "+token);connection.setRequestProperty("Content-Type","application/json");connection.setRequestProperty("Idempotency-Key",device+"-dbc-"+payload.getLong("id"));
                    connection.setFixedLengthStreamingMode(bytes.length);connection.setDoOutput(true);
                    try(OutputStream output=connection.getOutputStream()){output.write(bytes);}
                    int response=connection.getResponseCode();if(response!=200&&response!=201)throw new IOException("HTTP "+response);
                    ByteArrayOutputStream body=new ByteArrayOutputStream();
                    try(InputStream input=connection.getInputStream()){byte[] buffer=new byte[2048];int count;while((count=input.read(buffer))!=-1){if(body.size()+count>16384)throw new IOException("Réponse DBC trop volumineuse");body.write(buffer,0,count);}}
                    store.acknowledge(payload,new JSONObject(body.toString("UTF-8")),endpoint);
                }finally{connection.disconnect();}
            }
            setStatus(context,"DBC backend : références synchronisées");
        }catch(Exception e){failed=true;setStatus(context,"DBC backend : en attente · "+e.getMessage());android.util.Log.w("C4","Envoi DBC différé : "+e.getClass().getSimpleName());}
    }
    private static void setStatus(Context context,String next){if(!status.equals(next)){status=next;notifyUi(context);}}
    private static void notifyUi(Context context){VehicleDbc.getInstance(context).backendChanged();}
}
