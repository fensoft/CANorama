package com.fensoft.c4.cloudbackupuitest;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.URL;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Real dashboard dialogs + real client, replacing only the HTTPS socket boundary. */
public final class DashboardCloudUiInstrumentation extends Instrumentation {
    Activity activity;Class<?> backup;Object originalUi;final Server server=new Server();
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    Object invoke(Object o,String name,Class<?>[] types,Object... args)throws Exception{Method m=(o instanceof Class?(Class<?>)o:o.getClass()).getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o instanceof Class?null:o,args);}
    interface Checked{void run()throws Exception;}
    void main(Checked action){java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();runOnMainSync(()->{try{action.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());waitForIdleSync();}
    AccessibilityNodeInfo find(AccessibilityNodeInfo root,String value){if(root==null)return null;if(value.equals(String.valueOf(root.getContentDescription()))||value.equalsIgnoreCase(String.valueOf(root.getText())))return root;for(int n=0;n<root.getChildCount();n++){AccessibilityNodeInfo match=find(root.getChild(n),value);if(match!=null)return match;}return null;}
    AccessibilityNodeInfo node(String value){for(int n=0;n<100;n++){waitForIdleSync();AccessibilityNodeInfo result=find(getUiAutomation().getRootInActiveWindow(),value);if(result!=null)return result;SystemClock.sleep(100);}throw new AssertionError("Missing cloud UI control: "+value);}
    void click(String value){AccessibilityNodeInfo n=node(value);n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());SystemClock.sleep(120);n=node(value);while(n!=null&&!n.isClickable())n=n.getParent();check(n!=null&&n.isEnabled()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Click "+value);SystemClock.sleep(150);waitForIdleSync();}
    void name(String value){Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);check(node("Nom de la sauvegarde cloud").performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b),"Enter cloud backup name");}
    void mode(boolean enabled){main(()->invoke(activity,"setLayoutEditing",new Class<?>[]{boolean.class},enabled));}
    void settings(){main(()->{set(field(activity,"settingsState"),"category","backup");set(activity,"page","Réglages");invoke(activity,"showScreen",new Class<?>[0]);});node("Sauvegarder");}
    void exportScope(boolean pagesOnly){settings();click("Sauvegarder");if(pagesOnly){click("Overlays");click("Signaux favoris");}click("Continuer");node("Où sauvegarder ?");}
    void restoreCloud(){settings();click("Restaurer");click("Cloud");node("Choisir une sauvegarde cloud");}
    String cloudLabel()throws Exception{String document=server.attempt(0).getString("document");long kb=Math.max(1,(document.getBytes("UTF-8").length+1023)/1024);return "UI pages cloud\n2026-12-06 12:00:00 UTC · "+kb+" Ko";}
    String encode(Object doc)throws Exception{return (String)invoke(doc,"encode",new Class<?>[0]);}
    Object parse(String json)throws Exception{return invoke(backup,"parse",new Class<?>[]{String.class},json);}
    String capture()throws Exception{return encode(invoke(backup,"capture",new Class<?>[]{Context.class},getTargetContext()));}
    void screenshot(String name)throws Exception{waitForIdleSync();android.graphics.Bitmap bitmap=getUiAutomation().takeScreenshot();File dir=new File(getTargetContext().getExternalFilesDir(null),"backup-previews");dir.mkdirs();try(OutputStream out=new FileOutputStream(new File(dir,name+".png"))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    void installFake()throws Exception{
        ClassLoader loader=activity.getClassLoader();Class<?> client=loader.loadClass("com.fensoft.c4.DashboardCloudClient"),opener=loader.loadClass("com.fensoft.c4.DashboardCloudClient$Opener"),factory=loader.loadClass("com.fensoft.c4.DashboardCloudUi$Factory"),host=loader.loadClass("com.fensoft.c4.DashboardBackupUi$Host"),ui=loader.loadClass("com.fensoft.c4.DashboardBackupUi");
        Object open=Proxy.newProxyInstance(loader,new Class<?>[]{opener},(p,m,a)->{URL url=(URL)a[0];check(url.getHost().equals("cloud.example")&&url.getProtocol().equals("https"),"Only injected fake HTTPS endpoint");return new Connection(url,server);});
        Constructor<?> ctor=client.getDeclaredConstructor(String.class,String.class,String.class,opener);ctor.setAccessible(true);Object transport=ctor.newInstance("https://cloud.example","test-token","cloud-ui-device",open);
        Object fakeFactory=Proxy.newProxyInstance(loader,new Class<?>[]{factory},(p,m,a)->transport);
        originalUi=field(activity,"dashboardBackup");Constructor<?> uiCtor=ui.getDeclaredConstructor(Activity.class,host,factory);uiCtor.setAccessible(true);Object replacement=uiCtor.newInstance(activity,field(originalUi,"host"),fakeFactory);main(()->set(activity,"dashboardBackup",replacement));
    }
    static String hash(String text)throws Exception{StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8")))out.append(String.format(Locale.US,"%02x",b&255));return out.toString();}
    static final class Server {
        final List<JSONObject> attempts=new ArrayList<>();final Map<String,JSONObject> stored=new LinkedHashMap<>();volatile boolean failNext;volatile int downloads;
        synchronized int uploads(){return attempts.size();}
        synchronized JSONObject attempt(int n)throws Exception{return new JSONObject(attempts.get(n).toString());}
        synchronized String respond(Connection c)throws Exception{
            check(!c.getInstanceFollowRedirects()&&"Bearer test-token".equals(c.getRequestProperty("Authorization")),"Real client authenticates fake HTTPS without redirects");
            if(c.getRequestMethod().equals("POST")){JSONObject sent=new JSONObject(c.body.toString("UTF-8"));attempts.add(sent);check(hash(sent.getString("document")).equals(sent.getString("sha256")),"Uploaded exact document hash");if(failNext){failNext=false;return "{}";}stored.put(sent.getString("id"),sent);return new JSONObject().put("id",sent.getString("id")).put("sha256",sent.getString("sha256")).put("created",true).toString();}
            check("device_id=cloud-ui-device".equals(c.getURL().getQuery()),"Cloud restore constrained to injected device");String path=c.getURL().getPath();
            if(path.equals("/api/c4_vts/dashboard-backups")){JSONArray items=new JSONArray();for(JSONObject item:stored.values())items.put(metadata(item));return new JSONObject().put("items",items).toString();}
            JSONObject item=stored.get(path.substring(path.lastIndexOf('/')+1));check(item!=null,"Known download ID");downloads++;return metadata(item).put("document",item.getString("document")).toString();
        }
        JSONObject metadata(JSONObject item)throws Exception{JSONObject doc=new JSONObject(item.getString("document"));return new JSONObject().put("id",item.getString("id")).put("device_id","cloud-ui-device").put("name",item.getString("name")).put("created_at","2026-12-06T12:00:00Z").put("sha256",item.getString("sha256")).put("size",item.getString("document").getBytes("UTF-8").length).put("sections",doc.getJSONArray("sections"));}
    }
    static final class Connection extends HttpsURLConnection {
        final Server server;final ByteArrayOutputStream body=new ByteArrayOutputStream();String response;
        Connection(URL url,Server server){super(url);this.server=server;}
        public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}public String getCipherSuite(){return "TLS_FAKE";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return body;}
        public int getResponseCode()throws IOException{try{response=server.respond(this);return 200;}catch(Exception e){throw new IOException(e);}}
        public InputStream getInputStream()throws IOException{return new ByteArrayInputStream(response.getBytes("UTF-8"));}
    }
    void waitUploads(int count){for(int n=0;n<100&&server.uploads()<count;n++)SystemClock.sleep(100);check(server.uploads()==count,"Expected "+count+" HTTPS upload attempts");waitForIdleSync();SystemClock.sleep(200);}
    void flows(SharedPreferences prefs)throws Exception{
        Object fixture=parse("{\"format\":\"CANorama.dashboard\",\"version\":1,\"columns\":8,\"rows\":5,\"name\":\"Cloud UI fixture\",\"widgets\":[{\"id\":\"cloud-speed\",\"type\":\"speed\",\"x\":0,\"y\":0,\"w\":2,\"h\":2}],\"overlays\":[{\"id\":\"cloud-volume\",\"type\":\"volume\",\"source\":{\"key\":\"volume\"}}],\"overlayPositions\":{\"cloud-volume\":{\"anchor\":\"top_right\",\"x\":0.25,\"y\":0.75}}}");
        invoke(backup,"restore",new Class<?>[]{Context.class,fixture.getClass()},getTargetContext(),fixture);capture();installFake();mode(false);settings();check(!node("Restaurer").isEnabled(),"Read-only restoration disabled");
        exportScope(true);screenshot("backup-cloud-destination");click("Annuler");check(server.uploads()==0,"Destination cancellation never uploads");
        exportScope(true);click("Cloud");name("UI pages cloud");Map<String,?> before=new HashMap<>(prefs.getAll());click("Sauvegarder");waitUploads(1);check(before.equals(prefs.getAll()),"Cloud export never changes local dashboard");
        JSONObject uploaded=server.attempt(0),saved=new JSONObject(uploaded.getString("document"));check(saved.getJSONArray("sections").length()==1&&saved.getJSONArray("sections").getString(0).equals("pages")&&saved.getJSONArray("overlays").length()==0,"Read-only cloud export honors selected pages only");
        mode(true);restoreCloud();screenshot("backup-cloud-list");click(cloudLabel());node("Choisir quoi restaurer");check(server.downloads==1&&!node("Continuer").isEnabled(),"Cloud download enters shared selection with nothing selected");screenshot("backup-cloud-restore");click("Annuler");check(before.equals(prefs.getAll()),"Download/preview cancellation never restores locally");
        String oldOverlay=prefs.getString("overlays",""),oldPositions=prefs.getString("overlay_positions",""),selected=prefs.getString("selected_page","");int pageCount=new JSONArray(prefs.getString("pages","[]")).length();
        restoreCloud();click(cloudLabel());click("Accueil");click("Continuer");check(!node("Continuer").isEnabled(),"Cloud has no default replace/append mode");click("Ajouter aux pages existantes (append)");click("Continuer");node("Récapitulatif avant restauration");click("Restaurer");node("Ouvrir les pages ajoutées");click("Fermer");check(new JSONArray(prefs.getString("pages","[]")).length()==pageCount+1,"Cloud pages appended to existing pages");check(oldOverlay.equals(prefs.getString("overlays",""))&&oldPositions.equals(prefs.getString("overlay_positions",""))&&selected.equals(prefs.getString("selected_page","")),"Append preserves overlays, floating positions and selected page");
        File destination=new File(getTargetContext().getFilesDir(),"cloud-ui-test-export.json");IntentFilter filter=new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("application/json");ActivityMonitor monitor=addMonitor(filter,new ActivityResult(Activity.RESULT_OK,new Intent().setData(Uri.fromFile(destination))),true);
        try{
            String frozen=capture();exportScope(false);click("Cloud et fichier local");name("UI dual frozen");Map<String,?> dualBefore=new HashMap<>(prefs.getAll());server.failNext=true;click("Sauvegarder");node("Cloud non confirmé");check(monitor.getHits()==0,"Unverified ACK cannot open local SAF picker");check(dualBefore.equals(prefs.getAll()),"Failed cloud ACK cannot mutate or restore local dashboard");check(new JSONObject(server.attempt(1).getString("document")).getJSONArray("widgets").length()==new JSONObject(frozen).getJSONArray("widgets").length(),"Dual export captured selected dashboard");
            JSONObject first=server.attempt(1);click("Réessayer");waitUploads(3);for(int n=0;n<100&&(!destination.isFile()||destination.length()==0);n++)SystemClock.sleep(100);check(monitor.getHits()==1&&destination.length()>0,"Verified retry starts SAF exactly once");JSONObject retry=server.attempt(2);for(String key:new String[]{"id","name","document","sha256"})check(first.getString(key).equals(retry.getString(key)),"Retry preserves frozen "+key);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream input=new FileInputStream(destination)){byte[] buffer=new byte[4096];int n;while((n=input.read(buffer))!=-1)bytes.write(buffer,0,n);}check(bytes.toString("UTF-8").equals(retry.getString("document")),"Cloud and local SAF contain the identical frozen document");check(dualBefore.equals(prefs.getAll()),"Verified dual export does not restore or mutate dashboard");
        }finally{removeMonitor(monitor);destination.delete();}
    }
    void restorePrefs(SharedPreferences prefs,Map<String,?> original){SharedPreferences.Editor editor=prefs.edit().clear();for(Map.Entry<String,?> e:original.entrySet()){Object v=e.getValue();if(v instanceof String)editor.putString(e.getKey(),(String)v);else if(v instanceof Long)editor.putLong(e.getKey(),(Long)v);else if(v instanceof Integer)editor.putInt(e.getKey(),(Integer)v);else if(v instanceof Boolean)editor.putBoolean(e.getKey(),(Boolean)v);else if(v instanceof Float)editor.putFloat(e.getKey(),(Float)v);else if(v instanceof Set){Set<String> strings=new HashSet<>();for(Object value:(Set<?>)v)strings.add((String)value);editor.putStringSet(e.getKey(),strings);}}editor.commit();}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();SharedPreferences prefs=getTargetContext().getSharedPreferences("dashboard_layout",0);Map<String,?> original=new HashMap<>(prefs.getAll());boolean success=false;
        try{activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();backup=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardBackup");flows(prefs);result.putString("stream","PASS dashboard cloud UI: readonly export, cancellation, preview/append, verified ACK, immutable retry, identical SAF/cloud document\n");success=true;}catch(Throwable e){result.putString("stream","FAIL "+android.util.Log.getStackTraceString(e));}
        finally{if(activity!=null&&originalUi!=null)try{main(()->set(activity,"dashboardBackup",originalUi));}catch(Throwable ignored){}restorePrefs(prefs,original);}
        finish(success?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
