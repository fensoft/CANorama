package com.fensoft.c4;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Embedded release assets or a complete verified bundle from an exact GitHub release. */
final class C5FirmwareBundle implements C5FirmwareRepository.Manifest {
    private C5FirmwareRepository.Prepared prepared;
    String source="";
    public List<C5UpdatePolicy.Profile> profiles(){return profiles;}
    final List<C5UpdatePolicy.Profile> profiles;final String fingerprint;
    private C5FirmwareBundle(List<C5UpdatePolicy.Profile> profiles,String fingerprint){this.profiles=Collections.unmodifiableList(profiles);this.fingerprint=fingerprint;}
    static String installedVersion(Context context)throws IOException {
        try{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;}catch(Exception e){throw new IOException("Cannot determine Android version",e);}
    }
    static C5FirmwareBundle load(Context context,String requested)throws IOException {
        final String version=C5FirmwareRepository.version(requested,installedVersion(context));
        C5FirmwareRepository.Source embedded=null;
        if(version.equals(installedVersion(context))){
            // Only absence selects GitHub; invalid packaged firmware must fail closed.
            boolean present;try(InputStream input=context.getAssets().open("firmware/index.json")){present=true;}catch(FileNotFoundException missing){present=false;}
            if(present)embedded=(asset,limit)->{try(InputStream input=context.getAssets().open("firmware/"+("firmware-index.json".equals(asset)?"index.json":asset))){return C5FirmwareRepository.readBounded(input,limit);}};
        }
        C5FirmwareRepository.Prepared result=C5FirmwareRepository.load(version,new java.io.File(context.getFilesDir(),"c5-firmware"),embedded,(asset,limit)->{
            java.net.HttpURLConnection connection=ApkUpdateHttp.connect(C5FirmwareRepository.url(version,asset),url->(java.net.HttpURLConnection)url.openConnection());
            try(InputStream input=connection.getInputStream()){return C5FirmwareRepository.readBounded(input,limit);}finally{connection.disconnect();}
        },C5FirmwareBundle::parse);
        C5FirmwareBundle bundle=(C5FirmwareBundle)result.manifest;bundle.prepared=result;bundle.source=embedded==null?"GitHub / cache":"APK";android.content.SharedPreferences provenance=context.getSharedPreferences("c5_firmware_updates",0);if(embedded==null&&version.equals(provenance.getString("local_version",""))&&bundle.fingerprint.equals(provenance.getString("local_fingerprint","")))bundle.source="Local / cache";return bundle;
    }
    static C5FirmwareBundle parse(byte[] raw)throws IOException {
        try{
            JSONObject index=new JSONObject(new String(raw,"UTF-8"));if(integer(index,"schema")!=1)throw new IOException("Unsupported C5 bundle schema");
            JSONArray entries=index.getJSONArray("profiles");if(entries.length()<1||entries.length()>16)throw new IOException("Invalid C5 profile count");
            List<C5UpdatePolicy.Profile> profiles=new ArrayList<>();java.util.Set<String> ids=new java.util.HashSet<>();
            for(int n=0;n<entries.length();n++){
                JSONObject entry=entries.getJSONObject(n);if(!"esp32c5".equals(entry.getString("chip_family")))throw new IOException("Unexpected firmware chip family");
                JSONArray values=entry.getJSONArray("supported_revisions");if(values.length()<1||values.length()>3)throw new IOException("Invalid revision count");int[] revisions=new int[values.length()];
                for(int r=0;r<revisions.length;r++)revisions[r]=exactInteger(values.get(r));
                C5UpdatePolicy.Profile profile=new C5UpdatePolicy.Profile(entry.getString("id"),entry.getString("version"),revisions,integer(entry,"flash_bytes"),integer(entry,"app_offset"),integer(entry,"app_partition_size"),entry.getString("partition_table_sha256"),integer(entry,"image_size"),entry.getString("image_sha256"),entry.getString("app_elf_sha256"),entry.getString("asset"));
                if(!ids.add(profile.id))throw new IOException("Duplicate firmware profile");profiles.add(profile);
            }
            return new C5FirmwareBundle(profiles,digest(raw));
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Invalid bundled C5 firmware index",e);}
    }
    byte[] image(Context context,C5UpdatePolicy.Profile profile)throws IOException {
        if(prepared==null)throw new IOException("Firmware bundle is not prepared");return prepared.image(profile);
    }
    static String digest(byte[] raw)throws IOException {try{return hex(MessageDigest.getInstance("SHA-256").digest(raw),0,32);}catch(Exception e){throw new IOException(e);}}
    private static String hex(byte[] data,int at,int length){StringBuilder value=new StringBuilder();for(int n=0;n<length;n++){int b=data[at+n]&255;value.append("0123456789abcdef".charAt(b>>>4)).append("0123456789abcdef".charAt(b&15));}return value.toString();}
    private static int integer(JSONObject object,String key)throws Exception{return exactInteger(object.get(key));}
    private static int exactInteger(Object raw)throws IOException{if(!(raw instanceof Number))throw new IOException("Integer firmware field required");double value=((Number)raw).doubleValue();if(Double.isNaN(value)||Double.isInfinite(value)||value!=Math.rint(value)||value<0||value>Integer.MAX_VALUE)throw new IOException("Invalid integer firmware field");return(int)value;}
}
