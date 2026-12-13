package com.fensoft.c4;

import android.content.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Definitions shipped by Android are authoritative; no editable preferences. */
final class EspPluginStore {
 static EspPluginLifecycle.Removals removals(Context c){
  final SharedPreferences preferences=c.getSharedPreferences("esp_plugins",Context.MODE_PRIVATE);
  return new EspPluginLifecycle.Removals(){
   public Set<String> read()throws Exception {return EspPluginLifecycle.copy(preferences.getStringSet("removed_ids",Collections.emptySet()));}
   public void write(Set<String> ids)throws Exception {
    synchronized(EspPluginLifecycle.INTENT_LOCK){
     Set<String> before=read();
     if(!preferences.edit().putStringSet("removed_ids",EspPluginLifecycle.copy(ids)).commit()){
      preferences.edit().putStringSet("removed_ids",before).commit();
      throw new IOException("Impossible d'enregistrer la suppression du plugin");
     }
    }
   }
   public long generation(String id){synchronized(EspPluginLifecycle.INTENT_LOCK){return preferences.getLong("intent_generation_"+id,0);}}
   public long confirmedGeneration(String id){synchronized(EspPluginLifecycle.INTENT_LOCK){return preferences.getLong("removed_confirmed_"+id,-1);}}
   public void confirm(String id,long generation)throws Exception {
    synchronized(EspPluginLifecycle.INTENT_LOCK){
     long before=confirmedGeneration(id);
     if(!preferences.edit().putLong("removed_confirmed_"+id,generation).commit()){
      preferences.edit().putLong("removed_confirmed_"+id,before).commit();
      throw new IOException("Impossible d'enregistrer la suppression du plugin");
     }
    }
   }
   public void writeIntent(Set<String> ids,String id,long generation)throws Exception {
    synchronized(EspPluginLifecycle.INTENT_LOCK){
     Set<String> before=read();long previous=generation(id);
     if(!preferences.edit().putStringSet("removed_ids",EspPluginLifecycle.copy(ids)).putLong("intent_generation_"+id,generation).commit()){
      // commit(false) still changes Android's memory map: restore it as well as
      // retrying the previously durable values, so no failed clear can rearm.
      preferences.edit().putStringSet("removed_ids",before).putLong("intent_generation_"+id,previous).commit();
      throw new IOException("Impossible d'enregistrer la suppression du plugin");
     }
    }
   }
  };
 }
 static EspPluginTransfer.Definition definition(EspPluginCatalogue.Entry e)throws Exception {return new EspPluginTransfer.Definition(e.id,normalize(e.json));}
 static EspPluginTransfer.Info install(Context c,EspPluginTransfer.Peer peer,EspPluginCatalogue.Entry e,EspPluginLifecycle.Ticket ticket)throws Exception {return EspPluginLifecycle.install(peer,definition(e),removals(c),ticket);}
 static void remove(Context c,EspPluginTransfer.Peer peer,String id)throws Exception {EspPluginLifecycle.remove(peer,id,removals(c));}
 static void remove(Context c,EspPluginTransfer.Peer peer,EspPluginLifecycle.Ticket ticket)throws Exception {EspPluginLifecycle.remove(peer,removals(c),ticket);}
 static EspPluginTransfer.Info start(Context c,EspPluginTransfer.Peer peer,EspPluginCatalogue.Entry e)throws Exception {return EspPluginLifecycle.start(peer,definition(e),removals(c));}
 static EspPluginTransfer.Info start(Context c,EspPluginTransfer.Peer peer,EspPluginCatalogue.Entry e,EspPluginLifecycle.Ticket ticket)throws Exception {return EspPluginLifecycle.start(peer,definition(e),removals(c),ticket);}
 static byte[] normalize(String text)throws Exception {
  if(text==null||text.length()>65536)throw new IOException("Document trop volumineux");
  JSONObject json=new JSONObject(EspPluginTransfer.stripComments(text));
  Object name=json.opt("name");
  if(!(name instanceof String)||((String)name).trim().isEmpty()||((String)name).getBytes(StandardCharsets.UTF_8).length>64)throw new IOException("Nom JSON requis (64 octets maximum)");
  byte[] raw=json.toString().getBytes(StandardCharsets.UTF_8);
  if(raw.length==0||raw.length>EspPluginTransfer.LIMIT)throw new IOException("JSON limité à 32768 octets");return raw;
 }
 static EspPluginCatalogue.Entry entry(String id,String source)throws Exception {
  JSONObject j=new JSONObject(new String(normalize(source),StandardCharsets.UTF_8));
  return new EspPluginCatalogue.Entry(id,"esp",j.getString("name"),source);
 }
 private static String asset(Context c,String path)throws IOException {
  if(!path.startsWith("plugins/")||path.contains(".."))throw new IOException("Référence de plugin invalide");
  try(InputStream in=c.getAssets().open(path)){
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[2048];int n;
   while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Document trop volumineux");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);
  }
 }
 static List<EspPluginCatalogue.Entry> snapshot(Context c)throws Exception {
  EspPluginCatalogue result=new EspPluginCatalogue();JSONObject manifest=new JSONObject(asset(c,"plugins/index.json"));
  if(manifest.getInt("version")!=1)throw new IOException("Version de catalogue inconnue");
  JSONArray list=manifest.getJSONArray("plugins");if(list.length()>16)throw new IOException("Catalogue plugins trop grand");int bytes=0;
  for(int n=0;n<list.length();n++){
   JSONObject j=list.getJSONObject(n);String id=j.getString("id");
   if(result.get(id)!=null)throw new IOException("Identifiant plugin dupliqué");
   EspPluginCatalogue.Entry e=entry(id,asset(c,j.getString("asset")));
   if(!"esp".equals(j.getString("type")))throw new IOException("Type plugin inconnu");
   bytes+=normalize(e.json).length;if(bytes>128*1024)throw new IOException("Collection limitée à 128 Kio");result.put(e);
  }
  return result.entries();
 }
 static int syncAll(Context c,EspPluginTransfer.Peer peer)throws Exception {
  List<EspPluginTransfer.Definition> definitions=new ArrayList<>();
  for(EspPluginCatalogue.Entry e:snapshot(c))definitions.add(new EspPluginTransfer.Definition(e.id,normalize(e.json)));
  return EspPluginLifecycle.reconcile(peer,definitions,removals(c));
 }
}
