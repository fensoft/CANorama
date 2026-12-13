package com.fensoft.c4;

import android.app.*;
import android.os.Handler;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

/** Shared favorites manager; never creates actions or rewrites existing bindings. */
final class FavoriteSignalsUi {
    static void render(Activity a,VehicleDbc vehicle,LinearLayout parent,Runnable learn,Runnable refresh){
        SettingsUi.action(a,parent,I18n.t("Apprendre · exactement 5 réceptions"),learn);
        SettingsUi.action(a,parent,I18n.t("Ajouter depuis la DBC"),()->DbcSignalPicker.addFavorites(a,vehicle,(catalogue,signals,function)->{
            ArrayDeque<DbcSignalPicker.Input> queue=new ArrayDeque<>(signals);nameNext(a,vehicle,catalogue,queue,refresh);
        }));
        SettingsUi.status(a,parent,I18n.t("Les favoris sont réutilisables dans les associations, widgets et overlays. Touchez un favori pour le renommer ou le retirer."));
        JSONArray saved=FavoriteSignals.load(a);List<JSONObject> entries=new ArrayList<>();for(int n=0;n<saved.length();n++)entries.add(saved.optJSONObject(n));
        if(entries.isEmpty()){SettingsUi.status(a,parent,I18n.t("Aucun signal favori. Utilisez Apprendre ou Ajouter depuis la DBC."));return;}
        DbcCatalogue catalogue=vehicle.catalogue();Map<String,DbcCatalogue.SignalInfo> definitions=new HashMap<>();if(catalogue!=null)for(DbcCatalogue.SignalInfo signal:catalogue.signalDefinitions())definitions.put(signal.key,signal);
        Map<String,String> values=new HashMap<>();
        ArrayAdapter<JSONObject> adapter=new ArrayAdapter<JSONObject>(a,android.R.layout.simple_list_item_1,entries){
            @Override public View getView(int position,View convert,ViewGroup container){
                TextView row=(TextView)super.getView(position,convert,container);JSONObject item=getItem(position);DbcCatalogue.SignalInfo signal=definitions.get(item.optString("signal"));
                DbcCatalogue active=vehicle.catalogue();boolean compatible=catalogue!=null&&active!=null&&catalogue.fingerprint.equals(active.fingerprint)&&catalogue.fingerprint.equals(item.optString("dbc"))&&signal!=null;
                String value=values.get(item.optString("bus")+";"+item.optString("signal"));
                row.setText("★ "+item.optString("name")+"\n"+item.optString("bus")+" · "+(compatible?signal.idLabel()+" · "+signal.message+" > "+signal.name+"\n"+(value==null?I18n.t("Non reçu"):I18n.numberText(value)+(signal.unit.isEmpty()?"":" "+signal.unit)):item.optString("signal")+I18n.t("\nDBC différente ou signal indisponible")));
                row.setTextColor(ThemeUi.current(a).text);row.setTextSize(15);row.setSingleLine(false);row.setPadding(12,10,12,10);return row;
            }
        };
        ListView list=new ListView(a);list.setContentDescription(I18n.t("Signaux favoris enregistrés"));list.setAdapter(adapter);parent.addView(list,new LinearLayout.LayoutParams(-1,Math.max(180,(int)(a.getResources().getDisplayMetrics().heightPixels*.48))));
        list.setOnItemClickListener((p,v,position,id)->{JSONObject entry=entries.get(position);new AlertDialog.Builder(a).setTitle(entry.optString("name")).setItems(new String[]{I18n.t("Renommer"),I18n.t("Retirer des favoris")},(d,which)->{
            if(which==0)name(a,entry.optString("name"),entry.optString("bus")+" · "+entry.optString("signal"),label->{FavoriteSignals.put(a,entry.optString("dbc"),entry.optString("bus"),entry.optString("signal"),label);refresh.run();});
            else new AlertDialog.Builder(a).setTitle(I18n.t("Retirer ce favori ?")).setMessage(I18n.t("Les associations et widgets existants sont conservés.")).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Retirer"),(confirm,w)->{try{FavoriteSignals.remove(a,entry);refresh.run();}catch(Exception e){failure(a,e);}}).show();
        }).setNegativeButton(I18n.t("Fermer"),null).show();});
        Handler handler=new Handler();Runnable update=new Runnable(){public void run(){DbcCatalogue current=vehicle.catalogue();values.clear();if(current!=null)values.putAll(SimulationService.signalValues(current,vehicle.selectionRevision()));adapter.notifyDataSetChanged();handler.postDelayed(this,1000);}};
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){handler.post(update);}public void onViewDetachedFromWindow(View v){handler.removeCallbacks(update);}});
    }
    private static void nameNext(Activity a,VehicleDbc vehicle,DbcCatalogue catalogue,ArrayDeque<DbcSignalPicker.Input> queue,Runnable done){
        if(queue.isEmpty())return;DbcSignalPicker.Input input=queue.remove();
        name(a,FavoriteSignals.name(a,catalogue.fingerprint,input.bus,input.signal.key,input.signal.name),input.signal.message+" > "+input.signal.name+" · "+input.bus,label->{
            DbcCatalogue current=vehicle.catalogue();if(current==null||!catalogue.fingerprint.equals(current.fingerprint))throw new IllegalArgumentException("La DBC a changé : recommencez l’ajout");
            FavoriteSignals.put(a,catalogue.fingerprint,input.bus,input.signal.key,label);done.run();nameNext(a,vehicle,catalogue,queue,done);
        });
    }
    interface Named {void save(String label);}
    static void name(Activity a,String initial,String description,Named save){
        EditText name=new EditText(a);name.setSingleLine(true);name.setText(initial);name.selectAll();name.setContentDescription(I18n.t("Nom du signal favori"));name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});name.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Nom du signal favori")).setMessage(description).setView(name).setPositiveButton(I18n.t("Enregistrer"),null).setNegativeButton(I18n.t("Annuler"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String label=name.getText().toString().trim();if(label.isEmpty()){name.setError(I18n.t("Indiquez un nom"));return;}try{save.save(label);dialog.dismiss();}catch(Exception e){name.setError(e.getMessage());}}));dialog.show();
    }
    private static void failure(Activity a,Exception e){Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show();}
}
