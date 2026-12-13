package com.fensoft.c4;
import java.util.*;
public final class C5ReleaseCatalogTest {
 static int checks;
 static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 static C5ReleaseCatalog.Entry entry(String tag,boolean draft,boolean prerelease,String... names)throws Exception{
  List<C5ReleaseCatalog.Asset> assets=new ArrayList<>();for(String name:names)assets.add(new C5ReleaseCatalog.Asset(name,"https://github.com/fensoft/CANorama/releases/download/"+tag+"/"+name,1024));return new C5ReleaseCatalog.Entry(tag,draft,prerelease,assets);
 }
 public static void main(String[] args)throws Exception{
  String[] files={"firmware-index.json","c5-v0.1.bin","c5-v1.x.bin"};
  List<C5ReleaseCatalog.Entry> releases=Arrays.asList(entry("v1.0.0",false,false,files),entry("v2.0.0",false,false,files),entry("v0.1.1",false,false,"canorama-0.1.1.apk"),entry("v3.0.0",true,false,files),entry("v4.0.0",false,true,files),entry("v1.2.0-dev",false,false,files),entry("v9.0.0",false,false,"firmware-index.json","c5-v0.1.bin"));
  check(C5ReleaseCatalog.versions(releases).equals(Arrays.asList("2.0.0","1.0.0")),"Only complete published stable firmware, newest first");
  List<C5ReleaseCatalog.Choice> choices=C5ReleaseCatalog.choices(releases);
  check(choices.size()==4,"Retain published stable releases even when firmware unavailable");
  check(choices.get(0).version.equals("9.0.0")&&!choices.get(0).available,"Incomplete release visible disabled");
  check(choices.get(choices.size()-1).version.equals("0.1.1")&&!choices.get(choices.size()-1).available,"Legacy APK-only release visible disabled");
  C5ReleaseCatalog.Entry wrong=entry("v5.0.0",false,false,files);wrong.assets.set(1,new C5ReleaseCatalog.Asset("c5-v0.1.bin","https://evil.example/firmware.bin",1024));check(C5ReleaseCatalog.versions(Arrays.asList(wrong)).isEmpty(),"Reject external asset URLs");
  C5ReleaseCatalog.Entry duplicate=entry("v5.0.0",false,false,files);duplicate.assets.add(duplicate.assets.get(0));check(C5ReleaseCatalog.versions(Arrays.asList(duplicate)).isEmpty(),"Reject duplicate firmware assets");
  C5ReleaseCatalog.Entry huge=entry("v5.0.0",false,false,files);huge.assets.set(0,new C5ReleaseCatalog.Asset("firmware-index.json",huge.assets.get(0).url,131073));check(C5ReleaseCatalog.versions(Arrays.asList(huge)).isEmpty(),"Reject oversized index");
  check(C5ReleaseCatalog.versions(Collections.emptyList()).isEmpty(),"Empty repository");
  check(C5ReleaseCatalog.versions(Arrays.asList(entry("v1.0.0",false,false,files),entry("v1.0.0",false,false,files))).size()==1,"Deduplicate pagination");
  System.out.println("PASS GitHub firmware catalog: "+checks+" checks");
 }
}
