package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** GitHub release updater. Downloaded code is never executed by this process. */
final class AppUpdater {
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private final Activity activity;
    private final SharedPreferences prefs;
    private volatile boolean closed;
    AppUpdater(Activity activity){this.activity=activity;prefs=preferences(activity);}
    static SharedPreferences preferences(Context c){return c.getSharedPreferences("apk_updates",Context.MODE_PRIVATE);}
    void close(){closed=true;}
    void check(boolean manual){
        if(BUSY.get()){if(manual)message(I18n.t("Une vérification ou un téléchargement est déjà en cours."));return;}
        long now=System.currentTimeMillis();
        if(!manual&&!UpdatePolicy.automaticDue(prefs.getLong("last_check",0),now))return;
        if(!BUSY.compareAndSet(false,true))return;
        prefs.edit().putLong("last_check",now).apply();
        if(manual)message(I18n.t("Recherche de mises à jour…"));
        new Thread(()->{
            try{
                String json=readMetadata();
                UpdatePolicy.Release release=parse(activity,json);
                if(release==null){if(manual)ui(()->message(I18n.t("CANorama est à jour.")));return;}
                if(!manual&&prefs.getInt("deferred_version",0)>=release.versionCode)return;
                ui(()->new AlertDialog.Builder(activity).setTitle(I18n.t("CANorama ")+release.versionName)
                    .setMessage(I18n.t("Une mise à jour est disponible (")+((release.sizeBytes+1023)/1024)+I18n.t(" Ko). Android demandera votre confirmation pour l’installer."))
                    .setNegativeButton(I18n.t("Plus tard"),(d,w)->prefs.edit().putInt("deferred_version",release.versionCode).apply())
                    .setOnCancelListener(d->prefs.edit().putInt("deferred_version",release.versionCode).apply())
                    .setPositiveButton(I18n.t("Télécharger"),(d,w)->download(release,json)).show());
            }catch(Exception e){if(manual)ui(()->message(I18n.t("Vérification impossible : ")+detail(e)));}
            finally{BUSY.set(false);}
        },"CANorama-update-check").start();
    }
    private void download(UpdatePolicy.Release release,String json){
        if(!BUSY.compareAndSet(false,true)){message(I18n.t("Une opération est déjà en cours."));return;}
        message(I18n.t("Téléchargement de CANorama…"));
        new Thread(()->{
            File temp=null;
            try{
                File dir=directory(activity);temp=File.createTempFile("download-",".part",dir);
                HttpURLConnection connection=connect(release.apkUrl);
                try{
                    long length=contentLength(connection);
                    UpdatePolicy.require(length<0||length==release.sizeBytes,"Taille annoncée incorrecte");
                    try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(temp)){UpdatePolicy.copyVerified(in,out,release);}
                }finally{connection.disconnect();}
                Uri uri=publishVerified(activity,temp,release);
                prefs.edit().putInt("deferred_version",release.versionCode).apply();
                ui(()->offerInstall(uri));
            }catch(Exception e){ui(()->message(I18n.t("Mise à jour impossible : ")+detail(e)));}
            finally{if(temp!=null)temp.delete();BUSY.set(false);}
        },"CANorama-update-download").start();
    }
    private void offerInstall(Uri uri){
        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle(I18n.t("Autoriser l’installation"))
                .setMessage(I18n.t("Autorisez CANorama dans les paramètres Android. À votre retour, vous pourrez reprendre l’installation."))
                .setNegativeButton(I18n.t("Plus tard"),null).setPositiveButton(I18n.t("Ouvrir les paramètres"),(d,w)->{
                    prefs.edit().putBoolean("awaiting_permission",true).apply();
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}
                    catch(RuntimeException e){prefs.edit().remove("awaiting_permission").apply();message(I18n.t("Impossible d’ouvrir les autorisations Android."));}
                }).show();return;
        }
        launchInstaller(uri);
    }
    void onResume(){
        if(!prefs.getBoolean("awaiting_permission",false))return;
        prefs.edit().remove("awaiting_permission").apply();
        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){message(I18n.t("Installation différée : autorisation non accordée."));return;}
        Uri uri=verifiedUri(activity);
        if(uri!=null)new AlertDialog.Builder(activity).setTitle(I18n.t("Mise à jour prête"))
            .setMessage(I18n.t("Reprendre l’installation de CANorama ?"))
            .setNegativeButton(I18n.t("Plus tard"),null).setPositiveButton(I18n.t("Installer"),(d,w)->launchInstaller(uri)).show();
    }
    private void launchInstaller(Uri uri){
        // Recheck asynchronously after any trip through settings, then let Android confirm installation.
        new Thread(()->{try{verifiedFile(activity,uri);ui(()->{try{activity.startActivity(installerIntent(activity,uri));}catch(RuntimeException e){message(I18n.t("Aucun installateur Android disponible."));}});}catch(Exception e){ui(()->message(I18n.t("Installation refusée : ")+detail(e)));}},"CANorama-update-install").start();
    }
    static Intent installerIntent(Context context,Uri uri){
        Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("CANorama APK",uri));return intent;
    }
    private void ui(Runnable task){activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())task.run();});}
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private static String detail(Exception e){return e instanceof IOException&&e.getMessage()!=null?e.getMessage():"réseau indisponible ou réponse invalide";}
    static File directory(Context context)throws IOException{File dir=new File(context.getCacheDir(),"apk-updates");UpdatePolicy.require(dir.isDirectory()||dir.mkdirs(),"Cache indisponible");return dir;}
    private static String readMetadata()throws Exception{
        HttpURLConnection connection=connect(UpdatePolicy.METADATA_URL);
        try{
            UpdatePolicy.require(contentLength(connection)<=UpdatePolicy.MAX_METADATA,"Métadonnées trop volumineuses");
            try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){UpdatePolicy.require(out.size()+n<=UpdatePolicy.MAX_METADATA,"Métadonnées trop volumineuses");out.write(b,0,n);}return new String(out.toByteArray(),"UTF-8");
            }
        }finally{connection.disconnect();}
    }
    @SuppressWarnings("deprecation") // CANorama version codes remain 32-bit, including on API 23.
    static UpdatePolicy.Release parse(Context context,String json)throws Exception{
        JSONObject object=new JSONObject(json);Map<String,Object> fields=new HashMap<>();Iterator<String> keys=object.keys();while(keys.hasNext()){String k=keys.next();fields.put(k,object.get(k));}
        return UpdatePolicy.parse(fields,context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionCode,Build.VERSION.SDK_INT);
    }
    private static HttpURLConnection connect(String address)throws IOException{
        for(int hop=0;hop<=5;hop++){
            UpdatePolicy.checkDownloadUrl(address);
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);
            c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","CANorama-updater");
            int status;
            try{status=c.getResponseCode();}catch(IOException e){c.disconnect();throw e;}
            if(status==200)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if(status==301||status==302||status==303||status==307||status==308){UpdatePolicy.require(location!=null,"Redirection invalide");address=new URL(new URL(address),location).toString();continue;}
            throw new IOException(status==404?"aucune mise à jour publiée":"serveur indisponible (HTTP "+status+")");
        }
        throw new IOException("Trop de redirections");
    }
    private static long contentLength(HttpURLConnection c)throws IOException{String length=c.getHeaderField("Content-Length");if(length==null)return -1;try{long n=Long.parseLong(length);UpdatePolicy.require(n>=0,"Taille HTTP invalide");return n;}catch(NumberFormatException e){throw new IOException("Taille HTTP invalide",e);}}
    // Keep identical exact-signer verification on every supported Android version.
    @SuppressWarnings("deprecation") // Legacy PackageInfo signing/version fields support API 23.
    static void verifyArchive(Context context,File file,UpdatePolicy.Release release)throws IOException{
        PackageManager pm=context.getPackageManager();
        PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
        try{
            PackageInfo installed=pm.getPackageInfo(context.getPackageName(),PackageManager.GET_SIGNATURES);
            UpdatePolicy.require(archive!=null&&"com.fensoft.c4".equals(archive.packageName)&&archive.packageName.equals(installed.packageName),"Paquet APK incorrect");
            UpdatePolicy.require(archive.versionCode==release.versionCode&&archive.versionCode>installed.versionCode&&release.versionName.equals(archive.versionName),"Version APK incorrecte ou ancienne");
            int minimum=archiveMinSdk(file);
            UpdatePolicy.require(minimum==release.minSdk&&minimum<=Build.VERSION.SDK_INT,"Version Android APK incompatible");
            UpdatePolicy.require(UpdatePolicy.sameSigners(signers(installed.signatures),signers(archive.signatures)),"Signature APK différente de CANorama installé");
        }catch(PackageManager.NameNotFoundException e){throw new IOException("Application installée introuvable",e);}
    }
    private static int archiveMinSdk(File file)throws IOException{
        try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(file)){
            java.util.zip.ZipEntry entry=zip.getEntry("AndroidManifest.xml");UpdatePolicy.require(entry!=null,"Manifest APK absent");
            try(InputStream in=zip.getInputStream(entry);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1){UpdatePolicy.require(out.size()+n<=1024*1024,"Manifest APK trop volumineux");out.write(buffer,0,n);}return UpdatePolicy.manifestMinSdk(out.toByteArray());
            }
        }
    }
    private static byte[][] signers(Signature[] signatures){if(signatures==null)return null;byte[][] bytes=new byte[signatures.length][];for(int i=0;i<bytes.length;i++)bytes[i]=signatures[i].toByteArray();return bytes;}
    static Uri publishVerified(Context context,File source,UpdatePolicy.Release release)throws IOException{
        verifyContents(source,release);verifyArchive(context,source,release);
        File dir=directory(context);File target=new File(dir,"update-"+UUID.randomUUID().toString()+".apk");
        // Copy rather than rename also supports test fixtures outside the update cache.
        try(InputStream in=new FileInputStream(source);OutputStream out=new FileOutputStream(target)){UpdatePolicy.copyVerified(in,out,release);}catch(IOException e){target.delete();throw e;}
        SharedPreferences p=preferences(context);String old=p.getString("verified_file","");
        JSONObject m=new JSONObject();try{m.put("versionName",release.versionName);m.put("versionCode",release.versionCode);m.put("packageName","com.fensoft.c4");m.put("minSdk",release.minSdk);m.put("apkUrl",release.apkUrl);m.put("sha256",release.sha256);m.put("sizeBytes",release.sizeBytes);m.put("releaseUrl",release.releaseUrl);}catch(org.json.JSONException e){target.delete();throw new IOException(e);}
        if(!p.edit().putString("verified_file",target.getName()).putString("verified_metadata",m.toString()).commit()){target.delete();throw new IOException("Impossible de mémoriser le téléchargement");}
        if(old.matches("update-[a-f0-9-]{36}\\.apk"))new File(dir,old).delete();
        return verifiedUri(context);
    }
    private static void verifyContents(File file,UpdatePolicy.Release release)throws IOException{
        try(InputStream in=new FileInputStream(file)){UpdatePolicy.copyVerified(in,new OutputStream(){public void write(int b){}public void write(byte[] b,int off,int len){}},release);}
    }
    static Uri verifiedUri(Context c){String name=preferences(c).getString("verified_file","");return name.matches("update-[a-f0-9-]{36}\\.apk")?Uri.parse("content://com.fensoft.c4.apkupdates/verified/"+name):null;}
    static File verifiedFile(Context context,Uri uri)throws IOException{
        UpdatePolicy.require(uri!=null&&uri.equals(verifiedUri(context)),"URI APK non autorisée");
        try{
            UpdatePolicy.Release release=parse(context,preferences(context).getString("verified_metadata",""));
            UpdatePolicy.require(release!=null,"Mise à jour déjà installée ou ancienne");
            File file=new File(directory(context),uri.getLastPathSegment());verifyContents(file,release);verifyArchive(context,file,release);return file;
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("APK vérifié indisponible",e);}
    }
}
