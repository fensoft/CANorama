package com.fensoft.c4;

import android.content.Context;
import org.json.*;
import java.util.*;

/** Signal identities, not received values or actions. Stored with dashboard data for atomic restore. */
final class FavoriteSignals {
    static final String STORE="favorite_signals";
    static final int LIMIT=2048;
    static String identity(JSONObject entry){return entry.optString("dbc")+";"+entry.optString("bus")+";"+entry.optString("signal");}
    static JSONArray validate(JSONArray entries){
        if(entries==null||entries.length()>LIMIT)throw new IllegalArgumentException("Liste de favoris invalide (2048 maximum)");
        Set<String> seen=new HashSet<>();JSONArray result=new JSONArray();
        try{for(int n=0;n<entries.length();n++){
            JSONObject item=entries.getJSONObject(n);
            String dbc=field(item,"dbc",64),bus=field(item,"bus",64),signal=field(item,"signal",256),name=field(item,"name",128);
            if(!dbc.matches("[0-9a-f]{64}")||!bus.equals("Confort")&&!bus.equals("Chargeur CD")||!seen.add(identity(item)))throw new IllegalArgumentException("Référence, bus ou doublon de favori invalide");
            result.put(new JSONObject().put("dbc",dbc).put("bus",bus).put("signal",signal).put("name",name));
        }}catch(JSONException e){throw new IllegalArgumentException("Favori invalide",e);}return result;
    }
    private static String field(JSONObject item,String key,int max)throws JSONException{
        Object value=item.get(key);if(!(value instanceof String)||((String)value).trim().isEmpty()||((String)value).length()>max)throw new IllegalArgumentException("Champ de favori invalide : "+key);return (String)value;
    }
    static JSONArray load(Context context){
        try{return validate(new JSONArray(DashboardConfig.prefs(context).getString(STORE,"[]")));}
        catch(JSONException e){throw new IllegalArgumentException("Favoris enregistrés invalides",e);}
    }
    static JSONArray merge(JSONArray local,JSONArray incoming){
        JSONArray result=validate(local),source=validate(incoming);Set<String> seen=new HashSet<>();
        for(int n=0;n<result.length();n++)seen.add(identity(result.optJSONObject(n)));
        for(int n=0;n<source.length();n++){JSONObject item=source.optJSONObject(n);if(seen.add(identity(item)))result.put(item);}
        return validate(result);
    }
    static String name(Context context,String dbc,String bus,String signal,String fallback){
        JSONArray all=load(context);for(int n=0;n<all.length();n++){JSONObject item=all.optJSONObject(n);if(item.optString("dbc").equals(dbc)&&item.optString("bus").equals(bus)&&item.optString("signal").equals(signal))return item.optString("name");}return fallback;
    }
    static void put(Context context,String dbc,String bus,String signal,String name){
        synchronized(DashboardConfig.class){try{
            JSONObject entry=new JSONObject().put("dbc",dbc).put("bus",bus).put("signal",signal).put("name",name.trim());
            JSONArray all=load(context),next=new JSONArray();boolean replaced=false;
            for(int n=0;n<all.length();n++){JSONObject old=all.getJSONObject(n);if(identity(old).equals(identity(entry))){next.put(entry);replaced=true;}else next.put(old);}
            if(!replaced)next.put(entry);save(context,next);
        }catch(JSONException e){throw new IllegalArgumentException(e);}}
    }
    static void remove(Context context,JSONObject entry){
        synchronized(DashboardConfig.class){JSONArray all=load(context),next=new JSONArray();for(int n=0;n<all.length();n++)if(!identity(all.optJSONObject(n)).equals(identity(entry)))next.put(all.optJSONObject(n));save(context,next);}
    }
    private static void save(Context context,JSONArray entries){if(!DashboardConfig.prefs(context).edit().putString(STORE,validate(entries).toString()).commit())throw new IllegalStateException("Impossible d’enregistrer les favoris");}
}
