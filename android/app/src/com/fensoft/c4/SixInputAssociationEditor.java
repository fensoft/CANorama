package com.fensoft.c4;
import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import java.util.*;

/** Configuration of a six-input all-zero conditional, persisted atomically as one rule. */
final class SixInputAssociationEditor {
    static String describe(SixInputAssociation rule,DbcCatalogue catalogue){
        StringBuilder text=new StringBuilder(I18n.t("Si les ")+rule.inputs.size()+I18n.t(" entrées = 0 → ")).append(I18n.numberText(rule.zeroOutput)).append(I18n.t(" ; sinon → ")).append(I18n.numberText(rule.otherOutput));
        Map<String,DbcCatalogue.SignalInfo> definitions=new HashMap<>();if(catalogue!=null&&catalogue.fingerprint.equals(rule.dbc))for(DbcCatalogue.SignalInfo signal:catalogue.signalDefinitions())definitions.put(signal.key,signal);
        for(int i=0;i<rule.inputs.size();i++){SixInputAssociation.Input input=rule.inputs.get(i);DbcCatalogue.SignalInfo signal=definitions.get(input.signal);text.append('\n').append(i+1).append(" · ").append(signal==null?I18n.t("Signal d’une autre DBC"):signal.message+" > "+signal.name).append(" · ").append(I18n.t(input.bus));}
        return text.toString();
    }
    static void show(Activity activity,VehicleDbc vehicleDbc,String key,String existingName,SixInputAssociation rule,String[] targetLabels,String[] targetActions,Runnable saved){
        DbcCatalogue catalogue=vehicleDbc.catalogue();if(catalogue==null||!catalogue.fingerprint.equals(rule.dbc)){Toast.makeText(activity,I18n.t("Sélectionnez la DBC de cette fonction"),Toast.LENGTH_LONG).show();return;}
        LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(20,8,20,12);
        form.addView(label(activity,I18n.t("Nom de la fonction")));EditText name=new EditText(activity);name.setSingleLine(true);name.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);name.setText(existingName);form.addView(name);
        Button showInputs=new Button(activity);showInputs.setText(I18n.t("Voir les ")+rule.inputs.size()+I18n.t(" entrées sélectionnées"));showInputs.setTextSize(14);showInputs.setAllCaps(false);form.addView(showInputs);
        TextView inputs=label(activity,describe(rule,catalogue));inputs.setTextSize(14);inputs.setVisibility(android.view.View.GONE);form.addView(inputs);showInputs.setOnClickListener(v->inputs.setVisibility(inputs.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));
        LinearLayout outputs=new LinearLayout(activity);form.addView(outputs);LinearLayout yes=new LinearLayout(activity);yes.setOrientation(LinearLayout.VERTICAL);outputs.addView(yes,new LinearLayout.LayoutParams(0,-2,1));LinearLayout no=new LinearLayout(activity);no.setOrientation(LinearLayout.VERTICAL);outputs.addView(no,new LinearLayout.LayoutParams(0,-2,1));
        yes.addView(label(activity,I18n.t("X · toutes les valeurs = 0")));EditText zero=number(activity,rule.zeroOutput,I18n.t("Valeur X"));yes.addView(zero);
        no.addView(label(activity,I18n.t("Y · sinon")));EditText other=number(activity,rule.otherOutput,I18n.t("Valeur Y"));no.addView(other);
        Spinner zeroBool=booleanChoice(activity,rule.zeroOutput,"Booléen X"),otherBool=booleanChoice(activity,rule.otherOutput,"Booléen Y");yes.addView(zeroBool);no.addView(otherBool);
        form.addView(label(activity,I18n.t("Cible SET")));List<String> actions=new ArrayList<>(),labels=new ArrayList<>();int selected=0;for(int i=0;i<targetActions.length;i++)if(SignalAssociation.isSet(targetActions[i])){if(rule.action.equals(targetActions[i]))selected=actions.size();actions.add(targetActions[i]);labels.add(targetLabels[i]);}
        if(activity.getSharedPreferences("rt3_associations",Activity.MODE_PRIVATE).contains(key)&&!actions.contains(rule.action)){selected=actions.size();actions.add(rule.action);labels.add(rule.action+" · ancienne cible conservée");}
        Spinner target=new Spinner(activity);target.setContentDescription(I18n.t("Cible SET de la fonction"));target.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,I18n.labels(labels)));target.setSelection(selected);form.addView(target);
        TextView hint=label(activity,I18n.message(SignalAssociation.setHelp(rule.action))+I18n.t("\nAucune sortie avant réception de toutes les entrées. Dernières valeurs conservées jusqu’à déconnexion. Les entrées se changent en recréant la fonction."));hint.setTextSize(14);form.addView(hint);
        target.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int position,long id){boolean bool=SignalAssociation.SET_PARKING_VISIBLE.equals(actions.get(position));zero.setVisibility(bool?android.view.View.GONE:android.view.View.VISIBLE);other.setVisibility(bool?android.view.View.GONE:android.view.View.VISIBLE);zeroBool.setVisibility(bool?android.view.View.VISIBLE:android.view.View.GONE);otherBool.setVisibility(bool?android.view.View.VISIBLE:android.view.View.GONE);hint.setText(I18n.message(SignalAssociation.setHelp(actions.get(position)))+I18n.t("\nAucune sortie avant réception de toutes les entrées. Dernières valeurs conservées jusqu’à déconnexion. Les entrées se changent en recréant la fonction."));}});
        ScrollView scroll=new ScrollView(activity);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Fonction · toutes les entrées à zéro")).setView(scroll).setPositiveButton(I18n.t("Enregistrer"),null).setNegativeButton(I18n.t("Annuler"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{
            if(vehicleDbc.catalogue()==null||!vehicleDbc.catalogue().fingerprint.equals(rule.dbc))throw new IllegalArgumentException("La DBC a changé : recommencez");String title=name.getText().toString().trim();if(title.isEmpty()){name.setError(I18n.t("Indiquez un nom"));return;}
            String action=actions.get(target.getSelectedItemPosition());boolean bool=SignalAssociation.SET_PARKING_VISIBLE.equals(action);
            SixInputAssociation result=new SixInputAssociation(rule.dbc,rule.inputs,bool?String.valueOf(zeroBool.getSelectedItemPosition()):zero.getText().toString(),bool?String.valueOf(otherBool.getSelectedItemPosition()):other.getText().toString(),action);
            activity.getSharedPreferences("rt3_associations",Activity.MODE_PRIVATE).edit().putString(key,result.encode()).apply();activity.getSharedPreferences("rt3_association_names",Activity.MODE_PRIVATE).edit().putString(key,title).apply();dialog.dismiss();saved.run();
        }catch(IllegalArgumentException e){Toast.makeText(activity,I18n.message(e.getMessage()),Toast.LENGTH_LONG).show();}}));dialog.show();
    }
    private static TextView label(Activity activity,String text){TextView label=new TextView(activity);label.setText(text);label.setTextSize(16);label.setPadding(0,8,0,4);return label;}
    private static Spinner booleanChoice(Activity activity,String value,String description){Spinner choice=new Spinner(activity);choice.setContentDescription(description);choice.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,I18n.labels(new String[]{"Faux · masquer","Vrai · afficher"})));choice.setSelection(SignalAssociation.booleanValue(value)?1:0);choice.setVisibility(android.view.View.GONE);return choice;}
    private static EditText number(Activity activity,String value,String description){EditText field=new EditText(activity);field.setSingleLine(true);field.setText(value);field.setContentDescription(description);field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});return field;}
}
