package com.fensoft.c4;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Authenticated dashboard transport. Never changes dashboard preferences. Call off the UI thread. */
final class DashboardCloudClient {
    private static final int LIST_LIMIT=256*1024,WIRE_LIMIT=64*1024*1024+64*1024;
    private final String base,token,device;
    private final Opener opener;
    interface Opener { HttpsURLConnection open(URL url)throws IOException; }
    static boolean configured(Context context){Map<String,?> p=context.getSharedPreferences("sync",0).getAll();return !preference(p,"url").trim().isEmpty()&&!preference(p,"token").trim().isEmpty();}
    DashboardCloudClient(Context context)throws IOException{this(configuration(context));}
    private DashboardCloudClient(String[] p)throws IOException{this(p[0],p[1],p[2],url->(HttpsURLConnection)url.openConnection());}
    DashboardCloudClient(String server,String token,String device,Opener opener)throws IOException{
        try{base=SyncAddress.endpoint(server,"dashboard-backups");}catch(RuntimeException e){throw new IOException("Configurez l'adresse HTTPS Home Assistant dans Synchronisation.");}
        require(token!=null&&!token.trim().isEmpty()&&token.length()<=8192&&!control(token),"Appairage absent ou invalide : reconnectez Home Assistant dans Synchronisation.");
        require(device!=null&&!device.trim().isEmpty()&&device.length()<=128&&!control(device),"Identifiant de synchronisation invalide : reconnectez Home Assistant.");
        require(opener!=null,"Transport HTTPS indisponible.");this.token=token;this.device=device;this.opener=opener;
    }
    private static String preference(Map<String,?> p,String key){Object value=p.get(key);return value instanceof String?(String)value:"";}
    private static String[] configuration(Context c)throws IOException{
        synchronized(DashboardCloudClient.class){SharedPreferences p=c.getSharedPreferences("sync",0);Map<String,?> all=p.getAll();String server=preference(all,"url"),token=preference(all,"token"),device=preference(all,"device");
            require(!server.trim().isEmpty()&&!token.trim().isEmpty(),"Configurez et appairez Home Assistant dans Synchronisation.");
            try{SyncAddress.endpoint(server,"dashboard-backups");}catch(RuntimeException e){throw new IOException("Configurez une adresse HTTPS Home Assistant valide.");}
            if(device.isEmpty()){device=UUID.randomUUID().toString();require(p.edit().putString("device",device).commit(),"Impossible d'enregistrer l'identifiant de synchronisation. Réessayez.");}return new String[]{server,token,device};}
    }
    JSONObject upload(String id,String name,DashboardBackup.Document doc)throws IOException{
        uuid(id);require(name!=null&&!name.trim().isEmpty()&&name.length()<=80&&!control(name),"Nom de sauvegarde invalide (1 à 80 caractères).");require(doc!=null,"Sauvegarde absente.");
        String encoded=doc.encode();require(encoded.getBytes(StandardCharsets.UTF_8).length<=DashboardBackup.MAX_BYTES,"Sauvegarde limitée à 32 Mio.");
        try{DashboardBackup.parse(encoded);}catch(IllegalArgumentException e){throw new IOException("Sauvegarde invalide : exportez à nouveau le tableau de bord.");}
        String digest=sha256(encoded);
        try{JSONObject body=new JSONObject().put("id",id).put("device_id",device).put("name",name).put("document",encoded).put("sha256",digest);
            JSONObject ack=request("POST",base,body.toString().getBytes(StandardCharsets.UTF_8),16384);
            require(id.equals(string(ack,"id"))&&digest.equals(string(ack,"sha256"))&&ack.opt("created") instanceof Boolean,"Confirmation serveur invalide : sauvegarde non confirmée. Réessayez.");return ack;
        }catch(JSONException e){throw invalid();}
    }
    JSONArray list()throws IOException{
        JSONObject response=request("GET",base+query(),null,LIST_LIMIT);Object raw=response.opt("items");require(raw instanceof JSONArray,"Liste cloud invalide. Mettez à jour l'intégration Home Assistant.");JSONArray items=(JSONArray)raw;require(items.length()<=100,"Liste cloud trop volumineuse.");Set<String> ids=new HashSet<>();
        for(int i=0;i<items.length();i++){Object item=items.opt(i);require(item instanceof JSONObject,"Liste cloud invalide.");JSONObject entry=(JSONObject)item;metadata(entry);require(ids.add(string(entry,"id")),"Liste cloud avec identifiants en double.");Object size=entry.opt("size");require(size instanceof Number&&((Number)size).doubleValue()==((Number)size).longValue()&&((Number)size).longValue()>=0&&((Number)size).longValue()<=DashboardBackup.MAX_BYTES,"Taille de sauvegarde cloud invalide.");Object sections=entry.opt("sections");require(sections instanceof JSONArray,"Sections cloud absentes.");JSONArray a=(JSONArray)sections;require(a.length()>=1&&a.length()<=3,"Sections cloud invalides.");Set<String> seen=new HashSet<>();for(int n=0;n<a.length();n++){Object s=a.opt(n);require(s instanceof String&&(s.equals("pages")||s.equals("overlays")||s.equals("favorites"))&&seen.add((String)s),"Sections cloud invalides.");}}
        return items;
    }
    DashboardBackup.Document download(String id)throws IOException{
        uuid(id);JSONObject result=request("GET",base+"/"+id+query(),null,WIRE_LIMIT);metadata(result);require(id.equals(string(result,"id")),"Identifiant de sauvegarde cloud différent.");String encoded=string(result,"document");require(encoded.getBytes(StandardCharsets.UTF_8).length<=DashboardBackup.MAX_BYTES,"Sauvegarde cloud limitée à 32 Mio.");require(sha256(encoded).equals(string(result,"sha256")),"Intégrité de la sauvegarde cloud incorrecte. Téléchargez-la à nouveau.");
        try{return DashboardBackup.parse(encoded);}catch(IllegalArgumentException e){throw new IOException("Document cloud invalide : aucune restauration effectuée.");}
    }
    private String query()throws IOException{return "?device_id="+URLEncoder.encode(device,"UTF-8");}
    private void metadata(JSONObject o)throws IOException{
        uuid(string(o,"id"));require(device.equals(string(o,"device_id")),"Sauvegarde cloud liée à un autre appareil.");String name=string(o,"name");require(!name.trim().isEmpty()&&name.length()<=80&&!control(name),"Nom cloud invalide.");require(string(o,"sha256").matches("[0-9a-f]{64}"),"Empreinte cloud invalide.");String created=string(o,"created_at");require(created.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,6})?(?:Z|\\+00:00)"),"Date cloud invalide.");
        // Validate calendar fields independently of the optional fractional seconds.
        SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.US);date.setLenient(false);date.setTimeZone(TimeZone.getTimeZone("UTC"));try{date.parse(created.substring(0,19));}catch(java.text.ParseException e){throw new IOException("Date cloud invalide.");}
    }
    private JSONObject request(String method,String address,byte[] payload,int limit)throws IOException{
        require(payload==null||payload.length<=WIRE_LIMIT,"Requête cloud trop volumineuse.");HttpsURLConnection connection=null;
        try{
            connection=opener.open(new URL(address));require(connection!=null&&"https".equalsIgnoreCase(connection.getURL().getProtocol()),"Connexion HTTPS requise.");connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(10000);connection.setReadTimeout(15000);connection.setUseCaches(false);connection.setRequestMethod(method);connection.setRequestProperty("Authorization","Bearer "+token);connection.setRequestProperty("Accept","application/json");connection.setRequestProperty("Cache-Control","no-store");
            if(payload!=null){connection.setRequestProperty("Content-Type","application/json; charset=utf-8");connection.setFixedLengthStreamingMode(payload.length);connection.setDoOutput(true);try(OutputStream out=connection.getOutputStream()){out.write(payload);}}
            int status=connection.getResponseCode();if(status==401||status==403)throw new IOException("Appairage Home Assistant refusé ("+status+"). Reconnectez le compte dans Synchronisation.");if(status==404)throw new IOException("Sauvegardes cloud indisponibles (404). Mettez à jour l'intégration Home Assistant ou vérifiez la sauvegarde.");if(status>=300&&status<400)throw new IOException("Redirection HTTPS refusée. Configurez l'adresse Home Assistant définitive.");require(status==200||(method.equals("POST")&&status==201),"Home Assistant a refusé la sauvegarde (HTTP "+status+"). Réessayez.");
            require(connection.getContentLength()<=limit,"Réponse cloud trop volumineuse.");ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream input=connection.getInputStream()){byte[] buffer=new byte[8192];int count;while((count=input.read(buffer))!=-1){require(bytes.size()+count<=limit,"Réponse cloud trop volumineuse.");bytes.write(buffer,0,count);}}
            String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();JSONTokener json=new JSONTokener(text);Object value=json.nextValue();require(value instanceof JSONObject&&json.nextClean()==0,"Réponse JSON cloud invalide.");return (JSONObject)value;
        }catch(JSONException|CharacterCodingException e){throw invalid();}catch(IOException e){
            // Do not surface platform exception text: it can contain authenticated URLs or headers.
            if(e.getMessage()!=null&&(e.getMessage().startsWith("Appairage Home")||e.getMessage().startsWith("Sauvegardes cloud")||e.getMessage().startsWith("Redirection HTTPS")||e.getMessage().startsWith("Home Assistant a")||e.getMessage().startsWith("Réponse")||e.getMessage().startsWith("Connexion HTTPS")))throw e;
            throw new IOException("Connexion cloud impossible. Vérifiez le réseau, l'adresse HTTPS et le certificat Home Assistant, puis réessayez.");
        }finally{if(connection!=null)connection.disconnect();}
    }
    private static String string(JSONObject o,String key)throws IOException{Object value=o.opt(key);require(value instanceof String,"Réponse cloud invalide : champ "+key+" absent ou incorrect.");return (String)value;}
    private static void uuid(String id)throws IOException{require(id!=null&&id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"),"Identifiant de sauvegarde cloud invalide.");}
    private static boolean control(String value){for(int i=0;i<value.length();i++)if(Character.isISOControl(value.charAt(i)))return true;return false;}
    private static String sha256(String text)throws IOException{try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));StringBuilder result=new StringBuilder();for(byte b:bytes)result.append(String.format(Locale.US,"%02x",b&255));return result.toString();}catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 indisponible.");}}
    private static IOException invalid(){return new IOException("Réponse JSON cloud invalide. Mettez à jour l'intégration Home Assistant puis réessayez.");}
    private static void require(boolean valid,String message)throws IOException{if(!valid)throw new IOException(message);}
}
