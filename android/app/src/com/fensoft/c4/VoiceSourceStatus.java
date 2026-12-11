package com.fensoft.c4;
import android.content.Context;
import org.json.*;
import java.util.*;

/** Configuration status, not a claim that a live frame has just arrived. */
final class VoiceSourceStatus {
    private static String signalLabel(Context context,String key){switch(key){case "ignition":return VoiceUi.t(context,"contact");case "rpm":return VoiceUi.t(context,"régime moteur");case "speed":return VoiceUi.t(context,"vitesse");case "fuel":return VoiceUi.t(context,"consommation");default:return key;}}
    static String missing(Context context,VoicePreferences config,String action){
        String key=VoiceInformation.key(action);List<String> dependencies=VoiceInformation.requiredSignals(action);if(dependencies.isEmpty())return null;
        VehicleDbc vehicle=VehicleDbc.getInstance(context);DbcCatalogue dbc=vehicle.catalogue();
        if(key!=null&&config.prefs.contains("source."+action))try{
            JSONObject source=new JSONObject(config.prefs.getString("source."+action,"{}"));
            if(dbc==null)return VoiceUi.t(context,"DBC non chargée");
            if(!dbc.fingerprint.equals(source.optString("dbc")))return VoiceUi.t(context,"Signal associé à une autre DBC");
            if(!VoiceInformation.unitMatches(key,source.optString("unit")))return VoiceUi.t(context,"Unité du signal incompatible");
            for(DbcCatalogue.SignalInfo signal:dbc.signalDefinitions())if(signal.key.equals(source.optString("signal")))return null;
            return VoiceUi.t(context,"Signal introuvable dans la DBC");
        }catch(JSONException e){return VoiceUi.t(context,"Association de signal invalide");}
        JSONObject state=SimulationService.snapshot();
        if(key==null&&state.optLong("tripStarted",0)>0&&(action.equals("info.duration")||state.optBoolean("tripComplete")))return null;
        Map<String,DashboardLayout.Source> channels=Collections.emptyMap();
        if(dbc!=null){
            android.content.SharedPreferences prefs=DashboardConfig.prefs(context);
            List<DashboardLayout.Item> items=DashboardConfig.decode(prefs.getString(DashboardConfig.WIDGETS,"[]"),false);items.addAll(DashboardConfig.decode(prefs.getString(DashboardConfig.OVERLAYS,"[]"),true));
            channels=DashboardLayout.channels(items);
        }
        for(String dependency:dependencies){
            if(state.has(dependency))continue;
            DashboardLayout.Source source=channels.get(dependency);
            if(source==null||dbc==null||!dbc.fingerprint.equals(source.dbc))return key==null?VoiceUi.t(context,"Signal de trajet manquant : ")+signalLabel(context,dependency):VoiceUi.t(context,"Aucun signal associé");
            boolean signalPresent=false,guardPresent=source.guardSignal.isEmpty();for(DbcCatalogue.SignalInfo signal:dbc.signalDefinitions()){if(signal.key.equals(source.signal))signalPresent=true;if(signal.key.equals(source.guardSignal))guardPresent=true;}
            if(!guardPresent||(!signalPresent&&source.recipe.isEmpty()))return VoiceUi.t(context,"Signal associé introuvable dans la DBC");
        }
        return null;
    }
}
