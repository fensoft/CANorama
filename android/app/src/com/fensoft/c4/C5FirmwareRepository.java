package com.fensoft.c4;

import java.io.*;
import java.util.*;

/** Complete, exact-version bundles only. No USB operations and no arbitrary URLs. */
final class C5FirmwareRepository {
    interface Manifest { List<C5UpdatePolicy.Profile> profiles(); }
    interface Decoder { Manifest decode(byte[] index)throws IOException; }
    interface Source { byte[] read(String asset,int limit)throws IOException; }
    static final class Prepared {
        final Manifest manifest;
        private final byte[] index;
        private final Map<String,byte[]> images;
        Prepared(Manifest manifest,byte[] index,Map<String,byte[]> images){this.manifest=manifest;this.index=index;this.images=images;}
        byte[] image(C5UpdatePolicy.Profile profile)throws IOException{
            if(!manifest.profiles().contains(profile))throw new IOException("Unknown firmware profile");
            byte[] data=images.get(profile.asset);if(data==null)throw new IOException("Missing verified firmware image");return data.clone();
        }
    }
    static String version(String override,String installed)throws IOException{
        String value=override==null||override.trim().isEmpty()?installed:override.trim();
        if(value==null||value.length()>31||!value.matches("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)"))throw new IOException("Expected firmware version X.Y.Z");
        try{C5UpdatePolicy.compareVersions(value,value);}catch(IllegalArgumentException e){throw new IOException("Invalid firmware version",e);}return value;
    }
    static String url(String version,String asset)throws IOException{
        version=version(version,version);
        if(!Arrays.asList("firmware-index.json","c5-v0.1.bin","c5-v1.x.bin").contains(asset))throw new IOException("Unknown GitHub firmware asset");
        return "https://github.com/fensoft/CANorama/releases/download/v"+version+"/"+asset;
    }
    static synchronized Prepared load(String version,File cache,Source embedded,Source remote,Decoder decoder)throws IOException{
        version=version(version,version);check();
        if(embedded!=null)return read(version,embedded,decoder);
        File destination=new File(cache,version+".bundle");
        if(destination.isFile()){
            try(DataInputStream input=new DataInputStream(new BufferedInputStream(new FileInputStream(destination)))){
                Prepared prepared=read(version,(name,limit)->{int size=input.readInt();if(size<0||size>limit)throw new IOException("Invalid firmware cache length");byte[] data=new byte[size];input.readFully(data);return data;},decoder);
                if(input.read()!=-1)throw new IOException("Unexpected firmware cache bytes");return prepared;
            }catch(IOException invalid){/* Corrupt/incomplete cache is never a firmware source. */}
        }
        Prepared prepared=read(version,remote,decoder);publish(version,cache,prepared);return prepared;
    }
    /** Explicit signed operator tool only: verify again, never silently reuse another local build. */
    static synchronized Prepared replaceLocal(String version,File cache,Source local,Decoder decoder)throws IOException{
        version=version(version,version);Prepared prepared=read(version,local,decoder);publish(version,cache,prepared);return prepared;
    }
    private static void publish(String version,File cache,Prepared prepared)throws IOException{
        check();File destination=new File(cache,version+".bundle");
        if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Cannot create firmware cache");
        File staging=File.createTempFile("firmware-",".part",cache);
        try{
            try(FileOutputStream file=new FileOutputStream(staging);DataOutputStream output=new DataOutputStream(file)){
                write(output,prepared.index);for(C5UpdatePolicy.Profile p:prepared.manifest.profiles())write(output,prepared.images.get(p.asset));output.flush();file.getFD().sync();
            }
            check();if(destination.exists()&&!destination.delete())throw new IOException("Cannot replace invalid firmware cache");
            if(!staging.renameTo(destination))throw new IOException("Cannot publish verified firmware cache");
        }finally{staging.delete();}
    }
    private static Prepared read(String version,Source source,Decoder decoder)throws IOException{
        check();byte[] index=bounded(source.read("firmware-index.json",131072),131072);Manifest manifest;
        try{manifest=decoder.decode(index);}catch(IllegalArgumentException e){throw new IOException("Invalid firmware index",e);}
        List<C5UpdatePolicy.Profile> profiles=manifest.profiles();
        if(profiles.size()!=2)throw new IOException("Both C5 firmware profiles are required");
        Map<String,byte[]> images=new HashMap<>();Set<String> ids=new HashSet<>();
        for(C5UpdatePolicy.Profile p:profiles){
            check();if(!version.equals(p.version)||!ids.add(p.id)||!p.asset.equals(p.id+".bin"))throw new IOException("Firmware release version/profile mismatch");
            if(!("c5-v0.1".equals(p.id)&&Arrays.equals(p.revisions,new int[]{1}))&&!("c5-v1.x".equals(p.id)&&Arrays.equals(p.revisions,new int[]{100,102})))throw new IOException("Unexpected C5 profile revisions");
            byte[] image=bounded(source.read(p.asset,p.imageSize),p.imageSize);
            if(image.length!=p.imageSize)throw new IOException("Incomplete firmware download");
            for(int revision:p.revisions)C5RomFlasher.validateImage(image,p.imageSha256,C5UpdatePolicy.PROJECT,revision);
            if(!C5RomFlasher.digest("SHA-256",image).equals(p.imageSha256)||!hex(image,176,32).equals(p.elfSha256)||!version.equals(text(image,48,32)))throw new IOException("Firmware image identity/version mismatch");
            images.put(p.asset,image);
        }
        if(!ids.containsAll(Arrays.asList("c5-v0.1","c5-v1.x")))throw new IOException("Missing firmware profile");
        return new Prepared(manifest,index,images);
    }
    static byte[] readBounded(InputStream input,int limit)throws IOException{
        ByteArrayOutputStream output=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
        while((count=input.read(buffer))!=-1){check();if(count>limit-output.size())throw new IOException("Firmware download exceeds size limit");output.write(buffer,0,count);}return output.toByteArray();
    }
    private static byte[] bounded(byte[] data,int limit)throws IOException{if(data==null||data.length>limit)throw new IOException("Firmware asset exceeds size limit");return data;}
    private static void write(DataOutputStream out,byte[] bytes)throws IOException{out.writeInt(bytes.length);out.write(bytes);}
    private static void check()throws IOException{if(Thread.currentThread().isInterrupted())throw new IOException("Firmware preparation cancelled");}
    private static String text(byte[] bytes,int at,int max)throws IOException{int end=at;while(end<at+max&&bytes[end]!=0)end++;if(end==at+max)throw new IOException("Invalid firmware descriptor");return new String(bytes,at,end-at,"US-ASCII");}
    private static String hex(byte[] bytes,int at,int length){StringBuilder value=new StringBuilder();for(int n=at;n<at+length;n++){int b=bytes[n]&255;value.append("0123456789abcdef".charAt(b>>>4)).append("0123456789abcdef".charAt(b&15));}return value.toString();}
    private C5FirmwareRepository(){}
}
