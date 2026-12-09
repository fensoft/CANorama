package com.fensoft.c4;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.text.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** C4 paired-device transport. No navigation, credentials in URLs, or logging. */
final class FavoriteAddressesClient {
    static final int MAX_BYTES=1024*1024;
    interface Opener {HttpsURLConnection open(URL url)throws IOException;}
    final String scope,device;
    private final String endpoint,token;
    private final Opener opener;
    static final class Entry {
        final String id,name,address;final boolean enabled;
        Entry(String id,String name,String address,boolean enabled){this.id=id;this.name=name;this.address=address;this.enabled=enabled;}
    }
    static final class Snapshot {
        final String document,device;final long revision;final List<Entry> items;
        Snapshot(String document,String device,long revision,List<Entry> items){this.document=document;this.device=device;this.revision=revision;this.items=Collections.unmodifiableList(items);}
        Map<String,String> favorites(){Map<String,String> result=new LinkedHashMap<>();for(Entry item:items)if(item.enabled)result.put(item.name,item.address);return result;}
    }
    FavoriteAddressesClient(String server,String token,String device,Opener opener)throws IOException{
        try{
            URL url=new URL(SyncAddress.endpoint(server,"favorite-addresses"));int port=url.getPort()==443?-1:url.getPort();
            endpoint=new URL("https",url.getHost().toLowerCase(Locale.ROOT),port,url.getPath()).toExternalForm();
        }catch(RuntimeException|MalformedURLException error){throw new IOException("Configurez une adresse HTTPS Home Assistant valide dans Synchronisation.");}
        require(token!=null&&!token.trim().isEmpty()&&token.length()<=8192&&!control(token),"Appairage Home Assistant absent ou invalide. Reconnectez Synchronisation.");
        require(device!=null&&!device.trim().isEmpty()&&device.length()<=128&&!control(device),"Identifiant de synchronisation invalide.");
        require(opener!=null,"Transport HTTPS indisponible.");this.token=token;this.device=device;this.opener=opener;
        scope=hash(endpoint+"\n"+device+"\n"+hash(token));
    }
    Snapshot download()throws IOException{
        return parse(request("GET",endpoint+"?device_id="+URLEncoder.encode(device,"UTF-8"),null).toString(),device);
    }
    Snapshot apply(FavoriteAddressesOutbox.Operation operation)throws IOException{
        require(device.equals(operation.device),"Modification liée à un autre appareil.");
        JSONObject ack=request("POST",endpoint+"/sync",operation.payload.getBytes(StandardCharsets.UTF_8));
        require(operation.operationId.equals(string(ack,"operation_id")),"Accusé de réception invalide. Modification conservée pour réessai.");
        Object snapshot=ack.opt("snapshot");require(snapshot instanceof JSONObject,"Accusé de réception sans liste valide. Modification conservée.");
        return parse(snapshot.toString(),device);
    }
    private JSONObject request(String method,String address,byte[] payload)throws IOException{
        HttpsURLConnection connection=null;
        try{
            connection=opener.open(new URL(address));
            require(connection!=null&&"https".equalsIgnoreCase(connection.getURL().getProtocol()),"Connexion HTTPS requise.");
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(10000);connection.setReadTimeout(15000);connection.setUseCaches(false);connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization","Bearer "+token);connection.setRequestProperty("Accept","application/json");connection.setRequestProperty("Cache-Control","no-store");
            if(payload!=null){require(payload.length<=16384,"Modification trop volumineuse.");connection.setRequestProperty("Content-Type","application/json; charset=utf-8");connection.setFixedLengthStreamingMode(payload.length);connection.setDoOutput(true);try(OutputStream output=connection.getOutputStream()){output.write(payload);}}
            int status=connection.getResponseCode();
            if(status==401||status==403)throw new SafeError("Appairage Home Assistant refusé ("+status+"). Reconnectez Synchronisation.");
            if(status==404)throw new SafeError("Adresses favorites indisponibles (404). Mettez à jour le panneau C4 Home Assistant.");
            if(status>=300&&status<400)throw new SafeError("Redirection HTTPS refusée. Configurez l'adresse Home Assistant définitive.");
            if(status==409)throw new SafeError("Conflit Home Assistant (nom déjà utilisé ou adresse supprimée). La file est conservée ; réessayez ou abandonnez explicitement les changements.");
            if(status!=200)throw new SafeError("Home Assistant indisponible (HTTP "+status+"). Réessayez.");
            require(connection.getContentLength()<=MAX_BYTES,"Réponse des favoris trop volumineuse.");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream input=connection.getInputStream()){
                byte[] buffer=new byte[8192];int count;while((count=input.read(buffer))!=-1){require(bytes.size()+count<=MAX_BYTES,"Réponse des favoris trop volumineuse.");bytes.write(buffer,0,count);}
            }
            String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
            Object value=json(text);require(value instanceof JSONObject,"Réponse JSON des favoris invalide.");return (JSONObject)value;
        }catch(SafeError error){throw error;}
        catch(IOException error){throw new IOException("Chargement des favoris impossible. Vérifiez le réseau, l'adresse HTTPS et le certificat Home Assistant.");}
        finally{if(connection!=null)connection.disconnect();}
    }
    static Object json(String text)throws IOException{
        require(text!=null&&text.getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES,"Réponse des favoris trop volumineuse.");new StrictJson(text).check();
        try{JSONTokener tokener=new JSONTokener(text);Object raw=tokener.nextValue();require(tokener.nextClean()==0,"Réponse JSON des favoris invalide.");return raw;}catch(JSONException error){throw new SafeError("Réponse JSON des favoris invalide.");}
    }
    static JSONObject value(String name,String address,boolean enabled)throws IOException{
        require(name!=null&&validText(name,80)&&!VoiceCommands.normalize(name).isEmpty(),"Nom requis, 80 caractères maximum.");
        require(address!=null&&validText(address,500)&&plainAddress(address),"Adresse requise, 500 caractères maximum, sans lien ni contrôle.");
        try{return new JSONObject().put("name",name).put("address",address).put("enabled",enabled);}catch(JSONException error){throw new SafeError("Adresse invalide.");}
    }
    static void uuid(String id)throws IOException{require(id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"),"Identifiant de modification invalide.");}
    static Snapshot parse(String text,String device)throws IOException{
        require(text!=null&&text.getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES,"Réponse des favoris trop volumineuse.");
        new StrictJson(text).check();
        try{
            JSONTokener tokener=new JSONTokener(text);Object raw=tokener.nextValue();require(raw instanceof JSONObject&&tokener.nextClean()==0,"Réponse JSON des favoris invalide.");JSONObject doc=(JSONObject)raw;
            require(device.equals(string(doc,"device_id")),"Liste de favoris liée à un autre appareil.");
            Object revision=doc.opt("revision");require((revision instanceof Integer||revision instanceof Long)&&((Number)revision).longValue()>=0,"Révision des favoris invalide.");
            Object list=doc.opt("items");require(list instanceof JSONArray&&((JSONArray)list).length()<=200,"Liste des favoris invalide (200 maximum).");
            List<Entry> items=new ArrayList<>();Set<String> ids=new HashSet<>(),names=new HashSet<>();JSONArray array=(JSONArray)list,clean=new JSONArray();
            for(int i=0;i<array.length();i++){
                Object value=array.opt(i);require(value instanceof JSONObject,"Favori invalide.");JSONObject item=(JSONObject)value;
                String id=string(item,"id"),name=string(item,"name"),address=string(item,"address"),updated=string(item,"updated_at");
                require(id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")&&ids.add(id),"Identifiant de favori invalide ou dupliqué.");
                require(validText(name,80)&&!VoiceCommands.normalize(name).isEmpty()&&names.add(VoiceCommands.normalize(name)),"Nom de favori invalide ou dupliqué.");
                require(validText(address,500)&&plainAddress(address),"Adresse de favori invalide : pas de lien ni de contrôle.");
                require(item.opt("enabled") instanceof Boolean,"Activation de favori invalide.");date(updated);
                items.add(new Entry(id,name,address,(Boolean)item.opt("enabled")));
                clean.put(new JSONObject().put("id",id).put("name",name).put("address",address).put("enabled",item.opt("enabled")).put("updated_at",updated));
            }
            String document=new JSONObject().put("device_id",device).put("revision",revision).put("items",clean).toString();
            require(document.getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES,"Cache des favoris trop volumineux.");
            return new Snapshot(document,device,((Number)revision).longValue(),items);
        }catch(JSONException error){throw new SafeError("Réponse JSON des favoris invalide.");}
    }
    private static void date(String value)throws IOException{
        require(value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,6})?(?:Z|\\+00:00)"),"Date de favori invalide.");
        SimpleDateFormat parser=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.US);parser.setLenient(false);parser.setTimeZone(TimeZone.getTimeZone("UTC"));
        try{parser.parse(value.substring(0,19));}catch(ParseException error){throw new SafeError("Date de favori invalide.");}
    }
    private static boolean validText(String value,int limit){return !value.trim().isEmpty()&&value.codePointCount(0,value.length())<=limit&&!control(value);}
    private static boolean plainAddress(String text){return !text.contains("//")&&!text.matches("(?is).*(?:[a-z][a-z0-9+.-]*:|www\\.|://).*")&&!text.matches("(?is).*(?:[a-z0-9-]+\\.)+[a-z]{2,63}/.*");}
    private static boolean control(String value){for(int i=0;i<value.length();){int cp=value.codePointAt(i);if(Character.isISOControl(cp)||Character.getType(cp)==Character.FORMAT||Character.getType(cp)==Character.SURROGATE||cp==0x2028||cp==0x2029)return true;i+=Character.charCount(cp);}return false;}
    private static String string(JSONObject object,String key)throws IOException{Object value=object.opt(key);require(value instanceof String,"Champ de favori invalide.");return (String)value;}
    private static String hash(String text)throws IOException{try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.US,"%02x",b&255));return out.toString();}catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 indisponible.");}}
    /** Android's JSONTokener accepts non-JSON syntax; preflight RFC JSON with bounded nesting. */
    private static final class StrictJson {
        final String text;int at;
        StrictJson(String text){this.text=text;}
        void check()throws IOException{value(0);space();require(at==text.length(),"Réponse JSON des favoris invalide.");}
        void space(){while(at<text.length()&&" \r\n\t".indexOf(text.charAt(at))>=0)at++;}
        boolean take(char c){space();if(at<text.length()&&text.charAt(at)==c){at++;return true;}return false;}
        void expect(char c)throws IOException{require(take(c),"Réponse JSON des favoris invalide.");}
        void value(int depth)throws IOException{
            require(depth<=16,"Réponse JSON des favoris trop imbriquée.");space();require(at<text.length(),"Réponse JSON des favoris incomplète.");char c=text.charAt(at);
            if(c=='{'){at++;if(take('}'))return;do{string();expect(':');value(depth+1);}while(take(','));expect('}');return;}
            if(c=='['){at++;if(take(']'))return;do{value(depth+1);}while(take(','));expect(']');return;}
            if(c=='"'){string();return;}
            for(String literal:new String[]{"true","false","null"})if(text.startsWith(literal,at)){at+=literal.length();return;}
            number();
        }
        void string()throws IOException{
            expect('"');while(at<text.length()){
                char c=text.charAt(at++);if(c=='"')return;require(c>=0x20,"Chaîne JSON des favoris invalide.");
                if(c=='\\'){require(at<text.length(),"Chaîne JSON des favoris incomplète.");char escape=text.charAt(at++);
                    if(escape=='u'){for(int n=0;n<4;n++){require(at<text.length()&&"0123456789abcdefABCDEF".indexOf(text.charAt(at++))>=0,"Échappement JSON invalide.");}}
                    else require("\"\\/bfnrt".indexOf(escape)>=0,"Échappement JSON invalide.");
                }
            }throw new SafeError("Chaîne JSON des favoris incomplète.");
        }
        void number()throws IOException{
            if(at<text.length()&&text.charAt(at)=='-')at++;
            require(at<text.length(),"Nombre JSON invalide.");
            if(text.charAt(at)=='0')at++;else{require(text.charAt(at)>='1'&&text.charAt(at)<='9',"Nombre JSON invalide.");digits();}
            if(at<text.length()&&text.charAt(at)=='.'){at++;requiredDigits();}
            if(at<text.length()&&(text.charAt(at)=='e'||text.charAt(at)=='E')){at++;if(at<text.length()&&(text.charAt(at)=='+'||text.charAt(at)=='-'))at++;requiredDigits();}
        }
        void digits(){while(at<text.length()&&text.charAt(at)>='0'&&text.charAt(at)<='9')at++;}
        void requiredDigits()throws IOException{int start=at;digits();require(at>start,"Nombre JSON invalide.");}
    }
    private static final class SafeError extends IOException {SafeError(String message){super(message);}}
    private static void require(boolean valid,String message)throws IOException{if(!valid)throw new SafeError(message);}
}
