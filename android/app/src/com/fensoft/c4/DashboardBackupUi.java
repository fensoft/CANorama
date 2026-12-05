package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Storage Access Framework integration; no broad storage permission and no network calls. */
final class DashboardBackupUi {
    static final int EXPORT=740,IMPORT=741;private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    interface Host {boolean editing();void enableEditing();void refreshed();}
    private final Activity a;private final Host host;
    DashboardBackupUi(Activity a,Host host){this.a=a;this.host=host;}
    void settings(LinearLayout form){
        DashboardEditor.label(a,form,"Choisissez les pages avec leurs widgets et/ou les overlays. Les profils C4 I et l’annulation des restaurations sont regroupés ici.");
        if(!host.editing())DashboardEditor.label(a,form,"Les actions de restauration sont verrouillées hors du mode Disposition. Activez-le ci-dessous pour les utiliser.");
        if(!host.editing())SettingsUi.action(a,form,"Activer le mode Disposition",host::enableEditing);
        SettingsUi.action(a,form,"Sauvegarder",this::chooseExport);
        SettingsUi.action(a,form,"Restaurer un fichier",()->a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/json","application/octet-stream","text/plain"}),IMPORT),host.editing());
        SettingsUi.action(a,form,"Profils C4 I",this::presets,host.editing());
        if(DashboardConfig.prefs(a).contains("previous_backup"))SettingsUi.action(a,form,"Annuler la dernière restauration",()->{try{DashboardBackup.Document previous=DashboardBackup.parse(DashboardConfig.prefs(a).getString("previous_backup",""));preview(previous,false,previous.hasPages,previous.hasOverlays,0);}catch(Exception e){failure(e);}},host.editing());
    }
    private void chooseExport(){
        boolean[] selected={true,true};AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Que voulez-vous sauvegarder ?").setMultiChoiceItems(new String[]{"Pages et widgets","Overlays"},selected,(d,index,checked)->{selected[index]=checked;((AlertDialog)d).getButton(-1).setEnabled(selected[0]||selected[1]);}).setNegativeButton("Annuler",null).setPositiveButton("Continuer",(d,w)->export(selected[0],selected[1])).create();DashboardEditor.show(a,dialog,620);
    }
    private File pending(){return new File(a.getFilesDir(),"dashboard-export-pending.json");}
    private void export(boolean pages,boolean overlays){
        try{
            // Freeze the snapshot before launching the picker, and retain it over activity recreation.
            byte[] bytes=DashboardBackup.select(DashboardBackup.capture(a),pages,overlays).encode().getBytes(StandardCharsets.UTF_8);android.util.AtomicFile file=new android.util.AtomicFile(pending());FileOutputStream stream=file.startWrite();try{stream.write(bytes);file.finishWrite(stream);}catch(Exception e){file.failWrite(stream);throw e;}
            String stamp=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",java.util.Locale.ROOT).format(new java.util.Date());
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"canorama-tableau-de-bord-"+stamp+".json"),EXPORT);
        }catch(Exception e){failure(e);}
    }
    boolean result(int request,int result,Intent data){
        if(request!=EXPORT&&request!=IMPORT)return false;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null){if(request==EXPORT)pending().delete();return true;}
        Uri uri=data.getData();IO.execute(()->{try{
            if(request==EXPORT){try(InputStream input=new FileInputStream(pending());OutputStream output=a.getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException("Destination indisponible");byte[] bytes=new byte[8192];int count;while((count=input.read(bytes))!=-1)output.write(bytes,0,count);}pending().delete();post(()->Toast.makeText(a,"Sélection sauvegardée",Toast.LENGTH_LONG).show());}
            else{DashboardBackup.Document document;try(InputStream input=a.getContentResolver().openInputStream(uri)){document=DashboardBackup.read(input);}post(()->preview(document,false));}
        }catch(Exception e){post(()->failure(e));}});return true;
    }
    private void presets(){
        String[] names=C4DashboardProfiles.NAMES;new AlertDialog.Builder(a).setTitle("Citroën C4 I · profils prêts à restaurer").setItems(names,(dialog,which)->IO.execute(()->{try{DashboardBackup.Document doc=C4DashboardProfiles.load(a,which);post(()->preview(doc,true));}catch(Exception e){post(()->failure(e));}})).setNegativeButton("Annuler",null).show();
    }
    void preview(DashboardBackup.Document doc,boolean preset){preview(doc,preset,doc.hasPages,doc.hasOverlays,-1);}
    private void preview(DashboardBackup.Document doc,boolean preset,boolean includePages,boolean includeOverlays,int mode){
        DbcCatalogue active=VehicleDbc.getInstance(a).catalogue();String fingerprint=active==null?"":active.fingerprint;boolean selectC4=preset&&doc.incompatible(fingerprint)>0;
        LinearLayout form=DashboardEditor.form(a);DashboardEditor.label(a,form,(doc.hasPages?doc.pages.length():0)+" page(s) · "+doc.widgets.size()+" widget(s) · "+doc.overlays.size()+" overlay(s)");
        if(!doc.description.isEmpty()){TextView description=SettingsUi.label(a,doc.description,14,ThemeUi.current(a).muted);description.setMaxLines(3);description.setEllipsize(android.text.TextUtils.TruncateAt.END);form.addView(description);}
        CheckBox pages=choice(form,"Pages et widgets",includePages&&doc.hasPages,doc.hasPages),overlays=choice(form,"Overlays",includeOverlays&&doc.hasOverlays,doc.hasOverlays);
        RadioGroup modes=new RadioGroup(a);modes.setOrientation(RadioGroup.VERTICAL);form.addView(modes);
        RadioButton replace=new RadioButton(a);replace.setId(android.view.View.generateViewId());replace.setText("Tout remplacer");replace.setTextColor(ThemeUi.current(a).text);replace.setContentDescription("Tout remplacer");modes.addView(replace);
        RadioButton append=new RadioButton(a);append.setId(android.view.View.generateViewId());append.setText("Ajouter aux pages existantes");append.setTextColor(ThemeUi.current(a).text);append.setContentDescription("Ajouter aux pages existantes");modes.addView(append);
        if(mode>=0)modes.check(mode==1?append.getId():replace.getId());
        TextView summary=SettingsUi.label(a,"",14,ThemeUi.current(a).muted);summary.setPadding(0,SettingsUi.dp(a,8),0,SettingsUi.dp(a,8));form.addView(summary);
        if(selectC4)DashboardEditor.label(a,form,"La DBC C4 I doit d’abord être sélectionnée. Après chargement, vous confirmerez à nouveau la restauration.");
        else if(doc.incompatible(fingerprint)>0)DashboardEditor.label(a,form,"Les sources d’une autre DBC resteront indisponibles jusqu’à la sélection de leur référence. Aucune réassociation automatique.");
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(doc.name).setView(DashboardEditor.scroll(a,form)).setNegativeButton("Annuler",null).setPositiveButton(selectC4?"Sélectionner DBC C4 I":"Restaurer",null).create();
        Runnable refresh=()->{
            modes.setVisibility(pages.isChecked()?android.view.View.VISIBLE:android.view.View.GONE);boolean add=pages.isChecked()&&modes.getCheckedRadioButtonId()==append.getId();
            String effect=!pages.isChecked()&&!overlays.isChecked()?"Choisissez au moins un élément à restaurer.":!pages.isChecked()?"Seuls les overlays seront remplacés. Les pages et leurs widgets sont conservés.":modes.getCheckedRadioButtonId()==-1?"Choisissez : tout remplacer ou ajouter aux pages existantes.":add?"Les pages sélectionnées seront ajoutées après les pages actuelles. "+(overlays.isChecked()?"Les overlays seront également ajoutés, sans retirer les actuels.":"Les overlays actuels sont conservés."):"Toutes les pages actuelles et leurs widgets seront remplacés. "+(overlays.isChecked()?"Les overlays seront aussi remplacés.":"Les overlays actuels sont conservés.");
            summary.setText(effect+"\nL’état précédent restera disponible dans Annuler la dernière restauration.");
            dialog.getButton(-1).setEnabled(host.editing()&&(pages.isChecked()||overlays.isChecked())&&(!pages.isChecked()||modes.getCheckedRadioButtonId()!=-1));
        };
        pages.setOnCheckedChangeListener((v,checked)->refresh.run());overlays.setOnCheckedChangeListener((v,checked)->refresh.run());modes.setOnCheckedChangeListener((v,id)->refresh.run());
        dialog.setOnShowListener(d->{refresh.run();dialog.getButton(-1).setOnClickListener(v->{
            boolean wantPages=pages.isChecked(),wantOverlays=overlays.isChecked();int selectedMode=modes.getCheckedRadioButtonId()==append.getId()?1:0;
            if(!host.editing()||!wantPages&&!wantOverlays||wantPages&&modes.getCheckedRadioButtonId()==-1)return;
            Runnable restore=()->{try{DbcCatalogue current=VehicleDbc.getInstance(a).catalogue();if(preset&&(current==null||DashboardBackup.select(doc,wantPages,wantOverlays).incompatible(current.fingerprint)>0))throw new IOException("La DBC sélectionnée ne correspond pas au profil C4 I");DashboardBackup.restore(a,doc,wantPages,wantOverlays,wantPages&&selectedMode==1);host.refreshed();Toast.makeText(a,"Sélection restaurée",Toast.LENGTH_LONG).show();}catch(Exception e){failure(e);}};
            dialog.dismiss();if(selectC4){if(!VehicleDbc.getInstance(a).selectDashboardPreset(a,()->{DbcCatalogue selected=VehicleDbc.getInstance(a).catalogue();if(selected==null||DashboardBackup.select(doc,wantPages,wantOverlays).incompatible(selected.fingerprint)>0)failure(new IOException("La référence C4 I chargée ne correspond pas à ce profil"));else preview(doc,true,wantPages,wantOverlays,selectedMode);}))Toast.makeText(a,"Attendez la fin du chargement DBC",Toast.LENGTH_LONG).show();}else restore.run();
        });});DashboardEditor.show(a,dialog,760);
    }
    private CheckBox choice(LinearLayout parent,String name,boolean checked,boolean available){CheckBox box=new CheckBox(a);box.setText(name+(available?"":" · absent du fichier"));box.setContentDescription(name);box.setTextColor(ThemeUi.current(a).text);box.setChecked(checked);box.setEnabled(available);parent.addView(box);return box;}
    private void failure(Exception e){new AlertDialog.Builder(a).setTitle("Sauvegarde / restauration impossible").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Fermer",null).show();}
    private void post(Runnable action){a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing())action.run();});}
}
