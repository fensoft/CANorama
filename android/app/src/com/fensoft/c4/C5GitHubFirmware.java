package com.fensoft.c4;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;
/** Public, fixed GitHub API endpoint; no credentials or arbitrary redirects. */
final class C5GitHubFirmware {
 static List<C5ReleaseCatalog.Choice> catalogue()throws IOException{
  List<C5ReleaseCatalog.Entry> entries=new ArrayList<>();
  for(int page=1;page<=10;page++){
   if(Thread.currentThread().isInterrupted())throw new IOException("Catalogue cancelled");
   HttpURLConnection c=(HttpURLConnection)new URL("https://api.github.com/repos/fensoft/CANorama/releases?per_page=100&page="+page).openConnection();
   c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","CANorama-firmware");c.setRequestProperty("Accept","application/vnd.github+json");
   try{
    int code=c.getResponseCode();if(code!=200)throw new IOException("GitHub HTTP "+code);
    byte[] raw;try(InputStream input=c.getInputStream()){raw=C5FirmwareRepository.readBounded(input,4*1024*1024);}
    JSONArray releases=new JSONArray(new String(raw,"UTF-8"));if(releases.length()>100)throw new IOException("Oversized release page");
    for(int n=0;n<releases.length();n++){
     JSONObject release=releases.getJSONObject(n);JSONArray files=release.getJSONArray("assets");if(files.length()>200)throw new IOException("Oversized asset list");List<C5ReleaseCatalog.Asset> assets=new ArrayList<>();
     for(int k=0;k<files.length();k++){JSONObject file=files.getJSONObject(k);assets.add(new C5ReleaseCatalog.Asset(file.getString("name"),file.getString("browser_download_url"),file.getLong("size")));}
     entries.add(new C5ReleaseCatalog.Entry(release.getString("tag_name"),release.getBoolean("draft"),release.getBoolean("prerelease"),assets));
    }
    if(releases.length()<100)return C5ReleaseCatalog.choices(entries);
   }catch(JSONException e){throw new IOException("Invalid GitHub firmware catalogue",e);}finally{c.disconnect();}
  }
  throw new IOException("Too many firmware releases");
 }
 private C5GitHubFirmware(){}
}
