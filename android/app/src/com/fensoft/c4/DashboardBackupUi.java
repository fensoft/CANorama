package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.*;
import org.json.*;

/** Unified file/cloud actions. Both sources use the same validated restore preview. */
final class DashboardBackupUi {
    static final int EXPORT=740,IMPORT=741;private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    interface Host {boolean editing();void enableEditing();void refreshed();}
    private final Activity a;private final Host host;private final DashboardCloudUi cloud;
    DashboardBackupUi(Activity a,Host host){this(a,host,DashboardCloudClient::new);}
    DashboardBackupUi(Activity a,Host host,DashboardCloudUi.Factory factory){this.a=a;this.host=host;cloud=new DashboardCloudUi(a,host,factory,document->chooseItems(document,"Cloud"));}
    void settings(LinearLayout form){
        DashboardEditor.label(a,form,"Sauvegardez ou restaurez uniquement la configuration d’affichage : pages et widgets, overlays, signaux favoris. Les modèles embarqués sont disponibles hors connexion.");
        if(!host.editing())DashboardEditor.label(a,form,"Les actions de restauration sont verrouillées hors du mode Disposition. Activez-le ci-dessous pour les utiliser.");
        if(!host.editing())SettingsUi.action(a,form,"Activer le mode Disposition",host::enableEditing);
        SettingsUi.action(a,form,"Sauvegarder",this::chooseExport);
        SettingsUi.action(a,form,"Restaurer",this::chooseRestore,host.editing());
        if(DashboardConfig.prefs(a).contains("previous_backup"))SettingsUi.action(a,form,"Annuler la dernière restauration",()->{try{DashboardBackup.Document previous=DashboardBackup.parse(DashboardConfig.prefs(a).getString("previous_backup",""));undo(previous);}catch(Exception e){failure(e);}},host.editing());
    }
    private void chooseExport(){
        boolean[] selected={true,true,true};AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Que voulez-vous sauvegarder ?").setMultiChoiceItems(new String[]{"Pages et widgets","Overlays","Signaux favoris"},selected,(d,index,checked)->{selected[index]=checked;((AlertDialog)d).getButton(-1).setEnabled(selected[0]||selected[1]||selected[2]);}).setNegativeButton("Annuler",null).setPositiveButton("Continuer",(d,w)->chooseDestination(selected[0],selected[1],selected[2])).create();DashboardEditor.show(a,dialog,620);
    }
    private void chooseDestination(boolean pages,boolean overlays,boolean favorites){try{DashboardBackup.Document snapshot=DashboardBackup.select(DashboardBackup.capture(a),pages,overlays,favorites);new AlertDialog.Builder(a).setTitle("Où sauvegarder ?").setItems(new String[]{"Fichier local","Cloud","Cloud et fichier local"},(d,index)->{if(index==0)export(snapshot);else cloud.save(snapshot,index==2?()->export(snapshot):null);}).setNegativeButton("Annuler",null).show();}catch(Exception error){failure(error);}}
    private void chooseRestore(){if(!host.editing())return;new AlertDialog.Builder(a).setTitle("Depuis quelle source ?").setItems(new String[]{"Fichier local","Cloud","Modèles"},(d,index)->{if(!host.editing())return;if(index==2)presets();else if(index==1)cloud.restore();else a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/json","application/octet-stream","text/plain"}),IMPORT);}).setNegativeButton("Annuler",null).show();}
    private File pending(){return new File(a.getFilesDir(),"dashboard-export-pending.json");}
    private void export(DashboardBackup.Document snapshot){
        try{
            // Freeze the snapshot before launching the picker, and retain it over activity recreation.
            byte[] bytes=snapshot.encode().getBytes(StandardCharsets.UTF_8);android.util.AtomicFile file=new android.util.AtomicFile(pending());FileOutputStream stream=file.startWrite();try{stream.write(bytes);file.finishWrite(stream);}catch(Exception e){file.failWrite(stream);throw e;}
            String stamp=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",java.util.Locale.ROOT).format(new java.util.Date());
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"canorama-tableau-de-bord-"+stamp+".json"),EXPORT);
        }catch(Exception e){failure(e);}
    }
    boolean result(int request,int result,Intent data){
        if(request!=EXPORT&&request!=IMPORT)return false;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null){if(request==EXPORT)pending().delete();return true;}
        Uri uri=data.getData();IO.execute(()->{try{
            if(request==EXPORT){try(InputStream input=new FileInputStream(pending());OutputStream output=a.getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException("Destination indisponible");byte[] bytes=new byte[8192];int count;while((count=input.read(bytes))!=-1)output.write(bytes,0,count);}pending().delete();post(()->Toast.makeText(a,"Sélection sauvegardée",Toast.LENGTH_LONG).show());}
            else{DashboardBackup.Document document;try(InputStream input=a.getContentResolver().openInputStream(uri)){document=DashboardBackup.read(input);}post(()->chooseItems(document,"Fichier local"));}
        }catch(Exception e){post(()->failure(e));}});return true;
    }
    private void presets(){
        IO.execute(()->{try{DashboardBackup.Document doc=C4DashboardProfiles.load(a);post(()->preview(doc,true));}catch(Exception e){post(()->failure(e));}});
    }
    void preview(DashboardBackup.Document doc,boolean preset){chooseItems(doc,preset?"Modèles":"Fichier local");}
    private static final class Selection {
        final DashboardBackup.Document doc;final String source;final Set<String> pages=new LinkedHashSet<>(),overlays=new LinkedHashSet<>();boolean favorites,emptyOverlays;int mode=-1;
        Selection(DashboardBackup.Document doc,String source){this.doc=doc;this.source=source;}
        boolean any(){return !pages.isEmpty()||!overlays.isEmpty()||favorites||emptyOverlays;}
        DashboardBackup.Document selected(){return DashboardBackup.select(doc,pages,overlays,favorites,emptyOverlays);}
    }
    private void chooseItems(DashboardBackup.Document doc,String source){if(host.editing())chooseItems(new Selection(doc,source));}
    private void chooseItems(Selection state){
        DashboardBackup.Document doc=state.doc;LinearLayout form=DashboardEditor.form(a);
        DashboardEditor.label(a,form,state.source+" · "+doc.name+"\nRestauration d’affichage uniquement. Aucun changement de DBC, d’association CAN/KEY ou de réglage d’intégration.");
        if(!doc.description.isEmpty())DashboardEditor.label(a,form,doc.description);
        EditText search=new EditText(a);search.setSingleLine(true);search.setHint("Rechercher une page…");search.setContentDescription("Rechercher une page");search.setTextColor(ThemeUi.current(a).text);search.setVisibility(doc.hasPages?android.view.View.VISIBLE:android.view.View.GONE);form.addView(search);
        TextView count=SettingsUi.label(a,"",14,ThemeUi.current(a).muted);form.addView(count);
        LinearLayout families=new LinearLayout(a);families.setOrientation(LinearLayout.VERTICAL);form.addView(families);
        LinearLayout rows=new LinearLayout(a);rows.setOrientation(LinearLayout.VERTICAL);form.addView(rows);
        final Map<String,CheckBox> pageChecks=new LinkedHashMap<>(),overlayChecks=new LinkedHashMap<>();final Map<String,android.view.View> pageRows=new HashMap<>();
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Choisir quoi restaurer").setView(DashboardEditor.scroll(a,form)).setNegativeButton("Annuler",null).setPositiveButton("Continuer",null).create();
        Runnable refresh=()->{count.setText(state.pages.size()+" page(s) · "+state.overlays.size()+" overlay(s) · "+(state.favorites?doc.favorites.length():0)+" favori(s) sélectionnés");if(dialog.getButton(-1)!=null)dialog.getButton(-1).setEnabled(host.editing()&&state.any());};
        if(doc.hasPages){
            for(String family:new String[]{"Essentielles","Confort","Audio","Trajets"})SettingsUi.action(a,families,family,()->{for(int n=0;n<doc.pages.length();n++){JSONObject p=doc.pages.optJSONObject(n);if(family.equals(family(p)))pageChecks.get(p.optString("id")).setChecked(true);}});
            SettingsUi.action(a,families,"Tout sélectionner",()->{for(CheckBox box:pageChecks.values())box.setChecked(true);});
            SettingsUi.action(a,families,"Tout désélectionner",()->{for(CheckBox box:pageChecks.values())box.setChecked(false);});
            DashboardEditor.label(a,rows,"Pages et widgets");
            for(int n=0;n<doc.pages.length();n++){
                JSONObject page=doc.pages.optJSONObject(n);String id=page.optString("id"),title=page.optString("title");int widgets=0;for(DashboardLayout.Item item:doc.widgets)if(item.page.equals(id))widgets++;
                LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);rows.addView(row);pageRows.put(id,row);
                CheckBox box=choice(row,title+" · "+widgets+" widget(s)"+(page.optBoolean("equipment")?" · Selon équipement":""),state.pages.contains(id),true);box.setContentDescription(title);pageChecks.put(id,box);
                box.setOnCheckedChangeListener((v,checked)->{if(checked)state.pages.add(id);else state.pages.remove(id);refresh.run();});
                SettingsUi.action(a,row,"Détails · "+title,()->details(doc,id,null));
            }
        }
        if(doc.hasOverlays){
            DashboardEditor.label(a,form,"Overlays · choix individuels, indépendants des pages");
            if(doc.overlays.isEmpty()){CheckBox empty=choice(form,"Overlays vides · autoriser leur effacement en mode remplacer",state.emptyOverlays,true);empty.setOnCheckedChangeListener((v,checked)->{state.emptyOverlays=checked;refresh.run();});}
            for(DashboardLayout.Item overlay:doc.overlays){CheckBox box=choice(form,overlay.title,state.overlays.contains(overlay.id),true);box.setContentDescription("Overlay · "+overlay.title);overlayChecks.put(overlay.id,box);box.setOnCheckedChangeListener((v,checked)->{if(checked)state.overlays.add(overlay.id);else state.overlays.remove(overlay.id);refresh.run();});SettingsUi.action(a,form,"Détails overlay · "+overlay.title,()->details(doc,null,overlay));}
        }
        if(doc.hasFavorites){CheckBox favorites=choice(form,"Signaux favoris · "+doc.favorites.length(),state.favorites,true);favorites.setContentDescription("Signaux favoris");favorites.setOnCheckedChangeListener((v,checked)->{state.favorites=checked;refresh.run();});}
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int before,int after){}public void onTextChanged(CharSequence s,int start,int before,int after){String query=s.toString().toLowerCase(Locale.ROOT);for(int n=0;n<doc.pages.length()&&doc.hasPages;n++){JSONObject p=doc.pages.optJSONObject(n);pageRows.get(p.optString("id")).setVisibility((p.optString("title")+" "+family(p)).toLowerCase(Locale.ROOT).contains(query)?android.view.View.VISIBLE:android.view.View.GONE);}}public void afterTextChanged(android.text.Editable e){}});
        dialog.setOnShowListener(d->{refresh.run();dialog.getButton(-1).setOnClickListener(v->{if(host.editing()&&state.any()){dialog.dismiss();chooseMode(state);}});});DashboardEditor.show(a,dialog,760);
    }
    private static String family(JSONObject page){String family=page.optString("family",page.optString("group"));if(!family.isEmpty())return family;String title=page.optString("title");if(Arrays.asList("Conduite","Économie","Alertes","Confort et stationnement").contains(title))return "Essentielles";if(title.contains("Parcours")||title.contains("consommation"))return "Trajets";if(title.contains("Audio")||title.contains("Radio")||title.contains("CD")||title.contains("USB")||title.contains("Téléphone")||title.contains("lecture"))return "Audio";return "Confort";}
    private void details(DashboardBackup.Document doc,String page,DashboardLayout.Item overlay){
        StringBuilder text=new StringBuilder();if(overlay!=null){describe(text,overlay);text.append("\nDéclencheur : ").append(human(DashboardEditor.TRIGGERS,DashboardEditor.TRIGGER_NAMES,overlay.trigger));if(overlay.trigger.equals("change"))text.append("\nDurée : ").append(overlay.seconds).append(" s après le dernier changement");text.append("\nPriorité : ").append(overlay.priority).append("\nPosition : ").append(human(DashboardEditor.POSITIONS,DashboardEditor.POSITION_NAMES,overlay.position));if(!overlay.condition.isEmpty())text.append("\nCondition : ").append(OverlayConditions.describe(overlay.condition));}
        else for(DashboardLayout.Item item:doc.widgets)if(item.page.equals(page))describe(text,item);
        if(text.length()==0)text.append("Page sans widget.");new AlertDialog.Builder(a).setTitle("Aperçu du contenu").setMessage(text.toString()).setPositiveButton("Fermer",null).show();
    }
    private static String human(String[] keys,String[] names,String key){for(int n=0;n<keys.length;n++)if(keys[n].equals(key))return names[n];return "Personnalisé";}
    private void describe(StringBuilder text,DashboardLayout.Item item){text.append("• ").append(item.title).append("\n");if(!item.source.key.isEmpty())describeSource(text,item.source,item.title);for(Map.Entry<String,DashboardLayout.Source> input:item.inputs.entrySet()){String key=input.getKey();String label=key.equals("trigger")?"Déclenchement":C4Widgets.isPanel(item.type)?C4Widgets.label(item.type,key):PortablePanels.isPanel(item.type)?PortablePanels.label(item.type,key):"Valeur associée";describeSource(text,input.getValue(),label);}}
    private void describeSource(StringBuilder text,DashboardLayout.Source source,String fallback){text.append("  ").append(source.label.isEmpty()?fallback:source.label).append(source.key.isEmpty()?" · source non associée":"");if(!source.unit.isEmpty()&&!source.unit.equals("auto"))text.append(" · ").append(source.unit);text.append("\n");}
    private void chooseMode(Selection state){
        LinearLayout form=DashboardEditor.form(a);DashboardEditor.label(a,form,"Un même mode s’applique à toutes les sections choisies. Les sections non choisies restent inchangées.");RadioGroup modes=new RadioGroup(a);modes.setOrientation(RadioGroup.VERTICAL);form.addView(modes);
        RadioButton replace=new RadioButton(a);replace.setId(android.view.View.generateViewId());replace.setText("Tout remplacer");replace.setTextColor(ThemeUi.current(a).text);modes.addView(replace);
        RadioButton append=new RadioButton(a);append.setId(android.view.View.generateViewId());append.setText(state.pages.isEmpty()?"Ajouter aux éléments existants":"Ajouter aux pages existantes (append)");append.setTextColor(ThemeUi.current(a).text);modes.addView(append);
        if(state.mode>=0)modes.check(state.mode==1?append.getId():replace.getId());
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Choisir l’action").setView(form).setNegativeButton("Retour",(d,w)->chooseItems(state)).setNeutralButton("Annuler",null).setPositiveButton("Continuer",null).create();
        modes.setOnCheckedChangeListener((g,id)->{state.mode=id==append.getId()?1:0;if(dialog.getButton(-1)!=null)dialog.getButton(-1).setEnabled(host.editing());});
        dialog.setOnShowListener(d->{dialog.getButton(-1).setEnabled(host.editing()&&state.mode>=0);dialog.getButton(-1).setOnClickListener(v->{if(host.editing()&&state.mode>=0){try{DashboardBackup.Document selected=state.selected();DashboardBackup.Document current=DashboardBackup.capture(a);DashboardBackup.Document result=DashboardBackup.compose(current,selected,selected.hasPages,selected.hasOverlays,state.mode==1,selected.hasFavorites,state.mode==1);if(selected.hasPages&&result.pages.length()>DashboardLayout.MAX_PAGES)throw new IllegalArgumentException("Limite de "+DashboardLayout.MAX_PAGES+" pages : réduisez la sélection.");dialog.dismiss();confirm(state,current,selected,result);}catch(Exception e){failure(e);}}});});DashboardEditor.show(a,dialog,620);
    }
    private void confirm(Selection state,DashboardBackup.Document current,DashboardBackup.Document selected,DashboardBackup.Document result){
        boolean append=state.mode==1;DbcCatalogue dbc=VehicleDbc.getInstance(a).catalogue();int incompatible=DashboardBackup.withoutObsolete(selected).incompatible(dbc==null?"":dbc.fingerprint);
        StringBuilder text=new StringBuilder(state.source+" · "+state.doc.name+"\nAction : "+(append?"Ajouter (append)":"Tout remplacer")+"\n\n");
        if(selected.hasPages){text.append("Pages choisies : ").append(selected.pages.length()).append(" · ").append(selected.widgets.size()).append(" widget(s)\n");for(int n=0;n<selected.pages.length();n++){String title=DashboardPages.title(selected.pages,n),finalTitle=DashboardPages.title(result.pages,(append?current.pages.length():0)+n);text.append("• ").append(title);if(!title.equals(finalTitle))text.append(" → ").append(finalTitle);text.append("\n");}text.append(current.pages.length()).append(" page(s), ").append(current.widgets.size()).append(" widget(s) actuels ").append(append?"conservés":"supprimés").append(".\n");}
        else text.append("Pages et widgets actuels conservés.\n");
        text.append(selected.hasOverlays?(append?"Overlays : "+current.overlays.size()+" conservés, "+DashboardBackup.withoutObsolete(selected).overlays.size()+" ajoutés.":"Overlays : "+current.overlays.size()+" remplacés par "+DashboardBackup.withoutObsolete(selected).overlays.size()+" (effacement si zéro)."):"Overlays actuels conservés.").append("\n");
        text.append(selected.hasFavorites?(append?"Favoris fusionnés et dédupliqués ; noms locaux conservés.":"Favoris actuels remplacés (effacement si zéro)."):"Favoris actuels conservés.").append(" ").append(result.favorites.length()).append(" favori(s) au total.\n");
        text.append("Éléments obsolètes du Centre retirés de la sélection : ").append(DashboardBackup.obsoleteCount(selected)).append(".\n");
        text.append(incompatible==0?"Références DBC sélectionnées compatibles.":incompatible+" référence(s) DBC différente(s) : sources indisponibles, préparation hors ligne possible. Aucune bascule ou réassociation automatique.").append("\n");
        text.append("Total final : ").append(result.pages.length()).append(" page(s) / ").append(DashboardLayout.MAX_PAGES).append(" · ").append(result.overlays.size()).append(" overlays / 64.\nL’état précédent restera disponible dans Annuler la dernière restauration.");
        new AlertDialog.Builder(a).setTitle("Récapitulatif avant restauration").setMessage(text.toString()).setNegativeButton("Annuler",null).setNeutralButton("Retour",(d,w)->chooseMode(state)).setPositiveButton("Restaurer",(d,w)->{if(!host.editing())return;try{
            DashboardBackup.restore(a,selected,selected.hasPages,selected.hasOverlays,append,selected.hasFavorites,append);host.refreshed();
            if(append&&selected.hasPages){new AlertDialog.Builder(a).setTitle("Sélection restaurée").setMessage("La page actuelle est conservée.").setNegativeButton("Fermer",null).setPositiveButton("Ouvrir les pages ajoutées",(notice,button)->{JSONArray pages=DashboardPages.load(a);if(current.pages.length()<pages.length())DashboardConfig.prefs(a).edit().putString("selected_page",DashboardPages.id(pages,current.pages.length())).apply();host.refreshed();}).show();}else Toast.makeText(a,"Sélection restaurée",Toast.LENGTH_LONG).show();
        }catch(Exception e){failure(e);}}).show();
    }
    private void undo(DashboardBackup.Document previous){new AlertDialog.Builder(a).setTitle("Annuler la dernière restauration").setMessage("Rétablir exactement les pages, overlays et favoris de l’état précédent. La DBC et les autres données ne sont pas modifiées.").setNegativeButton("Annuler",null).setPositiveButton("Restaurer",(d,w)->{if(!host.editing())return;try{DashboardBackup.restoreSnapshot(a,previous);host.refreshed();}catch(Exception e){failure(e);}}).show();}
    private CheckBox choice(LinearLayout parent,String name,boolean checked,boolean available){CheckBox box=new CheckBox(a);box.setText(name+(available?"":" · absent du fichier"));box.setContentDescription(name);box.setTextColor(ThemeUi.current(a).text);box.setChecked(checked);box.setEnabled(available);parent.addView(box);return box;}
    private void failure(Exception e){new AlertDialog.Builder(a).setTitle("Sauvegarde / restauration impossible").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Fermer",null).show();}
    private void post(Runnable action){a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing())action.run();});}
}
