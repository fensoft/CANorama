package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Switch;
import android.view.View;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;
import java.lang.ref.WeakReference;

/** GitHub release updater. Downloaded code is never executed by this process. */
final class AppUpdater {
    private static final ApkUpdateEngine ENGINE=new ApkUpdateEngine();
    private static volatile String updatePhase="";
    private static volatile String verifiedSettingsKey="";
    private final Activity activity;
    private final SharedPreferences prefs;
    private volatile boolean closed;
    private final ApkUpdateForeground foreground=new ApkUpdateForeground();
    AppUpdater(Activity activity){this.activity=activity;prefs=preferences(activity);}
    static SharedPreferences preferences(Context c){return c.getSharedPreferences("apk_updates",Context.MODE_PRIVATE);}
    static boolean automaticEnabled(Context c){return preferences(c).getBoolean("automatic",true);}
    static void setAutomaticEnabled(Context c,boolean enabled){preferences(c).edit().putBoolean("automatic",enabled).apply();if(enabled)backgroundTick(c);}
    static void backgroundTick(Context c){start(c.getApplicationContext(),false,null);}
    /** Read-only overview snapshot: never downloads or computes APK checksums here. */
    String settingsSummary(){
        if(!updatePhase.isEmpty())return I18n.t(activity,updatePhase);
        if(!verifiedSettingsKey.isEmpty()&&verifiedSettingsKey.equals(settingsCacheKey(activity)))return ApkUpdateTexts.get(activity,"ready");
        if("failed".equals(prefs.getString("last_result","")))return failureText(activity,prefs.getString("last_failure",""));
        if("current".equals(prefs.getString("last_result","")))return ApkUpdateTexts.get(activity,"current");
        String version=prefs.getString("latest_version","");return version.isEmpty()?I18n.t(activity,"Non vérifiée"):I18n.t(activity,"Version disponible : %s",version);
    }
    private static String settingsCacheKey(Context c){
        SharedPreferences p=preferences(c);String name=p.getString("verified_file","");File file=new File(new File(c.getCacheDir(),"apk-updates"),name);
        return name+":"+p.getString("verified_metadata","")+":"+file.length()+":"+file.lastModified();
    }
    private static String failureText(Context c,String reason){return "Signature APK différente de CANorama installé".equals(reason)?I18n.t(c,reason):ApkUpdateTexts.get(c,"failed");}
    void settings(LinearLayout parent){
        parent.addView(new SettingsPage(),new LinearLayout.LayoutParams(-1,-2));
        refreshSettings(parent);
    }
    void refreshSettings(View root){
        View found=root.findViewWithTag("apk-update-settings");
        if(found instanceof AppUpdater.SettingsPage)((SettingsPage)found).refresh();
    }
    /** A view reads persisted state and verifies local cache; actions remain explicit. */
    private final class SettingsPage extends LinearLayout {
        final TextView installed,available,state,last;final View install,check;final Switch automatic;
        boolean detached,verifying,ready;long generation;String verifiedKey="",readyVersion="";
        SettingsPage(){
            super(activity);setOrientation(VERTICAL);setTag("apk-update-settings");
            installed=slot("apk-installed");installed.setLines(1);available=slot("apk-available");available.setLines(2);
            check=SettingsUi.action(activity,this,I18n.t(activity,"Rechercher les mises à jour"),()->{AppUpdater.this.check(true);refresh();});check.setTag("apk-check");
            state=slot("apk-status");state.setLines(3);
            install=SettingsUi.action(activity,this,ApkUpdateTexts.get(activity,"install"),()->{if(ready)showReady(true);},false);install.setTag("apk-install");
            automatic=new Switch(activity);automatic.setTag("apk-automatic");automatic.setText(ApkUpdateTexts.get(activity,"automatic"));automatic.setTextColor(ThemeUi.current(activity).text);automatic.setMinHeight(SettingsUi.dp(activity,56));automatic.setChecked(automaticEnabled(activity));
            automatic.setOnCheckedChangeListener((button,enabled)->{if(enabled!=automaticEnabled(activity))setAutomaticEnabled(activity,enabled);});addView(automatic,new LinearLayout.LayoutParams(-1,-2));
            last=slot("apk-last-check");last.setLines(2);
            TextView explanation=slot("apk-install-explanation");explanation.setText(ApkUpdateTexts.get(activity,"install_prompt"));
        }
        TextView slot(String tag){TextView text=SettingsUi.label(activity,"",16,ThemeUi.current(activity).text);text.setTag(tag);text.setLines(3);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setPadding(0,SettingsUi.dp(activity,6),0,SettingsUi.dp(activity,6));addView(text,new LinearLayout.LayoutParams(-1,-2));return text;}
        void refresh(){
            if(closed||detached)return;
            String version="";try{version=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;}catch(Exception ignored){}
            CanSettingsWidgets.text(installed,I18n.t(activity,"Version installée : %s",version));
            String latest=prefs.getString("latest_version",null);CanSettingsWidgets.text(available,I18n.t(activity,"Version disponible : %s",ready?readyVersion:latest==null?I18n.t(activity,"Non vérifiée"):latest.isEmpty()?I18n.t(activity,"Aucune version plus récente"):latest));
            long checked=prefs.getLong("last_attempt",0);String when=checked==0?I18n.t(activity,"Jamais"):java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,I18n.locale(activity)).format(new Date(checked));
            CanSettingsWidgets.text(last,I18n.t(activity,"Dernière vérification : %s",when));
            String result=!updatePhase.isEmpty()?I18n.t(activity,updatePhase):ready?ApkUpdateTexts.get(activity,"ready"):verifying?I18n.t(activity,"Vérification du téléchargement…"):prefs.getString("last_result","").equals("failed")?failureText(activity,prefs.getString("last_failure","")):prefs.getString("last_result","").equals("current")?ApkUpdateTexts.get(activity,"current"):I18n.t(activity,"Aucun téléchargement vérifié");
            CanSettingsWidgets.text(state,result);check.setEnabled(updatePhase.isEmpty());check.setAlpha(check.isEnabled()?1f:0.5f);install.setEnabled(ready&&updatePhase.isEmpty());install.setAlpha(install.isEnabled()?1f:0.5f);
            if(automatic.isChecked()!=automaticEnabled(activity))automatic.setChecked(automaticEnabled(activity));
            String key=settingsCacheKey(activity);
            if(!verifying&&!key.equals(verifiedKey))verifyCache(key);
        }
        void verifyCache(String key){
            verifying=true;ready=false;install.setEnabled(false);final long request=++generation;Context c=activity.getApplicationContext();WeakReference<SettingsPage> page=new WeakReference<>(this);WeakReference<AppUpdater> owner=new WeakReference<>(AppUpdater.this);
            new Thread(()->{
                String validVersion="";try{verifiedFile(c,verifiedUri(c));UpdatePolicy.Release release=parse(c,preferences(c).getString("verified_metadata",""));if(release!=null)validVersion=release.versionName;}catch(Exception ignored){}final String verifiedVersion=validVersion;
                dispatch(owner,u->{SettingsPage p=page.get();if(p==null||p.detached||p.generation!=request)return;p.verifying=false;p.ready=!verifiedVersion.isEmpty();p.readyVersion=verifiedVersion;p.verifiedKey=key;p.refresh();});
            },"CANorama-apk-settings").start();
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();detached=false;refresh();}
        @Override protected void onDetachedFromWindow(){detached=true;generation++;verifying=false;super.onDetachedFromWindow();}
    }
    void close(){closed=true;foreground.close();}
    void onPause(){foreground.pause();}
    void check(boolean manual){
        Context c=activity.getApplicationContext();WeakReference<AppUpdater> owner=new WeakReference<>(this);
        if(!manual){start(c,false,owner);return;}
        // A ready update is a local action: do not wait for connectivity or prompt twice.
        new Thread(()->{
            try{verifiedFile(c,verifiedUri(c));dispatch(owner,u->u.showReady(true));}
            catch(Exception missing){start(c,true,owner);}
        },"CANorama-apk-manual").start();
    }
    private static void start(Context context,boolean manual,WeakReference<AppUpdater> owner){
        Backend backend=new Backend(context);long now=System.currentTimeMillis();
        if(!ENGINE.claim(backend,manual,now))return;
        updatePhase="Recherche de mises à jour…";
        if(manual)deliver(owner,u->u.message(ApkUpdateTexts.get(context,"checking")));
        new Thread(()->{
            try{
                int result=ENGINE.execute(backend,now);backend.prefs.edit().putString("last_result",result==ApkUpdateEngine.READY?"ready":"current").apply();
                if(result==ApkUpdateEngine.READY)dispatch(owner,u->u.showReady(manual));
                else if(manual)deliver(owner,u->u.message(ApkUpdateTexts.get(context,"current")));
            }catch(Exception e){String reason=e.getMessage();backend.prefs.edit().putString("last_result","failed").putString("last_failure","Signature APK différente de CANorama installé".equals(reason)?reason:"").apply();if(manual)deliver(owner,u->u.message(failureText(context,reason)));}
            finally{updatePhase="";}
        },"CANorama-apk-update").start();
    }
    private interface Delivery{void run(AppUpdater updater);}
    private static void deliver(WeakReference<AppUpdater> owner,Delivery delivery){dispatch(owner,u->{if(u.foreground.active())delivery.run(u);});}
    private static void dispatch(WeakReference<AppUpdater> owner,Delivery delivery){
        if(owner==null)return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{AppUpdater u=owner.get();if(u!=null&&!u.closed&&!u.activity.isFinishing()&&!u.activity.isDestroyed())delivery.run(u);});
    }
    private static final class Backend implements ApkUpdateEngine.Backend {
        final Context context;final SharedPreferences prefs;
        Backend(Context c){context=c;prefs=preferences(c);}
        public boolean enabled(){return automaticEnabled(context);}
        public long lastSuccess(){return prefs.getLong("last_success",0);}
        public long lastAttempt(){return prefs.getLong("last_attempt",0);}
        public void attempted(long now){prefs.edit().putLong("last_attempt",now).apply();}
        public void succeeded(long now){prefs.edit().putLong("last_success",now).apply();}
        public UpdatePolicy.Release latest()throws Exception{String raw=readMetadata();UpdatePolicy.Release release=parse(context,raw);prefs.edit().putString("latest_version",release==null?"":release.versionName).apply();return release;}
        public boolean ready(UpdatePolicy.Release r){return cachedRelease(context,r);}
        public void clean(UpdatePolicy.Release r)throws Exception{cleanCache(context,r);}
        public void download(UpdatePolicy.Release release)throws Exception{
            updatePhase="Téléchargement de la mise à jour…";
            File temp=File.createTempFile("download-",".part",directory(context));
            try{
                HttpURLConnection connection=connect(release.apkUrl);
                try{
                    long length=contentLength(connection);UpdatePolicy.require(length<0||length==release.sizeBytes,"Taille HTTP incorrecte");
                    try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(temp)){UpdatePolicy.copyVerified(in,out,release);out.getFD().sync();}
                }finally{connection.disconnect();}
                publishVerified(context,temp,release);notifyReady(context);
            }finally{temp.delete();}
        }
    }
    private static boolean cachedRelease(Context c,UpdatePolicy.Release expected){
        try{
            UpdatePolicy.Release cached=parse(c,preferences(c).getString("verified_metadata",""));
            if(cached==null||cached.versionCode!=expected.versionCode||cached.minSdk!=expected.minSdk||!cached.versionName.equals(expected.versionName)||!cached.sha256.equals(expected.sha256)||cached.sizeBytes!=expected.sizeBytes||!cached.apkUrl.equals(expected.apkUrl))return false;
            verifiedFile(c,verifiedUri(c));return true;
        }catch(Exception e){return false;}
    }
    private static synchronized void cleanCache(Context c,UpdatePolicy.Release expected)throws IOException{
        SharedPreferences p=preferences(c);boolean keep=expected!=null&&cachedRelease(c,expected);String name=keep?p.getString("verified_file",""):"";
        if(!keep){p.edit().remove("verified_file").remove("verified_metadata").commit();((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(4602);}
        File[] files=directory(c).listFiles();if(files!=null)for(File file:files)if(!file.getName().equals(name))file.delete();
    }
    private static void notifyReady(Context c){
        try{
            NotificationManager manager=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
            String channel="apk-updates";
            if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(new NotificationChannel(channel,ApkUpdateTexts.get(c,"ready"),NotificationManager.IMPORTANCE_DEFAULT));
            Intent intent=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("apk_update_ready",true);
            PendingIntent tap=PendingIntent.getActivity(c,4602,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel):new Notification.Builder(c);
            manager.notify(4602,builder.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(ApkUpdateTexts.get(c,"ready")).setContentText(ApkUpdateTexts.get(c,"install_prompt")).setContentIntent(tap).setAutoCancel(true).build());
        }catch(RuntimeException ignored){/* Foreground readiness remains available without notification permission. */}
    }
    void onResume(){
        foreground.resume();
        boolean returning=prefs.getBoolean("awaiting_permission",false);prefs.edit().remove("awaiting_permission").apply();
        boolean tapped=activity.getIntent().getBooleanExtra("apk_update_ready",false);activity.getIntent().removeExtra("apk_update_ready");
        if(foreground.pendingInstall()!=null){verifyPendingInstall();return;}
        showReady(returning||tapped);
    }
    private void showReady(boolean manual){
        foreground.requestReady(manual);
        if(!foreground.active())return;
        Context c=activity.getApplicationContext();WeakReference<AppUpdater> owner=new WeakReference<>(this);
        new Thread(()->{
            try{
                Uri uri=verifiedUri(c);verifiedFile(c,uri);
                UpdatePolicy.Release release=parse(c,preferences(c).getString("verified_metadata",""));if(release==null)return;
                dispatch(owner,u->{
                    try{u.foreground.offer(release.versionCode,u.prefs.getInt("prompted_version",0),()->new AlertDialog.Builder(u.activity).setTitle(ApkUpdateTexts.get(c,"ready")+" — "+release.versionName)
                        .setMessage(ApkUpdateTexts.get(c,"install_prompt"))
                        .setNegativeButton(ApkUpdateTexts.get(c,"later"),null)
                        .setPositiveButton(ApkUpdateTexts.get(c,"install"),(d,w)->u.offerInstall(uri))
                        .setOnDismissListener(d->u.foreground.dismiss()).show(),
                        ()->u.prefs.edit().putInt("prompted_version",release.versionCode).apply());
                    }catch(RuntimeException unavailable){/* Keep readiness unconsumed if Android rejects the window. */}
                });
            }catch(Exception ignored){/* Missing, modified or already-installed cache is not installable. */}
        },"CANorama-apk-ready").start();
    }
    private void offerInstall(Uri uri){
        if(!foreground.active()){showReady(true);return;}
        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle(ApkUpdateTexts.get(activity,"permission"))
                .setMessage(ApkUpdateTexts.get(activity,"permission_body"))
                .setNegativeButton(ApkUpdateTexts.get(activity,"later"),null).setPositiveButton(ApkUpdateTexts.get(activity,"settings"),(d,w)->{
                    if(!foreground.active()){showReady(true);return;}
                    prefs.edit().putBoolean("awaiting_permission",true).apply();
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}
                    catch(RuntimeException e){prefs.edit().remove("awaiting_permission").apply();message(ApkUpdateTexts.get(activity,"failed"));}
                }).show();return;
        }
        launchInstaller(uri);
    }
    private void launchInstaller(Uri uri){
        foreground.requestInstall(uri.toString());verifyPendingInstall();
    }
    private void verifyPendingInstall(){
        String key=foreground.pendingInstall();if(key==null||!foreground.active())return;
        Uri uri=Uri.parse(key);Context c=activity.getApplicationContext();WeakReference<AppUpdater> owner=new WeakReference<>(this);
        new Thread(()->{
            try{
                verifiedFile(c,uri);
                dispatch(owner,u->{
                    try{u.foreground.install(key,()->u.activity.startActivity(installerIntent(c,uri)));}
                    catch(RuntimeException failure){u.message(ApkUpdateTexts.get(c,"failed"));}
                });
            }catch(Exception invalid){dispatch(owner,u->{u.foreground.cancelInstall(key);if(u.foreground.active())u.message(ApkUpdateTexts.get(c,"failed"));});}
        },"CANorama-update-install").start();
    }
    static Intent installerIntent(Context context,Uri uri){
        Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("CANorama APK",uri));return intent;
    }
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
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
    private static HttpURLConnection connect(String address)throws IOException{return ApkUpdateHttp.connect(address,url->(HttpURLConnection)url.openConnection());}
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
    static synchronized Uri publishVerified(Context context,File source,UpdatePolicy.Release release)throws IOException{
        verifyContents(source,release);verifyArchive(context,source,release);
        File dir=directory(context);String id=UUID.randomUUID().toString();File staging=new File(dir,"publish-"+id+".part");File target=new File(dir,"update-"+id+".apk");
        // Copy rather than rename also supports test fixtures outside the update cache.
        try(InputStream in=new FileInputStream(source);FileOutputStream out=new FileOutputStream(staging)){UpdatePolicy.copyVerified(in,out,release);out.getFD().sync();}catch(IOException e){staging.delete();throw e;}
        try{verifyArchive(context,staging,release);UpdatePolicy.require(staging.renameTo(target),"Publication APK impossible");}finally{staging.delete();}
        SharedPreferences p=preferences(context);String old=p.getString("verified_file","");
        JSONObject m=new JSONObject();try{m.put("versionName",release.versionName);m.put("versionCode",release.versionCode);m.put("packageName","com.fensoft.c4");m.put("minSdk",release.minSdk);m.put("apkUrl",release.apkUrl);m.put("sha256",release.sha256);m.put("sizeBytes",release.sizeBytes);m.put("releaseUrl",release.releaseUrl);}catch(org.json.JSONException e){target.delete();throw new IOException(e);}
        if(!p.edit().putString("verified_file",target.getName()).putString("verified_metadata",m.toString()).commit()){target.delete();throw new IOException("Impossible de mémoriser le téléchargement");}
        if(old.matches("update-[a-f0-9-]{36}\\.apk"))new File(dir,old).delete();
        verifiedSettingsKey=settingsCacheKey(context);return verifiedUri(context);
    }
    private static void verifyContents(File file,UpdatePolicy.Release release)throws IOException{
        try(InputStream in=new FileInputStream(file)){UpdatePolicy.copyVerified(in,new OutputStream(){public void write(int b){}public void write(byte[] b,int off,int len){}},release);}
    }
    static Uri verifiedUri(Context c){String name=preferences(c).getString("verified_file","");return name.matches("update-[a-f0-9-]{36}\\.apk")?Uri.parse("content://com.fensoft.c4.apkupdates/verified/"+name):null;}
    static synchronized File verifiedFile(Context context,Uri uri)throws IOException{
        UpdatePolicy.require(uri!=null&&uri.equals(verifiedUri(context)),"URI APK non autorisée");
        try{
            UpdatePolicy.Release release=parse(context,preferences(context).getString("verified_metadata",""));
            UpdatePolicy.require(release!=null,"Mise à jour déjà installée ou ancienne");
            File file=new File(directory(context),uri.getLastPathSegment());verifyContents(file,release);verifyArchive(context,file,release);verifiedSettingsKey=settingsCacheKey(context);return file;
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("APK vérifié indisponible",e);}
    }
}
