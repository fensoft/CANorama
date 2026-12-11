package com.fensoft.c4;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.*;

/** Shared import/edit dialog: decoded filter and fixed or value-following target. */
final class AssociationEditor {
    static AlertDialog show(Activity activity,String key,String name,DbcCatalogue catalogue,String[] labels,String[] actions,java.util.concurrent.Callable<Boolean> valid,Runnable saved,Runnable cancelled){
        SharedPreferences preferences=activity.getSharedPreferences("rt3_associations",Activity.MODE_PRIVATE);
        SignalAssociation existing=SignalAssociation.parse(preferences.getString(key,"Aucune action"));
        DbcCatalogue.DecodedSignal signal=null;String[] parts=key.split(" · ");String sample=SignalAssociation.rawSample(parts);if(catalogue!=null&&(parts.length==4||parts.length==5)&&parts[0].equals("SIGNAL")&&parts[1].equals(catalogue.fingerprint))signal=catalogue.savedSignal(parts[2],parts[3],sample==null?"0":sample);
        final boolean hasSignal=signal!=null;
        if(key.startsWith("SIGNAL · ")&&!hasSignal){Toast.makeText(activity,I18n.t("Sélectionnez la DBC de cette association avant de la modifier"),Toast.LENGTH_LONG).show();cancelled.run();return null;}
        DecodedValueFilter initial=existing.legacy&&hasSignal&&sample!=null?new DecodedValueFilter("eq",signal.exactValue,""):existing.filter;
        LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(20,8,20,12);
        TextView description=new TextView(activity);description.setText(hasSignal?signal.info.message+" > "+signal.info.name+(signal.info.unit.isEmpty()?"":" · "+signal.info.unit):I18n.t("Association de trame ou de bouton existante"));description.setTextSize(15);form.addView(description);
        TextView filterTitle=new TextView(activity);filterTitle.setText(I18n.t("Filtre sur la valeur décodée"));filterTitle.setTextSize(16);filterTitle.setPadding(0,14,0,4);form.addView(filterTitle);
        DecodedValueFilterEditor filter=new DecodedValueFilterEditor(activity,initial);form.addView(filter);filterTitle.setVisibility(hasSignal?View.VISIBLE:View.GONE);filter.setVisibility(hasSignal?View.VISIBLE:View.GONE);
        TextView targetTitle=new TextView(activity);targetTitle.setText(I18n.t("Fonction cible"));targetTitle.setTextSize(16);targetTitle.setPadding(0,12,0,4);form.addView(targetTitle);
        java.util.ArrayList<String> availableActions=new java.util.ArrayList<>(),availableLabels=new java.util.ArrayList<>();int selected=0;
        for(int i=0;i<actions.length;i++){if(!hasSignal&&SignalAssociation.isSet(actions[i]))continue;if(actions[i].equals(existing.action))selected=availableActions.size();availableActions.add(actions[i]);availableLabels.add(labels[i]);}
        // Keep only this rule's retired target available, never silently select another one.
        if(preferences.contains(key)&&!availableActions.contains(existing.action)){selected=availableActions.size();availableActions.add(existing.action);availableLabels.add(existing.action+I18n.t(" · ancienne cible conservée"));}
        Spinner target=new Spinner(activity);target.setContentDescription(I18n.t("Fonction cible"));target.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,I18n.labels(availableLabels)));target.setSelection(selected);form.addView(target);
        TextView helper=new TextView(activity);helper.setTextSize(14);helper.setPadding(0,8,0,4);form.addView(helper);
        final boolean[] wasSet={SignalAssociation.isSet(existing.action)};
        target.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){boolean follows=SignalAssociation.isSet(availableActions.get(position));if(follows&&!wasSet[0])filter.setFilter(new DecodedValueFilter("any","",""));wasSet[0]=follows;helper.setText(follows?I18n.message(SignalAssociation.setHelp(availableActions.get(position))):hasSignal?I18n.t("L’action se déclenche à chaque réception qui respecte le filtre."):I18n.t("Déclenchement par la signature existante."));}});
        ScrollView scroll=new ScrollView(activity);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Configurer « ")+name+" »").setView(scroll).setPositiveButton(I18n.t("Enregistrer"),null).setNegativeButton(I18n.t("Annuler"),(d,w)->cancelled.run()).setOnCancelListener(d->cancelled.run()).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{if(!valid.call()){Toast.makeText(activity,I18n.t("La référence a changé : recommencez"),Toast.LENGTH_LONG).show();return;}String action=availableActions.get(target.getSelectedItemPosition());String stored=hasSignal?new SignalAssociation(action,filter.value()).encode():action;
                preferences.edit().putString(key,stored).apply();activity.getSharedPreferences("rt3_association_names",Activity.MODE_PRIVATE).edit().putString(key,name).apply();dialog.dismiss();saved.run();
            }catch(IllegalArgumentException e){Toast.makeText(activity,I18n.message(e.getMessage()),Toast.LENGTH_LONG).show();}catch(Exception e){Toast.makeText(activity,I18n.t("Enregistrement impossible"),Toast.LENGTH_LONG).show();}
        }));dialog.show();return dialog;
    }
}
