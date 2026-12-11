package com.fensoft.c4;
import java.util.*;

/** No simulated/default readings: absent, stale and incomplete values stay unavailable. */
final class VoiceInformation {
    static List<String> requiredSignals(String id){if(id.equals("info.duration"))return Arrays.asList("ignition","rpm");if(id.equals("info.distance"))return Arrays.asList("ignition","rpm","speed","fuel");String key=key(id);return key==null?Collections.emptyList():Collections.singletonList(key);}
    static String key(String id){return id.equals("info.average")?"averageFuel":id.equals("info.range")?"range":id.equals("info.fuel")?"fuelLevel":id.equals("info.outside")?"outsideTemp":null;}
    static boolean unitMatches(String key,String unit){String u=unit.toLowerCase(Locale.ROOT).replace(" ","");return key.equals("range")?u.equals("km"):key.equals("fuelLevel")?u.equals("%"):key.equals("averageFuel")?u.equals("l/100km"):key.equals("outsideTemp")&&(u.equals("°c")||u.equals("degc")||u.equals("c"));}
    static final String UNAVAILABLE="Cette information n'est pas disponible actuellement";
    private static double number(Map<String,Object> state,String key){Object value=state.get(key);return value instanceof Number?((Number)value).doubleValue():Double.NaN;}
    private static boolean finite(double value){return !Double.isNaN(value)&&!Double.isInfinite(value);}
    static String answer(String id,Map<String,Object> state,long now){
        return answer(id,state,now,"fr");
    }
    static String answer(String id,Map<String,Object> state,long now,String language){
        String lang=VoiceLanguages.language(language);Locale locale=VoiceLanguages.locale(lang);
        double started=number(state,"tripStarted");boolean ongoing=finite(started)&&started>0&&now>=started;
        if(id.equals("info.duration")&&ongoing){long minutes=(long)((now-started)/60000);String suffix=lang.equals("it")?(minutes==1?"o":"i"):lang.equals("de")?(minutes==1?"":"n"):(minutes==1?"":"s");return String.format(locale,VoiceTranslations.t(lang,"Trajet en cours depuis %d minute%s").replace("minute%s",lang.equals("it")?"minut%s":"minute%s"),minutes,suffix);}
        if(id.equals("info.distance")&&ongoing&&Boolean.TRUE.equals(state.get("tripComplete"))){double distance=number(state,"tripDistance");if(finite(distance)&&distance>=0)return String.format(locale,VoiceTranslations.t(lang,"Distance parcourue : %.1f kilomètres"),distance);}
        String key=key(id);
        if(key!=null&&Boolean.TRUE.equals(state.get("esp"))&&Boolean.TRUE.equals(state.get("voiceFresh."+key))){double value=number(state,key);if(finite(value)){String unit=key.equals("averageFuel")?"litres aux cent kilomètres":key.equals("range")?"kilomètres":key.equals("fuelLevel")?"pour cent":"degrés";return String.format(locale,"%s : %.1f %s",VoiceCommands.action(id,lang).label,value,VoiceTranslations.t(lang,unit));}}
        return VoiceTranslations.t(lang,UNAVAILABLE);
    }
}
