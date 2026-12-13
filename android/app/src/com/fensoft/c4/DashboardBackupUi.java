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
        saveSettings(form);
        restoreSettings(form);
    }
    void saveSettings(LinearLayout form){
        DashboardEditor.label(a,form,I18n.t("Sauvegardez ou restaurez uniquement la configuration d’affichage : pages et widgets, overlays, signaux favoris. Les modèles embarqués sont disponibles hors connexion."));
        SettingsUi.action(a,form,I18n.t("Sauvegarder"),this::chooseExport);
    }
    void restoreSettings(LinearLayout form){
        DashboardEditor.label(a,form,I18n.t("Restauration d’affichage uniquement. Aucun changement de DBC, d’association CAN/KEY ou de réglage d’intégration."));
        if(!host.editing())DashboardEditor.label(a,form,I18n.t("Les actions de restauration sont verrouillées hors du mode Disposition. Activez-le ci-dessous pour les utiliser."));
        if(!host.editing())SettingsUi.action(a,form,I18n.t("Activer le mode Disposition"),host::enableEditing);
        SettingsUi.action(a,form,I18n.t("Restaurer"),this::chooseRestore,host.editing());
        if(DashboardConfig.prefs(a).contains("previous_backup"))SettingsUi.action(a,form,I18n.t("Annuler la dernière restauration"),()->{try{DashboardBackup.Document previous=DashboardBackup.parse(DashboardConfig.prefs(a).getString("previous_backup",""));undo(previous);}catch(Exception e){failure(e);}},host.editing());
    }
    private void chooseExport(){
        boolean[] selected={true,true,true};AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Que voulez-vous sauvegarder ?")).setMultiChoiceItems(new String[]{I18n.t("Pages et widgets"),I18n.t("Overlays"),I18n.t("Signaux favoris")},selected,(d,index,checked)->{selected[index]=checked;((AlertDialog)d).getButton(-1).setEnabled(selected[0]||selected[1]||selected[2]);}).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Continuer"),(d,w)->chooseDestination(selected[0],selected[1],selected[2])).create();DashboardEditor.show(a,dialog,620);
    }
    private void chooseDestination(boolean pages,boolean overlays,boolean favorites){try{DashboardBackup.Document snapshot=DashboardBackup.select(DashboardBackup.capture(a),pages,overlays,favorites);new AlertDialog.Builder(a).setTitle(I18n.t("Où sauvegarder ?")).setItems(new String[]{I18n.t("Fichier local"),I18n.t("Cloud"),I18n.t("Cloud et fichier local")},(d,index)->{if(index==0)export(snapshot);else cloud.save(snapshot,index==2?()->export(snapshot):null);}).setNegativeButton(I18n.t("Annuler"),null).show();}catch(Exception error){failure(error);}}
    private void chooseRestore(){if(!host.editing())return;new AlertDialog.Builder(a).setTitle(I18n.t("Depuis quelle source ?")).setItems(new String[]{I18n.t("Fichier local"),I18n.t("Cloud"),I18n.t("Modèles")},(d,index)->{if(!host.editing())return;if(index==2)presets();else if(index==1)cloud.restore();else a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/json","application/octet-stream","text/plain"}),IMPORT);}).setNegativeButton(I18n.t("Annuler"),null).show();}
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
            if(request==EXPORT){try(InputStream input=new FileInputStream(pending());OutputStream output=a.getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException("Destination indisponible");byte[] bytes=new byte[8192];int count;while((count=input.read(bytes))!=-1)output.write(bytes,0,count);}pending().delete();post(()->Toast.makeText(a,I18n.t("Sélection sauvegardée"),Toast.LENGTH_LONG).show());}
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
        DashboardEditor.label(a,form,state.source+" · "+doc.name+I18n.t("\nRestauration d’affichage uniquement. Aucun changement de DBC, d’association CAN/KEY ou de réglage d’intégration."));
        if(!doc.description.isEmpty())DashboardEditor.label(a,form,doc.description);
        EditText search=new EditText(a);search.setSingleLine(true);search.setHint(I18n.t("Rechercher une page…"));search.setContentDescription(I18n.t("Rechercher une page"));search.setTextColor(ThemeUi.current(a).text);search.setVisibility(doc.hasPages?android.view.View.VISIBLE:android.view.View.GONE);form.addView(search);
        TextView count=SettingsUi.label(a,"",14,ThemeUi.current(a).muted);form.addView(count);
        LinearLayout families=new LinearLayout(a);families.setOrientation(LinearLayout.VERTICAL);form.addView(families);
        LinearLayout rows=new LinearLayout(a);rows.setOrientation(LinearLayout.VERTICAL);form.addView(rows);
        final Map<String,CheckBox> pageChecks=new LinkedHashMap<>(),overlayChecks=new LinkedHashMap<>();final Map<String,android.view.View> pageRows=new HashMap<>();
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Choisir quoi restaurer")).setView(DashboardEditor.scroll(a,form)).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Continuer"),null).create();
        Runnable refresh=()->{count.setText(state.pages.size()+I18n.t(" page(s) · ")+state.overlays.size()+I18n.t(" overlay(s) · ")+(state.favorites?doc.favorites.length():0)+I18n.t(" favori(s) sélectionnés"));if(dialog.getButton(-1)!=null)dialog.getButton(-1).setEnabled(host.editing()&&state.any());};
        if(doc.hasPages){
            for(String family:new String[]{"Essentielles","Confort","Audio","Trajets"})SettingsUi.action(a,families,family,()->{for(int n=0;n<doc.pages.length();n++){JSONObject p=doc.pages.optJSONObject(n);if(family.equals(family(p)))pageChecks.get(p.optString("id")).setChecked(true);}});
            SettingsUi.action(a,families,I18n.t("Tout sélectionner"),()->{for(CheckBox box:pageChecks.values())box.setChecked(true);});
            SettingsUi.action(a,families,I18n.t("Tout désélectionner"),()->{for(CheckBox box:pageChecks.values())box.setChecked(false);});
            DashboardEditor.label(a,rows,I18n.t("Pages et widgets"));
            for(int n=0;n<doc.pages.length();n++){
                JSONObject page=doc.pages.optJSONObject(n);String id=page.optString("id"),title=page.optString("title");int widgets=0;for(DashboardLayout.Item item:doc.widgets)if(item.page.equals(id))widgets++;
                LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);rows.addView(row);pageRows.put(id,row);
                CheckBox box=choice(row,title+" · "+widgets+I18n.t(" widget(s)")+(page.optBoolean("equipment")?I18n.t(" · Selon équipement"):""),state.pages.contains(id),true);box.setContentDescription(title);pageChecks.put(id,box);
                box.setOnCheckedChangeListener((v,checked)->{if(checked)state.pages.add(id);else state.pages.remove(id);refresh.run();});
                SettingsUi.action(a,row,I18n.t("Détails · ")+title,()->details(doc,id,null));
            }
        }
        if(doc.hasOverlays){
            DashboardEditor.label(a,form,I18n.t("Overlays · choix individuels, indépendants des pages"));
            if(doc.overlays.isEmpty()){CheckBox empty=choice(form,I18n.t("Overlays vides · autoriser leur effacement en mode remplacer"),state.emptyOverlays,true);empty.setOnCheckedChangeListener((v,checked)->{state.emptyOverlays=checked;refresh.run();});}
            for(DashboardLayout.Item overlay:doc.overlays){CheckBox box=choice(form,overlay.title,state.overlays.contains(overlay.id),true);box.setContentDescription(I18n.t("Overlay · ")+overlay.title);overlayChecks.put(overlay.id,box);box.setOnCheckedChangeListener((v,checked)->{if(checked)state.overlays.add(overlay.id);else state.overlays.remove(overlay.id);refresh.run();});SettingsUi.action(a,form,I18n.t("Détails overlay · ")+overlay.title,()->details(doc,null,overlay));}
        }
        if(doc.hasFavorites){CheckBox favorites=choice(form,I18n.t("Signaux favoris · ")+doc.favorites.length(),state.favorites,true);favorites.setContentDescription(I18n.t("Signaux favoris"));favorites.setOnCheckedChangeListener((v,checked)->{state.favorites=checked;refresh.run();});}
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int before,int after){}public void onTextChanged(CharSequence s,int start,int before,int after){String query=s.toString().toLowerCase(Locale.ROOT);for(int n=0;n<doc.pages.length()&&doc.hasPages;n++){JSONObject p=doc.pages.optJSONObject(n);pageRows.get(p.optString("id")).setVisibility((p.optString("title")+" "+family(p)).toLowerCase(Locale.ROOT).contains(query)?android.view.View.VISIBLE:android.view.View.GONE);}}public void afterTextChanged(android.text.Editable e){}});
        dialog.setOnShowListener(d->{refresh.run();dialog.getButton(-1).setOnClickListener(v->{if(host.editing()&&state.any()){dialog.dismiss();chooseMode(state);}});});DashboardEditor.show(a,dialog,760);
    }
    private static String family(JSONObject page){String family=page.optString("family",page.optString("group"));if(!family.isEmpty())return family;String title=page.optString("title");if(Arrays.asList("Conduite","Économie","Alertes","Confort et stationnement").contains(title))return "Essentielles";if(title.contains("Parcours")||title.contains("consommation"))return "Trajets";if(title.contains("Audio")||title.contains("Radio")||title.contains("CD")||title.contains("USB")||title.contains("Téléphone")||title.contains("lecture"))return "Audio";return "Confort";}
    private void details(DashboardBackup.Document doc,String page,DashboardLayout.Item overlay){
        StringBuilder text=new StringBuilder();if(overlay!=null){describe(text,overlay);text.append(I18n.t("\nDéclencheur : ")).append(human(DashboardEditor.TRIGGERS,DashboardEditor.TRIGGER_NAMES,overlay.trigger));if(overlay.trigger.equals("change"))text.append(I18n.t("\nDurée : ")).append(overlay.seconds).append(I18n.t(" s après le dernier changement"));text.append(I18n.t("\nPriorité : ")).append(overlay.priority).append(I18n.t("\nPosition : ")).append(human(DashboardEditor.POSITIONS,DashboardEditor.POSITION_NAMES,overlay.position));if(!overlay.condition.isEmpty())text.append(I18n.t("\nCondition : ")).append(I18n.message(OverlayConditions.describe(overlay.condition)));}
        else for(DashboardLayout.Item item:doc.widgets)if(item.page.equals(page))describe(text,item);
        if(text.length()==0)text.append(I18n.t("Page sans widget."));new AlertDialog.Builder(a).setTitle(I18n.t("Aperçu du contenu")).setMessage(text.toString()).setPositiveButton(I18n.t("Fermer"),null).show();
    }
    private static String human(String[] keys,String[] names,String key){for(int n=0;n<keys.length;n++)if(keys[n].equals(key))return I18n.t(names[n]);return I18n.t("Personnalisé");}
    private void describe(StringBuilder text,DashboardLayout.Item item){text.append("• ").append(item.title).append("\n");if(!item.source.key.isEmpty())describeSource(text,item.source,item.title);for(Map.Entry<String,DashboardLayout.Source> input:item.inputs.entrySet()){String key=input.getKey();String label=key.equals("trigger")?I18n.t("Déclenchement"):C4Widgets.isPanel(item.type)?I18n.t(C4Widgets.label(item.type,key)):PortablePanels.isPanel(item.type)?I18n.t(PortablePanels.label(item.type,key)):I18n.t("Valeur associée");describeSource(text,input.getValue(),label);}}
    private void describeSource(StringBuilder text,DashboardLayout.Source source,String fallback){text.append("  ").append(source.label.isEmpty()?fallback:source.label).append(source.key.isEmpty()?I18n.t(" · source non associée"):"");if(!source.unit.isEmpty()&&!source.unit.equals("auto"))text.append(" · ").append(source.unit);text.append("\n");}
    private void chooseMode(Selection state){
        LinearLayout form=DashboardEditor.form(a);DashboardEditor.label(a,form,I18n.t("Un même mode s’applique à toutes les sections choisies. Les sections non choisies restent inchangées."));RadioGroup modes=new RadioGroup(a);modes.setOrientation(RadioGroup.VERTICAL);form.addView(modes);
        RadioButton replace=new RadioButton(a);replace.setId(android.view.View.generateViewId());replace.setText(I18n.t("Tout remplacer"));replace.setTextColor(ThemeUi.current(a).text);modes.addView(replace);
        RadioButton append=new RadioButton(a);append.setId(android.view.View.generateViewId());append.setText(state.pages.isEmpty()?I18n.t("Ajouter aux éléments existants"):I18n.t("Ajouter aux pages existantes (append)"));append.setTextColor(ThemeUi.current(a).text);modes.addView(append);
        if(state.mode>=0)modes.check(state.mode==1?append.getId():replace.getId());
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Choisir l’action")).setView(form).setNegativeButton(I18n.t("Retour"),(d,w)->chooseItems(state)).setNeutralButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Continuer"),null).create();
        modes.setOnCheckedChangeListener((g,id)->{state.mode=id==append.getId()?1:0;if(dialog.getButton(-1)!=null)dialog.getButton(-1).setEnabled(host.editing());});
        dialog.setOnShowListener(d->{dialog.getButton(-1).setEnabled(host.editing()&&state.mode>=0);dialog.getButton(-1).setOnClickListener(v->{if(host.editing()&&state.mode>=0){try{DashboardBackup.Document selected=state.selected();DashboardBackup.Document current=DashboardBackup.capture(a);DashboardBackup.Document result=DashboardBackup.compose(current,selected,selected.hasPages,selected.hasOverlays,state.mode==1,selected.hasFavorites,state.mode==1);if(selected.hasPages&&result.pages.length()>DashboardLayout.MAX_PAGES)throw new IllegalArgumentException("Limite de "+DashboardLayout.MAX_PAGES+" pages : réduisez la sélection.");dialog.dismiss();confirm(state,current,selected,result);}catch(Exception e){failure(e);}}});});DashboardEditor.show(a,dialog,620);
    }
    private void confirm(Selection state,DashboardBackup.Document current,DashboardBackup.Document selected,DashboardBackup.Document result){
        boolean append=state.mode==1;DbcCatalogue dbc=VehicleDbc.getInstance(a).catalogue();int incompatible=DashboardBackup.withoutObsolete(selected).incompatible(dbc==null?"":dbc.fingerprint);
        StringBuilder text=new StringBuilder(state.source+" · "+state.doc.name+I18n.t("\nAction : ")+(append?I18n.t("Ajouter (append)"):I18n.t("Tout remplacer"))+"\n\n");
        if(selected.hasPages){text.append(I18n.t("Pages choisies : ")).append(selected.pages.length()).append(" · ").append(selected.widgets.size()).append(I18n.t(" widget(s)\n"));for(int n=0;n<selected.pages.length();n++){String title=DashboardPages.title(selected.pages,n),finalTitle=DashboardPages.title(result.pages,(append?current.pages.length():0)+n);text.append("• ").append(title);if(!title.equals(finalTitle))text.append(" → ").append(finalTitle);text.append("\n");}text.append(current.pages.length()).append(I18n.t(" page(s), ")).append(current.widgets.size()).append(I18n.t(" widget(s) actuels ")).append(append?I18n.t("conservés"):I18n.t("supprimés")).append(".\n");}
        else text.append(I18n.t("Pages et widgets actuels conservés.\n"));
        text.append(selected.hasOverlays?(append?I18n.t("Overlays : ")+current.overlays.size()+I18n.t(" conservés, ")+DashboardBackup.withoutObsolete(selected).overlays.size()+I18n.t(" ajoutés."):I18n.t("Overlays : ")+current.overlays.size()+I18n.t(" remplacés par ")+DashboardBackup.withoutObsolete(selected).overlays.size()+I18n.t(" (effacement si zéro).")):I18n.t("Overlays actuels conservés.")).append("\n");
        text.append(selected.hasFavorites?(append?I18n.t("Favoris fusionnés et dédupliqués ; noms locaux conservés."):I18n.t("Favoris actuels remplacés (effacement si zéro).")):I18n.t("Favoris actuels conservés.")).append(" ").append(result.favorites.length()).append(I18n.t(" favori(s) au total.\n"));
        text.append(I18n.t("Éléments obsolètes du Centre retirés de la sélection : ")).append(DashboardBackup.obsoleteCount(selected)).append(".\n");
        text.append(incompatible==0?I18n.t("Références DBC sélectionnées compatibles."):incompatible+I18n.t(" référence(s) DBC différente(s) : sources indisponibles, préparation hors ligne possible. Aucune bascule ou réassociation automatique.")).append("\n");
        text.append(I18n.t("Total final : ")).append(result.pages.length()).append(I18n.t(" page(s) / ")).append(DashboardLayout.MAX_PAGES).append(" · ").append(result.overlays.size()).append(I18n.t(" overlays / 64.\nL’état précédent restera disponible dans Annuler la dernière restauration."));
        new AlertDialog.Builder(a).setTitle(I18n.t("Récapitulatif avant restauration")).setMessage(text.toString()).setNegativeButton(I18n.t("Annuler"),null).setNeutralButton(I18n.t("Retour"),(d,w)->chooseMode(state)).setPositiveButton(I18n.t("Restaurer"),(d,w)->{if(!host.editing())return;try{
            DashboardBackup.restore(a,selected,selected.hasPages,selected.hasOverlays,append,selected.hasFavorites,append);host.refreshed();
            if(append&&selected.hasPages){new AlertDialog.Builder(a).setTitle(I18n.t("Sélection restaurée")).setMessage(I18n.t("La page actuelle est conservée.")).setNegativeButton(I18n.t("Fermer"),null).setPositiveButton(I18n.t("Ouvrir les pages ajoutées"),(notice,button)->{JSONArray pages=DashboardPages.load(a);if(current.pages.length()<pages.length())DashboardConfig.prefs(a).edit().putString("selected_page",DashboardPages.id(pages,current.pages.length())).apply();host.refreshed();}).show();}else Toast.makeText(a,I18n.t("Sélection restaurée"),Toast.LENGTH_LONG).show();
        }catch(Exception e){failure(e);}}).show();
    }
    private void undo(DashboardBackup.Document previous){new AlertDialog.Builder(a).setTitle(I18n.t("Annuler la dernière restauration")).setMessage(I18n.t("Rétablir exactement les pages, overlays et favoris de l’état précédent. La DBC et les autres données ne sont pas modifiées.")).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Restaurer"),(d,w)->{if(!host.editing())return;try{DashboardBackup.restoreSnapshot(a,previous);host.refreshed();}catch(Exception e){failure(e);}}).show();}
    private CheckBox choice(LinearLayout parent,String name,boolean checked,boolean available){CheckBox box=new CheckBox(a);box.setText(name+(available?"":I18n.t(" · absent du fichier")));box.setContentDescription(name);box.setTextColor(ThemeUi.current(a).text);box.setChecked(checked);box.setEnabled(available);parent.addView(box);return box;}
    private void failure(Exception e){new AlertDialog.Builder(a).setTitle(I18n.t("Sauvegarde / restauration impossible")).setMessage(I18n.message(e.getMessage()==null?e.toString():e.getMessage())).setPositiveButton(I18n.t("Fermer"),null).show();}
    private void post(Runnable action){a.runOnUiThread(()->{if(!a.isDestroyed()&&!a.isFinishing())action.run();});}
}
