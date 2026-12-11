package com.fensoft.c4;

import android.content.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Definitions shipped by Android are authoritative; no editable preferences. */
final class EspPluginStore {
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
  return EspPluginTransfer.syncAll(peer,definitions);
 }
}
