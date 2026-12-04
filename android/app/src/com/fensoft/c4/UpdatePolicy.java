package com.fensoft.c4;

import java.io.*;
import java.net.URI;
import java.security.MessageDigest;
import java.util.*;

/** Fail-closed release policy, independent of Android and of the network transport. */
final class UpdatePolicy {
    static final String METADATA_URL="https://github.com/fensoft/CANorama/releases/latest/download/update.json";
    static final long MAX_APK=128L*1024*1024;
    static final int MAX_METADATA=64*1024;
    static final class Release {
        final String versionName,apkUrl,sha256,releaseUrl;
        final int versionCode,minSdk;
        final long sizeBytes;
        Release(String name,int code,int sdk,String url,String hash,long size,String notes) {
            versionName=name;versionCode=code;minSdk=sdk;apkUrl=url;sha256=hash;sizeBytes=size;releaseUrl=notes;
        }
    }
    static Release parse(Map<String,Object> m,int installed,int sdk) throws IOException {
        String name=string(m,"versionName"),url=string(m,"apkUrl"),hash=string(m,"sha256"),notes=string(m,"releaseUrl");
        long code=integer(m,"versionCode"),min=integer(m,"minSdk"),size=integer(m,"sizeBytes");
        require("com.fensoft.c4".equals(string(m,"packageName")),"Application incorrecte");
        require(name.matches("[0-9A-Za-z][0-9A-Za-z._-]{0,63}"),"Version invalide");
        require(code>0&&code<=Integer.MAX_VALUE&&min>=23&&min<=sdk,"Version Android incompatible");
        require(size>0&&size<=MAX_APK,"Taille APK invalide");
        require(hash.matches("[a-fA-F0-9]{64}"),"Empreinte SHA-256 invalide");
        require(url.equals("https://github.com/fensoft/CANorama/releases/download/v"+name+"/canorama-"+name+".apk"),"Source APK non autorisée");
        require(notes.equals("https://github.com/fensoft/CANorama/releases/tag/v"+name),"Lien de version non autorisé");
        if(code<=installed)return null;
        return new Release(name,(int)code,(int)min,url,hash.toLowerCase(Locale.ROOT),size,notes);
    }
    private static String string(Map<String,Object> m,String key) throws IOException {
        Object value=m.get(key);require(value instanceof String,"Champ manquant : "+key);return (String)value;
    }
    private static long integer(Map<String,Object> m,String key) throws IOException {
        Object value=m.get(key);require(value instanceof Integer||value instanceof Long,"Entier invalide : "+key);return ((Number)value).longValue();
    }
    static void require(boolean valid,String message) throws IOException {if(!valid)throw new IOException(message);}
    static void checkDownloadUrl(String address) throws IOException {
        try {
            URI u=new URI(address);String host=u.getHost();
            require("https".equals(u.getScheme())&&u.getRawUserInfo()==null&&u.getRawFragment()==null&&(u.getPort()==-1||u.getPort()==443),"Adresse de téléchargement refusée");
            require("github.com".equals(host)||"release-assets.githubusercontent.com".equals(host)||"objects.githubusercontent.com".equals(host),"Serveur de téléchargement refusé");
            // A GitHub hop must remain inside this repository; asset hosts use signed opaque paths.
            if("github.com".equals(host))require(u.getRawPath().startsWith("/fensoft/CANorama/releases/")&&!u.getRawPath().contains("%")&&u.normalize().getRawPath().equals(u.getRawPath()),"Dépôt de téléchargement refusé");
        } catch(java.net.URISyntaxException e){throw new IOException("Adresse invalide",e);}
    }
    static void copyVerified(InputStream in,OutputStream out,Release release) throws IOException {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[32768];long count=0;int n;
            while((n=in.read(buffer))!=-1) {
                count+=n;require(count<=release.sizeBytes&&count<=MAX_APK,"APK trop volumineux");digest.update(buffer,0,n);out.write(buffer,0,n);
            }
            require(count==release.sizeBytes,"Téléchargement incomplet");
            StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
            require(hex.toString().equals(release.sha256),"Empreinte SHA-256 incorrecte");
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    static boolean sameSigners(byte[][] installed,byte[][] archive) {
        if(installed==null||archive==null||installed.length==0||installed.length!=archive.length)return false;
        boolean[] used=new boolean[archive.length];
        for(byte[] signer:installed){boolean found=false;if(signer==null)return false;for(int i=0;i<archive.length;i++)if(!used[i]&&archive[i]!=null&&MessageDigest.isEqual(signer,archive[i])){used[i]=true;found=true;break;}if(!found)return false;}
        return true;
    }
    static boolean automaticDue(long last,long now){return last==0||(now>=last&&now-last>=86400000L);}

    /** Android 23 does not expose ApplicationInfo.minSdkVersion: inspect the compiled manifest. */
    static int manifestMinSdk(byte[] xml)throws IOException {
        try {
            java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(xml).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            require(xml.length>=8&&b.getShort(0)==3&&b.getInt(4)==xml.length,"Manifest APK invalide");
            String[] strings=null;
            for(int offset=8;offset<xml.length;){
                require(offset+8<=xml.length,"Manifest APK tronqué");int type=b.getShort(offset)&65535,header=b.getShort(offset+2)&65535,size=b.getInt(offset+4);
                require(header>=8&&size>=header&&size<=xml.length-offset,"Bloc manifest invalide");
                if(type==1){
                    require(header>=28,"Table de chaînes invalide");int count=b.getInt(offset+8),flags=b.getInt(offset+16),start=b.getInt(offset+20);
                    require(count>=0&&count<=65536&&header+4L*count<=size&&start>=header&&start<size,"Table de chaînes invalide");strings=new String[count];
                    for(int i=0;i<count;i++){
                        int relative=b.getInt(offset+header+4*i);require(relative>=0&&relative<size-start,"Chaîne manifest invalide");int[] p={offset+start+relative};
                        boolean utf8=(flags&256)!=0;int chars=poolLength(b,p,utf8);int bytes=utf8?poolLength(b,p,true):chars*2;
                        require(bytes>=0&&p[0]+(long)bytes<=offset+size,"Chaîne manifest tronquée");
                        strings[i]=new String(xml,p[0],bytes,utf8?"UTF-8":"UTF-16LE");
                    }
                }else if(type==0x102){
                    require(strings!=null&&header>=16&&size>=36,"Élément manifest invalide");
                    int name=b.getInt(offset+20);
                    if("uses-sdk".equals(poolString(strings,name))){
                        int start=b.getShort(offset+24)&65535,step=b.getShort(offset+26)&65535,count=b.getShort(offset+28)&65535;
                        require(start>=20&&step>=20&&16L+start+(long)step*count<=size,"Attributs manifest invalides");
                        for(int i=0;i<count;i++){
                            int a=offset+16+start+i*step;
                            if("minSdkVersion".equals(poolString(strings,b.getInt(a+4)))){
                                int kind=b.get(a+15)&255;require(kind==16||kind==17,"Version Android non numérique");int sdk=b.getInt(a+16);require(sdk>0,"Version Android invalide");return sdk;
                            }
                        }
                        return 1;
                    }
                }
                offset+=size;
            }
            throw new IOException("Version Android absente du manifest");
        }catch(IndexOutOfBoundsException|IllegalArgumentException e){throw new IOException("Manifest APK invalide",e);}
    }
    private static String poolString(String[] strings,int index)throws IOException{require(index>=0&&index<strings.length,"Index manifest invalide");return strings[index];}
    private static int poolLength(java.nio.ByteBuffer b,int[] p,boolean utf8){
        int value=utf8?b.get(p[0]++)&255:b.getShort(advance(p,2))&65535;
        if(utf8&&(value&128)!=0)value=((value&127)<<8)|(b.get(p[0]++)&255);
        else if(!utf8&&(value&32768)!=0)value=((value&32767)<<16)|(b.getShort(advance(p,2))&65535);
        return value;
    }
    private static int advance(int[] p,int count){int old=p[0];p[0]+=count;return old;}
}
