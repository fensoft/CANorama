package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.speech.tts.*;
import android.widget.*;
import java.util.*;

final class VoiceSettings {
    static void render(Activity a,LinearLayout parent,Runnable refresh){
        VoicePreferences config=new VoicePreferences(a);
        SettingsUi.status(a,parent,VoiceUi.t(a,"Aucune carte ni écoute au repos. Associez une touche CAN à « Assistant vocal » : un appui pour parler, un deuxième pour annuler. Google peut traiter la voix en ligne."));
        toggle(a,parent,VoiceUi.t(a,"Lire les réponses aux questions"),config,"tts",true);
        toggle(a,parent,VoiceUi.t(a,"Lire aussi les confirmations d'action"),config,"confirm",false);
        String selectedVoice=config.voice();SettingsUi.action(a,parent,VoiceUi.t(a,"Voix Google · ")+(selectedVoice.isEmpty()?VoiceUi.t(a,"Voix par défaut de la langue"):selectedVoice),()->voices(a,config,refresh));
        SettingsUi.action(a,parent,VoiceUi.t(a,"Application GPS · ")+(config.prefs.getString("navigation_package","com.waze").equals("com.waze")?"Waze":"Google Maps"),()->new AlertDialog.Builder(a).setTitle(VoiceUi.t(a,"Application de navigation")).setItems(new String[]{"Waze","Google Maps"},(d,w)->{String pkg=w==0?"com.waze":"com.google.android.apps.maps";config.prefs.edit().putString("navigation_package",pkg).putString("package.app.navigation",pkg).apply();refresh.run();}).show());
        if(config.prefs.getString("navigation_package","com.waze").equals("com.waze")){
            SettingsUi.status(a,parent,VoiceUi.t(a,"Maison et Travail utilisent directement les favoris enregistrés dans Waze."));
        }else{
            SettingsUi.action(a,parent,VoiceUi.t(a,"Destination maison"),()->value(a,config,"home",VoiceUi.t(a,"Adresse de la maison"),refresh));
            SettingsUi.action(a,parent,VoiceUi.t(a,"Destination travail"),()->value(a,config,"work",VoiceUi.t(a,"Adresse du travail"),refresh));
        }
        SettingsUi.status(a,parent,VoiceUi.t(a,"Expressions : une formulation par ligne. Pour la destination libre, utiliser {destination}. Aucune correspondance ou plusieurs actions possibles : rien n'est exécuté. Les informations véhicule dépendent des signaux réellement disponibles."));
        for(VoiceCommands.Action command:VoiceCommands.catalog(I18n.language(a))){
            android.view.View row=SettingsUi.action(a,parent,(config.prefs.getBoolean("enabled."+command.id,true)?"✓ ":"— ")+command.group+" · "+command.label,()->edit(a,config,command,refresh));
            String missing=VoiceSourceStatus.missing(a,config,command.id);if(missing!=null&&row instanceof LinearLayout){
                TextView badge=SettingsUi.label(a,"KO",12,Color.rgb(255,215,215));badge.setTypeface(null,android.graphics.Typeface.BOLD);badge.setGravity(android.view.Gravity.CENTER);badge.setBackground(SettingsUi.surface(a,Color.rgb(120,43,51),16));badge.setContentDescription(VoiceUi.t(a,"Signal KO : ")+missing);if(android.os.Build.VERSION.SDK_INT>=26)badge.setTooltipText(missing);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(SettingsUi.dp(a,32),SettingsUi.dp(a,32));lp.setMargins(SettingsUi.dp(a,8),0,SettingsUi.dp(a,4),0);LinearLayout group=(LinearLayout)row;group.addView(badge,Math.max(0,group.getChildCount()-1),lp);row.setContentDescription(command.label+VoiceUi.t(a," · Signal KO : ")+missing);
            }
        }
    }
    private static void toggle(Activity a,LinearLayout p,String label,VoicePreferences config,String key,boolean fallback){Switch s=new Switch(a);s.setText(label);s.setTextColor(SettingsUi.theme(a).text);s.setTextSize(18);s.setPadding(12,14,12,14);s.setChecked(config.prefs.getBoolean(key,fallback));s.setOnCheckedChangeListener((b,v)->config.prefs.edit().putBoolean(key,v).apply());p.addView(s);}
    private static void favorites(Activity a,VoicePreferences c,Runnable refresh){
        List<String> names=new ArrayList<>(c.favorites().keySet());Collections.sort(names,String.CASE_INSENSITIVE_ORDER);String[] choices=new String[names.size()+1];choices[0]=VoiceUi.t(a,"＋ Ajouter un favori");for(int i=0;i<names.size();i++)choices[i+1]=names.get(i);
        new AlertDialog.Builder(a).setTitle(VoiceUi.t(a,"Autres favoris Waze")).setItems(choices,(d,w)->editFavorite(a,c,w==0?null:names.get(w-1),refresh)).setNegativeButton(VoiceUi.t(a,"Fermer"),null).show();
    }
    private static void editFavorite(Activity a,VoicePreferences c,String original,Runnable refresh){
        LinearLayout form=new LinearLayout(a);form.setOrientation(1);form.setPadding(20,0,20,0);EditText name=new EditText(a),target=new EditText(a);name.setSingleLine(true);name.setHint(VoiceUi.t(a,"Nom à prononcer · exemple : garage"));target.setHint(VoiceUi.t(a,"Adresse ou lien partagé https://waze.com/ul…"));target.setMinLines(2);target.setMaxLines(4);if(original!=null){name.setText(original);target.setText(c.favorites().get(original));}form.addView(name);form.addView(target);
        TextView help=new TextView(a);help.setText(VoiceUi.t(a,"Dites « va à mon favori garage ». Les favoris personnels ne sont pas importés automatiquement depuis Waze ; ajoutez leur adresse ou leur lien partagé."));form.addView(help);
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setTitle(original==null?VoiceUi.t(a,"Ajouter un favori Waze"):original).setView(form).setNegativeButton(VoiceUi.t(a,"Annuler"),null).setPositiveButton(VoiceUi.t(a,"Enregistrer"),null);
        if(original!=null)builder.setNeutralButton(VoiceUi.t(a,"Supprimer"),(d,w)->{Map<String,String> values=c.favorites();values.remove(original);c.saveFavorites(values);refresh.run();});
        AlertDialog dialog=builder.create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String label=name.getText().toString().trim(),value=target.getText().toString().trim();try{
            if(label.length()>64||VoiceCommands.normalize(label).isEmpty())throw new IllegalArgumentException(VoiceUi.t(a,"Choisir un nom court à prononcer"));Map<String,String> values=c.favorites();if(original!=null)values.remove(original);for(String existing:values.keySet())if(VoiceCommands.normalize(existing).equals(VoiceCommands.normalize(label)))throw new IllegalArgumentException(VoiceUi.t(a,"Ce nom existe déjà"));
            VoiceDestinations.validateTarget(value);values.put(label,value);c.saveFavorites(values);dialog.dismiss();refresh.run();
        }catch(IllegalArgumentException e){target.setError(VoiceUi.t(a,e.getMessage()));}}));dialog.show();
    }
    private static void value(Activity a,VoicePreferences c,String key,String title,Runnable refresh){EditText input=new EditText(a);input.setText(c.prefs.getString(key,""));new AlertDialog.Builder(a).setTitle(title).setView(input).setNegativeButton(VoiceUi.t(a,"Annuler"),null).setPositiveButton(VoiceUi.t(a,"Enregistrer"),(d,w)->{c.prefs.edit().putString(key,input.getText().toString().trim()).apply();refresh.run();}).show();}
    private static void edit(Activity a,VoicePreferences c,VoiceCommands.Action command,Runnable refresh){
        LinearLayout box=new LinearLayout(a);box.setOrientation(1);box.setPadding(20,0,20,0);CheckBox enabled=new CheckBox(a);enabled.setText(VoiceUi.t(a,"Action activée"));enabled.setChecked(c.prefs.getBoolean("enabled."+command.id,true));box.addView(enabled);
        EditText text=new EditText(a);text.setMinLines(3);text.setMaxLines(7);text.setGravity(android.view.Gravity.TOP);text.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);text.setText(android.text.TextUtils.join("\n",c.expressions(command)));box.addView(text);
        if(command.id.startsWith("app.")&&!command.id.equals("app.navigation")){Button app=new Button(a);app.setText(VoiceUi.t(a,"Application cible : ")+c.app(command.id));app.setAllCaps(false);app.setOnClickListener(v->applications(a,c,command.id,()->app.setText(VoiceUi.t(a,"Application cible : ")+c.app(command.id))));box.addView(app);}
        if(VoiceInformation.key(command.id)!=null){Button source=new Button(a);source.setText(VoiceUi.t(a,"Choisir le signal véhicule de cette réponse"));source.setAllCaps(false);source.setOnClickListener(v->DbcSignalPicker.showSingle(a,VehicleDbc.getInstance(a),(dbc,signals,function)->{if(signals.isEmpty()){c.prefs.edit().remove("source."+command.id).apply();return;}DbcSignalPicker.Input input=signals.get(0);if(!VoiceInformation.unitMatches(VoiceInformation.key(command.id),input.signal.unit)){Toast.makeText(a,VoiceUi.t(a,"Unité incompatible avec cette réponse"),Toast.LENGTH_LONG).show();return;}try{org.json.JSONObject selected=new org.json.JSONObject();selected.put("dbc",dbc.fingerprint).put("bus",input.bus).put("signal",input.signal.key).put("unit",input.signal.unit);c.prefs.edit().putString("source."+command.id,selected.toString()).apply();source.setText(VoiceUi.t(a,"Signal : ")+input.signal.name);}catch(org.json.JSONException ignored){}}));box.addView(source);}
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(command.label).setView(box).setNegativeButton(VoiceUi.t(a,"Annuler"),null).setNeutralButton(VoiceUi.t(a,"Valeurs d'origine"),(d,w)->{c.prefs.edit().remove("expressions."+command.id).remove("enabled."+command.id).apply();refresh.run();}).setPositiveButton(VoiceUi.t(a,"Enregistrer"),null).create();
        dialog.setOnDismissListener(d->refresh.run());dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{c.save(command.id,enabled.isChecked(),text.getText().toString());dialog.dismiss();refresh.run();}catch(IllegalArgumentException e){text.setError(VoiceUi.t(a,e.getMessage()));}}));dialog.show();
    }
    private static void applications(Activity a,VoicePreferences c,String id,Runnable done){
        List<ResolveInfo> apps=a.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);Collections.sort(apps,(x,y)->x.loadLabel(a.getPackageManager()).toString().compareToIgnoreCase(y.loadLabel(a.getPackageManager()).toString()));
        String[] names=new String[apps.size()];for(int i=0;i<names.length;i++)names[i]=apps.get(i).loadLabel(a.getPackageManager())+" · "+apps.get(i).activityInfo.packageName;
        new AlertDialog.Builder(a).setTitle(VoiceUi.t(a,"Application à ouvrir")).setItems(names,(d,w)->{c.prefs.edit().putString("package."+id,apps.get(w).activityInfo.packageName).apply();done.run();}).show();
    }
    private static void voices(Activity a,VoicePreferences c,Runnable refresh){
        if(!VoicePreferences.googleTtsAvailable(a)){Toast.makeText(a,VoiceUi.t(a,"Moteur TTS Google absent ou désactivé"),Toast.LENGTH_LONG).show();return;}
        final TextToSpeech[] engine={null};final boolean[] closed={false};
        AlertDialog waiting=new AlertDialog.Builder(a).setMessage(VoiceUi.t(a,"Chargement des voix Google…")).setNegativeButton(VoiceUi.t(a,"Annuler"),null).create();waiting.setOnDismissListener(d->{closed[0]=true;if(engine[0]!=null)engine[0].shutdown();});waiting.show();
        engine[0]=new TextToSpeech(a,status->new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
            if(closed[0]||a.isFinishing()||a.isDestroyed()){if(engine[0]!=null)engine[0].shutdown();return;}if(status!=TextToSpeech.SUCCESS){waiting.dismiss();Toast.makeText(a,VoiceUi.t(a,"Voix Google indisponibles"),Toast.LENGTH_LONG).show();return;}
            Set<Voice> set=engine[0].getVoices();List<Voice> voices=new ArrayList<>();if(set!=null)for(Voice voice:set)if(voice.getLocale().getLanguage().equals(I18n.language(a)))voices.add(voice);Collections.sort(voices,(x,y)->(x.getLocale().toLanguageTag()+x.getName()).compareTo(y.getLocale().toLanguageTag()+y.getName()));
            String[] names=new String[voices.size()+1];names[0]=VoiceUi.t(a,"Voix par défaut de la langue");for(int i=0;i<voices.size();i++){Voice v=voices.get(i);names[i+1]=v.getLocale().getDisplayName(I18n.locale(a))+" · "+(v.isNetworkConnectionRequired()?VoiceUi.t(a,"en ligne"):VoiceUi.t(a,"locale"))+" · "+v.getName();}
            waiting.dismiss();if(a.isFinishing()||a.isDestroyed())return;new AlertDialog.Builder(a).setTitle(VoiceUi.t(a,"Voix Google des réponses")).setItems(names,(d,w)->{c.prefs.edit().putString(c.voiceKey(),w==0?"":voices.get(w-1).getName()).apply();refresh.run();}).setNegativeButton(VoiceUi.t(a,"Annuler"),null).show();
        }),"com.google.android.tts");
    }
}
