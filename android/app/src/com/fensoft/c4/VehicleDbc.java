package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.util.AtomicFile;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/** Persists source selection and generates the selected reference outside the UI thread. */
public final class VehicleDbc {
    public interface Listener { void onDbcChanged(); }
    private static VehicleDbc instance;
    public static synchronized VehicleDbc getInstance(Context context) {
        if(instance==null)instance=new VehicleDbc(context);
        return instance;
    }
    static final String REVISION="67f7581e7622410efdbb29c7eda3b86982b9b450";
    static final String ARCHIVE_SHA="405cf360b4fcef85391caffd2a142769b4394ef82dc4ad2f7f879ca36717d951";
    static final String BUS="LS.CONF";
    private final Context context;
    private final SharedPreferences preferences;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile Active active;
    private volatile long selectionRevision;
    private volatile boolean busy;
    private volatile String error="";
    private volatile java.lang.ref.WeakReference<Activity> observer=new java.lang.ref.WeakReference<>(null);
    private static final class Active {
        final File file;final String label,details;final DbcCatalogue catalogue;final byte[] raw;
        Active(File file,String label,String details,String dbc) {this.file=file;this.label=label;this.details=details;catalogue=new DbcCatalogue(dbc);raw=dbc.getBytes(StandardCharsets.UTF_8);}
    }
    private VehicleDbc(Context context) {
        this.context=context.getApplicationContext();preferences=this.context.getSharedPreferences("vehicle_dbc",Context.MODE_PRIVATE);
        String remote=preferences.getString("bridge_hash","");
        if(remote.matches("[0-9a-f]{64}"))try{File file=new File(new File(this.context.getFilesDir(),"dbc"),"bridge-"+remote+".dbc");String text=read(new FileInputStream(file));if(!CanWire.sha(text.getBytes(StandardCharsets.UTF_8)).equals(remote))throw new IOException("SHA invalide");active=new Active(file,"DBC ESP / Windows",remote,text);}catch(Exception e){error="Restauration DBC distante impossible : "+e.getMessage();}
        if(!remote.isEmpty()&&active==null&&error.isEmpty())error="Référence DBC mémorisée invalide";
        if(active==null&&remote.isEmpty()){
            busy=true;worker.execute(()->{try{active=loadSelection(preferences.getString("car",""),preferences.getString("version",""),preferences.getString("label","DBC confort embarquée"));selectionRevision++;error="";}catch(Exception e){error="Restauration DBC impossible : "+e.getMessage();}finally{busy=false;changed();}});
        }
    }
    byte[] bridgeBytes()throws IOException {
        // Queue behind initial restoration or an already accepted local selection. No default fallback.
        Future<byte[]> snapshot=worker.submit(()->{Active current=active;if(current==null)throw new IOException(error.isEmpty()?"Aucune DBC sélectionnée disponible":error);return current.raw.clone();});
        try{return snapshot.get(30,TimeUnit.SECONDS);}
        catch(InterruptedException e){snapshot.cancel(false);Thread.currentThread().interrupt();throw new IOException("Chargement DBC interrompu",e);}
        catch(TimeoutException e){snapshot.cancel(false);throw new IOException("Chargement de la DBC sélectionnée trop long",e);}
        catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof IOException)throw (IOException)cause;throw new IOException("Chargement DBC impossible",cause);}
    }
    synchronized void installBridge(byte[] raw,String hash)throws IOException {
        if(!hash.matches("[0-9a-f]{64}")||!CanWire.sha(raw).equals(hash))throw new IOException("SHA DBC invalide");
        String text=new String(raw,StandardCharsets.UTF_8);File directory=new File(context.getFilesDir(),"dbc");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Stockage DBC indisponible");
        File target=new File(directory,"bridge-"+hash+".dbc");Active candidate=new Active(target,"DBC ESP / Windows",hash,text);if(candidate.catalogue.frames==0)throw new IOException("DBC sans message exploitable");write(target,text);
        if(!preferences.edit().putString("bridge_hash",hash).commit())throw new IOException("Sélection DBC non enregistrée");active=candidate;selectionRevision++;error="";changed();
    }
    public void restore(Activity activity,Runnable refresh) {
        observer=new java.lang.ref.WeakReference<>(activity);
        refresh.run();
    }
    public String summary() {
        Active current=active;
        String status=current==null?"Chargement de la DBC…":current.label+" · "+current.catalogue.frames+" trames / "+current.catalogue.signals+" signaux";
        if(busy)status+="\nChargement…";
        if(!error.isEmpty())status+="\n"+error;
        if(!preferences.getString("car","").isEmpty())status+="\n"+DbcUploadSync.status;
        return status;
    }
    public String decorate(String line) {Active current=active;return current==null?line:current.catalogue.decorate(line);}
    public DbcCatalogue catalogue(){Active current=active;return current==null?null:current.catalogue;}
    public long selectionRevision(){return selectionRevision;}
    public String formatLog(String line) {Active current=active;return current==null?DbcCatalogue.formatRaw(line):current.catalogue.formatLog(line);}
    public void settings(Activity activity,LinearLayout parent,Runnable refresh) {
        SettingsUi.status(activity,parent,summary());
        addButton(activity,parent,"Choisir mon véhicule",()->choose(activity,refresh),!busy);
        addButton(activity,parent,"Utiliser la DBC confort embarquée",()->select(activity,"","","DBC confort embarquée",refresh,true),!busy);
        if(!preferences.getString("car","").isEmpty())addButton(activity,parent,"Réessayer l’envoi au backend",()->DbcUploadSync.request(context),!busy);
        addButton(activity,parent,"Détails de la référence",()->{
            Active current=active;if(current!=null)new AlertDialog.Builder(activity).setTitle(current.label).setMessage(current.details+"\n\nRéférence de décodage à valider sur le véhicule.").setPositiveButton("Fermer",null).show();
        },active!=null);
    }
    public void exportSettings(Activity activity,LinearLayout parent){
        addButton(activity,parent,"Exporter la DBC sélectionnée",()->{
            if(active==null)return;
            if(!preferences.edit().putString("export_file",active.file.getName()).commit()){
                Toast.makeText(activity,"Export indisponible : sélection non enregistrée",Toast.LENGTH_LONG).show();return;
            }
            activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"vehicule-confort.dbc"),702);
        },active!=null&&!busy);
    }
    private static void addButton(Activity activity,LinearLayout parent,String label,Runnable action,boolean enabled) {
        SettingsUi.action(activity,parent,label,action,enabled);
    }
    private void choose(Activity activity,Runnable refresh) {
        if(busy)return;busy=true;error="";refresh.run();
        worker.execute(()->{
            try {
                List<PsaDbcConverter.Vehicle> choices;
                try(PsaDbcConverter.ZipRepository repository=new PsaDbcConverter.ZipRepository(archive())) { choices=new PsaDbcConverter(repository,REVISION).vehicles(BUS); }
                busy=false;changed();
                post(activity,()->{
                    refresh.run();
                    LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);
                    EditText search=new EditText(activity);search.setSingleLine(true);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);search.setHint("Rechercher un véhicule (C4, 207…)");layout.addView(search);
                    ListView list=new ListView(activity);layout.addView(list,new LinearLayout.LayoutParams(-1,Math.max(240,(int)(activity.getResources().getDisplayMetrics().heightPixels*0.55))));
                    ArrayAdapter<PsaDbcConverter.Vehicle> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_list_item_1,choices);list.setAdapter(adapter);
                    search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){adapter.getFilter().filter(s);}public void afterTextChanged(android.text.Editable s){}});
                    AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Choisir mon véhicule").setView(layout).setNegativeButton("Annuler",null).create();
                    list.setOnItemClickListener((parent,view,position,id)->{PsaDbcConverter.Vehicle vehicle=adapter.getItem(position);dialog.dismiss();if(vehicle!=null)select(activity,vehicle.car,vehicle.version,vehicle.label,refresh,true);});
                    dialog.show();
                });
            } catch(Exception e) {failed(activity,refresh,e);}
        });
    }
    private Active loadSelection(String car,String version,String label)throws Exception {
        File directory=new File(context.getFilesDir(),"dbc");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Stockage DBC indisponible");
        String key=car.isEmpty()?"embedded-v1":"psa-v1-"+REVISION+"-"+car+"-"+version;
        if(!key.matches("[A-Za-z0-9_.-]+"))throw new IOException("Sélection DBC invalide");
        File target=new File(directory,key+".dbc");File notes=new File(directory,key+".txt");String text,details;
        if(target.isFile()&&notes.isFile()) {text=read(new FileInputStream(target));details=read(new FileInputStream(notes));}
        else {
            if(car.isEmpty()) {
                text=read(context.getAssets().open("dbc/comfort-embedded.dbc"));details="DBC confort embarquée précédente\nPSA-RE "+REVISION+"\nBus "+BUS+"\n0x4A8 : deux variantes exclues car ambiguës.";
            } else {
                try(PsaDbcConverter.ZipRepository repository=new PsaDbcConverter.ZipRepository(archive())) {
                    PsaDbcConverter.Result generated=new PsaDbcConverter(repository,REVISION).generate(car,version,BUS);
                    text=generated.dbc;details="PSA-RE "+REVISION+"\nVéhicule "+car+" / "+version+"\nArchitecture "+generated.architecture+"\nBus "+BUS;
                    for(String warning:generated.warnings)details+="\n"+warning;
                    details+="\nLes transports ISO-TP restent bruts dans la DBC.";
                }
            }
            new DbcCatalogue(text);write(target,text);write(notes,details);
        }
        return new Active(target,label,details,text);
    }
    private void select(Activity activity,String car,String version,String label,Runnable refresh,boolean notify) {
        select(activity,car,version,label,refresh,notify,null);
    }
    boolean selectDashboardPreset(Activity activity,Runnable ready){if(busy)return false;select(activity,"B5","c4","Citroën C4 I (2004–2011)",()->{},true,ready);return true;}
    private void select(Activity activity,String car,String version,String label,Runnable refresh,boolean notify,Runnable ready) {
        if(busy)return;busy=true;error="";
        worker.execute(()->{
            try {
                Active loaded=loadSelection(car,version,label);String text=new String(loaded.raw,StandardCharsets.UTF_8),details=loaded.details;
                if(!car.isEmpty()&&ready==null)try(DbcUploadStore outbox=new DbcUploadStore(context)){outbox.enqueue(label.length()>128?label.substring(0,128):label,details,text);}
                if(!car.isEmpty()&&ready==null)DbcUploadSync.queued(context);
                if(!preferences.edit().remove("bridge_hash").putString("car",car).putString("version",version).putString("label",label).commit())throw new IOException("Sélection non enregistrée");
                if(ready!=null)DashboardConfig.prefs(context).edit().putString("migrated_dbc",loaded.catalogue.fingerprint).apply();
                active=loaded;selectionRevision++;busy=false;
                changed();
                if(!car.isEmpty()&&ready==null)DbcUploadSync.request(context);
                post(activity,()->{if(notify)Toast.makeText(activity,"DBC sélectionnée · "+loaded.catalogue.frames+" trames",Toast.LENGTH_SHORT).show();if(ready!=null)ready.run();});
            } catch(Exception e) {failed(activity,refresh,e);}
        });
        if(notify)refresh.run();
    }
    public void export(Activity activity,android.net.Uri destination) {
        // Resolve inside the queue: a restored SAF result may precede DBC restoration.
        final String selectedFile=preferences.getString("export_file","");
        worker.execute(()->{
            try {
                File source;
                if(!selectedFile.isEmpty()&&selectedFile.matches("[A-Za-z0-9_.-]+\\.dbc"))source=new File(new File(context.getFilesDir(),"dbc"),selectedFile);
                else {Active current=active;if(current==null)throw new IOException("Aucune DBC disponible");source=current.file;}
                try(InputStream input=new FileInputStream(source);OutputStream output=context.getContentResolver().openOutputStream(destination)) {
                    if(output==null)throw new IOException("Destination indisponible");copy(input,output);
                }
                preferences.edit().remove("export_file").apply();
                post(activity,()->Toast.makeText(activity,"DBC exportée",Toast.LENGTH_SHORT).show());
            }catch(Exception e){post(activity,()->Toast.makeText(activity,"Export impossible : "+e.getMessage(),Toast.LENGTH_LONG).show());}
        });
    }
    private File archive() throws IOException,NoSuchAlgorithmException {
        File file=new File(context.getCacheDir(),"psa-re-"+REVISION+".zip");if(file.isFile())return file;
        AtomicFile destination=new AtomicFile(file);FileOutputStream stream=destination.startWrite();
        try(InputStream input=context.getAssets().open("psa-re.zip")) {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[32768];int n;
            while((n=input.read(buffer))!=-1){digest.update(buffer,0,n);stream.write(buffer,0,n);}
            StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!ARCHIVE_SHA.equals(hash.toString()))throw new IOException("Archive PSA-RE incorrecte");
            destination.finishWrite(stream);return file;
        }catch(IOException|RuntimeException|NoSuchAlgorithmException e){destination.failWrite(stream);throw e;}
    }
    private static String read(InputStream input) throws IOException {try(InputStream stream=input;ByteArrayOutputStream bytes=new ByteArrayOutputStream()){copy(stream,bytes);return new String(bytes.toByteArray(),StandardCharsets.UTF_8);}}
    private static void copy(InputStream input,OutputStream output)throws IOException {byte[] buffer=new byte[16384];int n;while((n=input.read(buffer))!=-1)output.write(buffer,0,n);}
    private static void write(File file,String content)throws IOException {
        AtomicFile atomic=new AtomicFile(file);FileOutputStream stream=atomic.startWrite();
        try {stream.write(content.getBytes(StandardCharsets.UTF_8));atomic.finishWrite(stream);}catch(IOException|RuntimeException e){atomic.failWrite(stream);throw e;}
    }
    private void failed(Activity activity,Runnable refresh,Exception e) {busy=false;error="Chargement impossible : "+e.getMessage();changed();post(activity,()->Toast.makeText(activity,error,Toast.LENGTH_LONG).show());}
    private void changed() {Activity activity=observer.get();if(activity!=null)post(activity,()->{if(activity instanceof Listener)((Listener)activity).onDbcChanged();});}
    public void backendChanged(){changed();}
    private static void post(Activity activity,Runnable action) {activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed())action.run();});}
    public void close(Activity activity) {if(observer.get()==activity)observer.clear();}
}
