package com.fensoft.c4;
import java.util.*;
/** Only stable, complete firmware release assets from this exact GitHub repository. */
final class C5ReleaseCatalog {
 static final class Asset {final String name,url;final long size;Asset(String name,String url,long size){this.name=name;this.url=url;this.size=size;}}
 static final class Entry {final String tag;final boolean draft,prerelease;final List<Asset> assets;Entry(String tag,boolean draft,boolean prerelease,List<Asset> assets){this.tag=tag;this.draft=draft;this.prerelease=prerelease;this.assets=assets;}}
 static final class Choice {final String version;final boolean available;Choice(String version,boolean available){this.version=version;this.available=available;}}
 static List<Choice> choices(List<Entry> releases){
  Set<String> available=new HashSet<>(versions(releases)),all=new HashSet<>();
  for(Entry entry:releases)if(!entry.draft&&!entry.prerelease&&entry.tag!=null&&entry.tag.startsWith("v")&&!entry.tag.startsWith("vv")&&C5FirmwareVersion.stable(entry.tag.substring(1)))all.add(entry.tag.substring(1));
  List<String> sorted=new ArrayList<>(all);Collections.sort(sorted,(a,b)->C5FirmwareVersion.compare(b,a));List<Choice> result=new ArrayList<>();for(String version:sorted)result.add(new Choice(version,available.contains(version)));return Collections.unmodifiableList(result);
 }
 static List<String> versions(List<Entry> releases){
  Set<String> result=new HashSet<>();
  for(Entry entry:releases){
   if(entry.draft||entry.prerelease||entry.tag==null||!entry.tag.startsWith("v"))continue;
   String version=entry.tag.substring(1);if(!C5FirmwareVersion.stable(version)||version.startsWith("v"))continue;
   Set<String> found=new HashSet<>();boolean valid=true;
   for(Asset asset:entry.assets){
    if(!Arrays.asList("firmware-index.json","c5-v0.1.bin","c5-v1.x.bin").contains(asset.name))continue;
    try{if(!found.add(asset.name)||!C5FirmwareRepository.url(version,asset.name).equals(asset.url)||asset.size<=0||asset.size>(asset.name.endsWith(".json")?131072:C5UpdatePolicy.APP_SIZE))valid=false;}catch(Exception e){valid=false;}
   }
   if(valid&&found.size()==3)result.add(version);
  }
  List<String> sorted=new ArrayList<>(result);Collections.sort(sorted,(a,b)->C5FirmwareVersion.compare(b,a));return Collections.unmodifiableList(sorted);
 }
 private C5ReleaseCatalog(){}
}
