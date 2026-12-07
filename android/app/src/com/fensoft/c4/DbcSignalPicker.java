package com.fensoft.c4;
import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.*;

/** DBC selection with stable checks across search queries and bus changes. */
final class DbcSignalPicker {
    static final class Input {
        final String bus;final DbcCatalogue.SignalInfo signal;
        Input(String bus,DbcCatalogue.SignalInfo signal){this.bus=bus;this.signal=signal;}
        String key(){return bus+";"+signal.key;}
    }
    /** In single mode an empty list means the user explicitly chose Aucune. */
    interface Selected {void select(DbcCatalogue catalogue,List<Input> signals,boolean function);}
    static void show(Activity activity,VehicleDbc vehicleDbc,Selected selected){
        show(activity,vehicleDbc,selected,false);
    }
    static void showSingle(Activity activity,VehicleDbc vehicleDbc,Selected selected){
        show(activity,vehicleDbc,selected,true);
    }
    static void addFavorites(Activity activity,VehicleDbc vehicleDbc,Selected selected){
        show(activity,vehicleDbc,selected,false,true);
    }
    private static void show(Activity activity,VehicleDbc vehicleDbc,Selected selected,boolean single){
        show(activity,vehicleDbc,selected,single,false);
    }
    private static void show(Activity activity,VehicleDbc vehicleDbc,Selected selected,boolean single,boolean managing){
        DbcCatalogue catalogue=vehicleDbc.catalogue();if(catalogue==null){if(single)new AlertDialog.Builder(activity).setTitle("Choisir un signal").setMessage("Attendez le chargement de la DBC").setNeutralButton("Aucune",(d,w)->selected.select(null,Collections.emptyList(),false)).setNegativeButton("Annuler",null).show();else Toast.makeText(activity,"Attendez le chargement de la DBC",Toast.LENGTH_SHORT).show();return;}
        List<DbcCatalogue.SignalInfo> all=catalogue.signalDefinitions();Collections.sort(all,(a,b)->{int id=Long.compare(a.messageId&0x1fffffffL,b.messageId&0x1fffffffL);if(id!=0)return id;int message=a.message.compareTo(b.message);return message!=0?message:a.name.compareTo(b.name);});
        LinkedHashMap<String,Input> checked=new LinkedHashMap<>();
        Map<String,String> favorites=new HashMap<>();org.json.JSONArray saved=FavoriteSignals.load(activity);
        for(int n=0;n<saved.length();n++){org.json.JSONObject item=saved.optJSONObject(n);if(item.optString("dbc").equals(catalogue.fingerprint))favorites.put(item.optString("bus")+";"+item.optString("signal"),item.optString("name"));}
        LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(16,8,16,8);
        LinearLayout controls=new LinearLayout(activity);form.addView(controls);
        EditText search=new EditText(activity);search.setSingleLine(true);search.setTextSize(16);search.setHint("Rechercher · ID, message ou signal DBC");search.setContentDescription("Rechercher un signal DBC");search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);controls.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        Spinner bus=new Spinner(activity);bus.setContentDescription("Bus du signal");bus.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Confort","Chargeur CD"}));controls.addView(bus);
        Spinner scope=new Spinner(activity);scope.setContentDescription("Filtrer les signaux");scope.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Tous","Récents","Favoris"}));scope.setSelection(2);controls.addView(scope);
        Map<String,String> values=new HashMap<>();
        TextView hint=new TextView(activity);hint.setTextSize(14);hint.setPadding(8,4,8,4);form.addView(hint);
        ArrayList<DbcCatalogue.SignalInfo> visible=new ArrayList<>();
        ArrayAdapter<DbcCatalogue.SignalInfo> adapter=new ArrayAdapter<DbcCatalogue.SignalInfo>(activity,android.R.layout.simple_list_item_multiple_choice,visible){
            @Override public View getView(int position,View convertView,ViewGroup parent){TextView row=(TextView)super.getView(position,convertView,parent);DbcCatalogue.SignalInfo signal=getItem(position);String key=bus.getSelectedItem().toString()+";"+signal.key,value=values.get(key),name=favorites.get(key);row.setText((name==null?"":"★ "+name+"\n")+signal.idLabel()+" · "+signal.message+" > "+signal.name+(value==null?(signal.unit.isEmpty()?"":" · "+signal.unit):" ("+value.replace('.',',')+(signal.unit.isEmpty()?"":" "+signal.unit)+")"));row.setTextSize(15);row.setSingleLine(false);row.setTextColor(ThemeUi.current(activity).text);row.setLayoutParams(new AbsListView.LayoutParams(-1,-2));return row;}
        };
        ListView list=new ListView(activity);list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);list.setAdapter(adapter);form.addView(list,new LinearLayout.LayoutParams(-1,Math.max(160,(int)(activity.getResources().getDisplayMetrics().heightPixels*0.44))));
        TextView empty=new TextView(activity);empty.setText("Aucun signal correspondant dans cette DBC");form.addView(empty);list.setEmptyView(empty);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(managing?"Ajouter depuis la DBC":"Choisir des signaux favoris").setView(form).setNeutralButton("Associer le signal",null).setPositiveButton(managing?"Ajouter aux favoris":"Créer la fonction",null).setNegativeButton("Annuler",null).create();
        Runnable refresh=()->{
            list.clearChoices();String selectedBus=bus.getSelectedItem().toString();
            for(int i=0;i<adapter.getCount();i++)list.setItemChecked(i,checked.containsKey(selectedBus+";"+adapter.getItem(i).key));
            hint.setText(single?"Choisissez un signal pour cet élément":managing?checked.size()+" sélectionné(s)":checked.size()+" sélectionné(s) · fonction : toutes à zéro → X / sinon Y");
            if(dialog.getButton(AlertDialog.BUTTON_POSITIVE)!=null){dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(single?checked.size()==1:!checked.isEmpty());dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(single?"Utiliser ce signal":(managing?"Ajouter aux favoris":"Créer la fonction")+" ("+checked.size()+")");dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(single||checked.size()==1);}
        };
        list.setOnItemClickListener((parent,row,position,id)->{
            Input input=new Input(bus.getSelectedItem().toString(),adapter.getItem(position));if(list.isItemChecked(position)){if(single)checked.clear();checked.put(input.key(),input);}else checked.remove(input.key());refresh.run();
        });
        Runnable filter=()->{
            values.clear();values.putAll(SimulationService.signalValues(catalogue,vehicleDbc.selectionRevision()));
            String selectedBus=bus.getSelectedItem().toString();
            String query=search.getText().toString().toLowerCase(Locale.ROOT);
            ArrayList<DbcCatalogue.SignalInfo> matches=new ArrayList<>();
            int selectedScope=scope.getSelectedItemPosition();
            for(DbcCatalogue.SignalInfo signal:all){String key=selectedBus+";"+signal.key,name=favorites.get(key);if((selectedScope==0||selectedScope==1&&values.containsKey(key)||selectedScope==2&&name!=null)&&(signal.idLabel()+" "+signal.message+" "+signal.name+" "+signal.unit+" "+(name==null?"":name)).toLowerCase(Locale.ROOT).contains(query))matches.add(signal);}
            Collections.sort(matches,(left,right)->Boolean.compare(!favorites.containsKey(selectedBus+";"+left.key),!favorites.containsKey(selectedBus+";"+right.key)));
            if(!visible.equals(matches)){adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll(matches);}
            adapter.notifyDataSetChanged();refresh.run();
            empty.setText(selectedScope==2?"Aucun favori correspondant. Ajoutez-en dans Réglages → Signaux favoris, ou choisissez Tous.":selectedScope==0?"Aucun signal correspondant dans cette DBC":"Aucun signal reçu correspondant sur ce bus");
        };
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int start,int before,int count){filter.run();}});
        scope.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> parent){}public void onItemSelected(AdapterView<?> parent,View view,int position,long id){filter.run();}});
        bus.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> parent){}public void onItemSelected(AdapterView<?> parent,View view,int position,long id){filter.run();}});
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable update=new Runnable(){public void run(){if(!dialog.isShowing())return;filter.run();handler.postDelayed(this,500);}};
        dialog.setOnDismissListener(d->handler.removeCallbacks(update));
        dialog.setOnShowListener(d->{if(managing)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(View.GONE);dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{if(single){dialog.dismiss();selected.select(catalogue,Collections.emptyList(),false);return;}DbcCatalogue current=vehicleDbc.catalogue();if(checked.size()!=1||current==null||!catalogue.fingerprint.equals(current.fingerprint))return;dialog.dismiss();selected.select(catalogue,new ArrayList<>(checked.values()),false);});refresh.run();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            DbcCatalogue current=vehicleDbc.catalogue();if(current==null||!catalogue.fingerprint.equals(current.fingerprint)){Toast.makeText(activity,"La DBC a changé : relancez la recherche",Toast.LENGTH_LONG).show();return;}
            if(checked.isEmpty())return;dialog.dismiss();selected.select(catalogue,new ArrayList<>(checked.values()),!single);
        });if(single){dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText("Aucune");hint.setText("Choisissez un signal pour cet élément");}handler.post(update);});dialog.show();
        dialog.getWindow().setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels-24,(int)(900*activity.getResources().getDisplayMetrics().density)),-2);
    }
}
