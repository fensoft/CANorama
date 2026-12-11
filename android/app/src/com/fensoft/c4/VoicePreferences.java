package com.fensoft.c4;
import android.content.*;
import org.json.*;
import java.util.*;

final class VoicePreferences {
    static final String NAME="voice_commands_v1",CAN_ACTION="Assistant vocal";
    final SharedPreferences prefs;
    private final Context context;
    String voiceKey(){return "tts_voice."+I18n.language(context);}
    String voice(){return prefs.getString(voiceKey(),I18n.language(context).equals("fr")?prefs.getString("tts_voice",""):"");}
    VoicePreferences(Context c){context=c.getApplicationContext();prefs=c.getSharedPreferences(NAME,Context.MODE_PRIVATE);}
    Map<String,String> favorites(){
        if(FavoriteAddressesStore.configured(context)){try{return new FavoriteAddressesStore(context).view().favorites();}catch(java.io.IOException error){return new LinkedHashMap<>();}}
        // Historical local favorites are preserved, but never mixed with a paired HA account.
        Map<String,String> result=new LinkedHashMap<>();try{JSONArray rows=new JSONArray(prefs.getString("waze_favorites","[]"));for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);result.put(row.getString("name"),row.getString("target"));}}catch(JSONException ignored){}return result;
    }
    String missingFavorite(){return FavoriteAddressesStore.configured(context)&&new FavoriteAddressesStore(context).cached()==null?VoiceUi.t(context,"Chargez les adresses depuis Réglages > Synchronisation · HA > Adresses favorites · Home Assistant."):VoiceUi.t(context,"Favori absent ou désactivé. Vérifiez les adresses favorites dans Home Assistant.");}
    void saveFavorites(Map<String,String> values){JSONArray rows=new JSONArray();for(Map.Entry<String,String> entry:values.entrySet())try{VoiceDestinations.validateTarget(entry.getValue());JSONObject row=new JSONObject();row.put("name",entry.getKey()).put("target",entry.getValue());rows.put(row);}catch(JSONException e){throw new IllegalArgumentException(VoiceUi.t(context,"Favori invalide"));}prefs.edit().putString("waze_favorites",rows.toString()).apply();}
    static boolean googleTtsAvailable(Context c){try{if(!c.getPackageManager().getApplicationInfo("com.google.android.tts",0).enabled)return false;return !c.getPackageManager().queryIntentServices(new Intent(android.speech.tts.TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage("com.google.android.tts"),0).isEmpty();}catch(android.content.pm.PackageManager.NameNotFoundException e){return false;}}
    Map<String,List<String>> grammar(){Map<String,List<String>> result=VoiceCommands.defaults(I18n.language(context));for(VoiceCommands.Action a:VoiceCommands.catalog(I18n.language(context))){
        if(!prefs.getBoolean("enabled."+a.id,true)){result.remove(a.id);continue;}
        if(prefs.contains("expressions."+a.id))try{JSONArray array=new JSONArray(prefs.getString("expressions."+a.id,"[]"));List<String> expressions=new ArrayList<>();for(int i=0;i<array.length();i++)expressions.add(array.getString(i));VoiceCommands.validate(a.id,expressions);result.put(a.id,expressions);}catch(JSONException|IllegalArgumentException ignored){}
    }return result;}
    List<String> expressions(VoiceCommands.Action a){if(prefs.contains("expressions."+a.id))try{JSONArray array=new JSONArray(prefs.getString("expressions."+a.id,"[]"));List<String> list=new ArrayList<>();for(int i=0;i<array.length();i++)list.add(array.getString(i));VoiceCommands.validate(a.id,list);return list;}catch(JSONException|IllegalArgumentException ignored){}return new ArrayList<>(Arrays.asList(a.expressions));}
    void save(String id,boolean enabled,String text){List<String> values=new ArrayList<>();for(String line:text.split("\\r?\\n")){line=line.trim();if(!line.isEmpty()&&!values.contains(line))values.add(line);}VoiceCommands.validate(id,values);if(enabled&&values.isEmpty())throw new IllegalArgumentException(VoiceUi.t(context,"Ajouter une expression ou désactiver l'action"));prefs.edit().putBoolean("enabled."+id,enabled).putString("expressions."+id,new JSONArray(values).toString()).apply();}
    String app(String id){String fallback;switch(id){case "app.maps":fallback="com.google.android.apps.maps";break;case "app.here":fallback="com.here.app.maps";break;case "app.spotify":fallback="com.spotify.music";break;case "app.radio":fallback="com.txz.radio";break;case "app.bluetooth":fallback="com.qf.bluetooth";break;case "app.zlink":fallback="com.zjinnova.zlink";break;default:fallback="com.waze";}return prefs.getString("package."+id,fallback);}
}
