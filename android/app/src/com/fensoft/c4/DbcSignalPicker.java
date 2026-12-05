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
    interface Selected {void select(DbcCatalogue catalogue,List<Input> signals,boolean function);}
    static void show(Activity activity,VehicleDbc vehicleDbc,Selected selected){
        show(activity,vehicleDbc,selected,false);
    }
    static void showSingle(Activity activity,VehicleDbc vehicleDbc,Selected selected){
        show(activity,vehicleDbc,selected,true);
    }
    private static void show(Activity activity,VehicleDbc vehicleDbc,Selected selected,boolean single){
        DbcCatalogue catalogue=vehicleDbc.catalogue();if(catalogue==null){Toast.makeText(activity,"Attendez le chargement de la DBC",Toast.LENGTH_SHORT).show();return;}
        List<DbcCatalogue.SignalInfo> all=catalogue.signalDefinitions();Collections.sort(all,(a,b)->{int id=Long.compare(a.messageId&0x1fffffffL,b.messageId&0x1fffffffL);if(id!=0)return id;int message=a.message.compareTo(b.message);return message!=0?message:a.name.compareTo(b.name);});
        LinkedHashMap<String,Input> checked=new LinkedHashMap<>();
        LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(16,8,16,8);
        LinearLayout controls=new LinearLayout(activity);form.addView(controls);
        EditText search=new EditText(activity);search.setSingleLine(true);search.setTextSize(16);search.setHint("Rechercher · ID, message ou signal DBC");search.setContentDescription("Rechercher un signal DBC");search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);controls.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        Spinner bus=new Spinner(activity);bus.setContentDescription("Bus du signal");bus.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Confort","Chargeur CD"}));controls.addView(bus);
        CheckBox showAll=new CheckBox(activity);showAll.setText("Afficher tout");showAll.setChecked(false);form.addView(showAll);
        Map<String,String> values=new HashMap<>();
        TextView hint=new TextView(activity);hint.setTextSize(14);hint.setPadding(8,4,8,4);form.addView(hint);
        ArrayList<DbcCatalogue.SignalInfo> visible=new ArrayList<>();
        ArrayAdapter<DbcCatalogue.SignalInfo> adapter=new ArrayAdapter<DbcCatalogue.SignalInfo>(activity,android.R.layout.simple_list_item_multiple_choice,visible){
            @Override public View getView(int position,View convertView,ViewGroup parent){TextView row=(TextView)super.getView(position,convertView,parent);DbcCatalogue.SignalInfo signal=getItem(position);String value=values.get(bus.getSelectedItem().toString()+";"+signal.key);row.setText(signal.idLabel()+" · "+signal.message+" > "+signal.name+(value==null?(signal.unit.isEmpty()?"":" · "+signal.unit):" ("+value.replace('.',',')+(signal.unit.isEmpty()?"":" "+signal.unit)+")"));row.setTextSize(15);row.setSingleLine(false);row.setLayoutParams(new AbsListView.LayoutParams(-1,-2));return row;}
        };
        ListView list=new ListView(activity);list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);list.setAdapter(adapter);form.addView(list,new LinearLayout.LayoutParams(-1,Math.max(160,(int)(activity.getResources().getDisplayMetrics().heightPixels*0.44))));
        TextView empty=new TextView(activity);empty.setText("Aucun signal correspondant dans cette DBC");form.addView(empty);list.setEmptyView(empty);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Rechercher dans la DBC · "+all.size()+" signaux").setView(form).setNeutralButton("Associer le signal",null).setPositiveButton("Créer la fonction",null).setNegativeButton("Annuler",null).create();
        Runnable refresh=()->{
            list.clearChoices();String selectedBus=bus.getSelectedItem().toString();
            for(int i=0;i<adapter.getCount();i++)list.setItemChecked(i,checked.containsKey(selectedBus+";"+adapter.getItem(i).key));
            hint.setText(checked.size()+" sélectionné(s) · fonction : toutes à zéro → X / sinon Y");
            if(dialog.getButton(AlertDialog.BUTTON_POSITIVE)!=null){dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!checked.isEmpty());dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Créer la fonction ("+checked.size()+")");dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(checked.size()==1);}
        };
        list.setOnItemClickListener((parent,row,position,id)->{
            Input input=new Input(bus.getSelectedItem().toString(),adapter.getItem(position));if(list.isItemChecked(position)){if(single)checked.clear();checked.put(input.key(),input);}else checked.remove(input.key());refresh.run();
        });
        Runnable filter=()->{
            values.clear();values.putAll(SimulationService.signalValues(catalogue,vehicleDbc.selectionRevision()));
            String selectedBus=bus.getSelectedItem().toString();
            String query=search.getText().toString().toLowerCase(Locale.ROOT);
            ArrayList<DbcCatalogue.SignalInfo> matches=new ArrayList<>();
            for(DbcCatalogue.SignalInfo signal:all)if((showAll.isChecked()||values.containsKey(selectedBus+";"+signal.key))&&(signal.idLabel()+" "+signal.message+" "+signal.name+" "+signal.unit).toLowerCase(Locale.ROOT).contains(query))matches.add(signal);
            if(!visible.equals(matches)){adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll(matches);}
            adapter.notifyDataSetChanged();refresh.run();
            empty.setText(showAll.isChecked()?"Aucun signal correspondant dans cette DBC":"Aucun signal reçu correspondant sur ce bus");
        };
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int start,int before,int count){filter.run();}});
        showAll.setOnCheckedChangeListener((button,isChecked)->filter.run());
        bus.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> parent){}public void onItemSelected(AdapterView<?> parent,View view,int position,long id){filter.run();}});
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable update=new Runnable(){public void run(){if(!dialog.isShowing())return;filter.run();handler.postDelayed(this,500);}};
        dialog.setOnDismissListener(d->handler.removeCallbacks(update));
        dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{DbcCatalogue current=vehicleDbc.catalogue();if(checked.size()!=1||current==null||!catalogue.fingerprint.equals(current.fingerprint))return;dialog.dismiss();selected.select(catalogue,new ArrayList<>(checked.values()),false);});refresh.run();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            DbcCatalogue current=vehicleDbc.catalogue();if(current==null||!catalogue.fingerprint.equals(current.fingerprint)){Toast.makeText(activity,"La DBC a changé : relancez la recherche",Toast.LENGTH_LONG).show();return;}
            if(checked.isEmpty())return;dialog.dismiss();selected.select(catalogue,new ArrayList<>(checked.values()),true);
        });if(single){dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText("Utiliser ce signal");hint.setText("Choisissez un signal pour cet élément");}handler.post(update);});dialog.show();
        dialog.getWindow().setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels-24,(int)(900*activity.getResources().getDisplayMetrics().density)),-2);
    }
}
