package com.fensoft.c4.updatertest;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Real PackageManager, private cache, URI and installer intent contract; never installs an update. */
public final class UpdateInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    int checks;
    void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    interface Checked {void run() throws Exception;}
    void rejects(Checked task)throws Exception{checks++;try{task.run();}catch(InvocationTargetException e){if(e.getCause() instanceof IOException)return;throw e;}catch(IOException|SecurityException expected){return;}throw new AssertionError("Unsafe operation accepted");}
    Method method(Class<?> type,String name,Class<?>...args)throws Exception{Method m=type.getDeclaredMethod(name,args);m.setAccessible(true);return m;}
    public void onStart(){Bundle result=new Bundle();try{
        Context c=getTargetContext();ClassLoader loader=c.getClassLoader();Class<?> updater;
        try{updater=loader.loadClass("com.fensoft.c4.AppUpdater");}catch(ClassNotFoundException e){throw new AssertionError("Android updater is missing");}
        Class<?> policy=loader.loadClass("com.fensoft.c4.UpdatePolicy"),release=loader.loadClass("com.fensoft.c4.UpdatePolicy$Release");
        PackageInfo installed=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES);
        File folder=new File(c.getCacheDir(),"updater-test-inputs");folder.mkdirs();File apk=new File(folder,"fixture.apk");
        try(InputStream in=getContext().getAssets().open("fixture.apk");OutputStream out=new FileOutputStream(apk)){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
        Map<String,Object> metadata=new HashMap<>();metadata.put("versionName","9.9.9");metadata.put("versionCode",999999);metadata.put("packageName","com.fensoft.c4");metadata.put("minSdk",23);metadata.put("apkUrl","https://github.com/fensoft/CANorama/releases/download/v9.9.9/canorama-9.9.9.apk");metadata.put("releaseUrl","https://github.com/fensoft/CANorama/releases/tag/v9.9.9");
        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(apk)){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));metadata.put("sha256",hash.toString());metadata.put("sizeBytes",apk.length());
        Object r=method(policy,"parse",Map.class,int.class,int.class).invoke(null,metadata,installed.versionCode,Build.VERSION.SDK_INT);
        Method verify=method(updater,"verifyArchive",Context.class,File.class,release);verify.invoke(null,c,apk,r);checks++;
        rejects(()->verify.invoke(null,c,new File(installed.applicationInfo.sourceDir),r));
        rejects(()->verify.invoke(null,c,new File(getContext().getApplicationInfo().sourceDir),r));
        Map<String,Object> incompatible=new HashMap<>(metadata);incompatible.put("minSdk",24);
        Object wrongMinimum=method(policy,"parse",Map.class,int.class,int.class).invoke(null,incompatible,installed.versionCode,Build.VERSION.SDK_INT);
        rejects(()->verify.invoke(null,c,apk,wrongMinimum));
        File unsigned=new File(folder,"unsigned.apk");try(InputStream in=getContext().getAssets().open("unsigned.apk");OutputStream out=new FileOutputStream(unsigned)){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
        rejects(()->verify.invoke(null,c,unsigned,r));
        Class<?> provider=loader.loadClass("com.fensoft.c4.ApkUpdateProvider");
        Object localProvider=provider.newInstance();
        rejects(()->method(provider,"openFile",Uri.class,String.class).invoke(localProvider,Uri.parse("content://com.fensoft.c4.apkupdates/verified/../../secret"),"r"));
        Uri firstUri=(Uri)method(updater,"publishVerified",Context.class,File.class,release).invoke(null,c,apk,r);
        SharedPreferences updatePrefs=c.getSharedPreferences("apk_updates",Context.MODE_PRIVATE);
        check(updatePrefs.getInt("deferred_version",0)!=999999,"Download incorrectly deferred installation");
        File cache=new File(c.getCacheDir(),"apk-updates");
        File orphan=new File(cache,"publish-interrupted.part");try(FileOutputStream out=new FileOutputStream(orphan)){out.write(1);}
        File superseded=new File(cache,"update-00000000-0000-0000-0000-000000000000.apk");try(FileOutputStream out=new FileOutputStream(superseded)){out.write(1);}
        method(updater,"cleanCache",Context.class,release).invoke(null,c,r);
        check(!orphan.exists()&&!superseded.exists(),"Interrupted/superseded cache not removed");
        check((Boolean)method(updater,"cachedRelease",Context.class,release).invoke(null,c,r),"Persisted verified cache not reusable");
        Uri uri=(Uri)method(updater,"publishVerified",Context.class,File.class,release).invoke(null,c,apk,r);
        rejects(()->c.getContentResolver().openFileDescriptor(firstUri,"r"));
        check(!new File(cache,firstUri.getLastPathSegment()).exists(),"Replaced verified APK retained");
        for(File file:cache.listFiles())check(!file.getName().endsWith(".part"),"Partial file published");
        try(ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r")){check(fd!=null&&fd.getStatSize()==apk.length(),"Provider omitted verified APK");}
        rejects(()->c.getContentResolver().openFileDescriptor(uri,"w"));
        rejects(()->c.getContentResolver().openFileDescriptor(uri.buildUpon().appendPath("..").build(),"r"));
        Intent intent=(Intent)method(updater,"installerIntent",Context.class,Uri.class).invoke(null,c,uri);
        check(Intent.ACTION_VIEW.equals(intent.getAction()),"Installer action");check("application/vnd.android.package-archive".equals(intent.getType()),"Installer MIME");check((intent.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,"Missing read grant");check((intent.getFlags()&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0,"Unexpected write grant");
        ProviderInfo info=c.getPackageManager().resolveContentProvider("com.fensoft.c4.apkupdates",0);check(info!=null&&!info.exported&&info.grantUriPermissions,"Provider manifest exposure");
        // A modified file must become unreadable even if a URI grant was previously issued.
        File published=new File(c.getCacheDir(),"apk-updates/"+uri.getLastPathSegment());try(FileOutputStream out=new FileOutputStream(published,true)){out.write(42);}
        rejects(()->c.getContentResolver().openFileDescriptor(uri,"r"));
        check(!(Boolean)method(updater,"cachedRelease",Context.class,release).invoke(null,c,r),"Modified cached APK reused");
        method(updater,"cleanCache",Context.class,release).invoke(null,c,(Object)null);
        check(!published.exists()&&method(updater,"verifiedUri",Context.class).invoke(null,c)==null,"Retired update cache retained");
        published.delete();unsigned.delete();apk.delete();folder.delete();
        c.getSharedPreferences("apk_updates",Context.MODE_PRIVATE).edit().remove("verified_file").remove("verified_metadata").commit();
        result.putString("stream","PASS updater Android security ("+checks+" checks)\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable failure){result.putString("stream","FAIL "+failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}}
}
