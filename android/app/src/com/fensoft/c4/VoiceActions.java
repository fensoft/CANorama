package com.fensoft.c4;

import android.content.*;
import android.media.AudioManager;
import android.net.Uri;
import android.view.KeyEvent;
import org.json.JSONObject;
import java.util.*;

/** Whitelisted outputs; recognized speech is never parsed as an Intent or executable URI. */
final class VoiceActions {
    interface Base {void action(String action);}
    static final String PAGE_EXTRA="com.fensoft.c4.VOICE_PAGE";
    static final class Reply {final String text;final boolean information;Reply(String text,boolean info){this.text=text;information=info;}}
    private final Context context;
    private final VoicePreferences config;
    private final Base base;
    VoiceActions(Context c,VoicePreferences config,Base base){context=c;this.config=config;this.base=base;}
    static boolean pageAllowed(String page){return Arrays.asList("Trajet","Historique","CAN logger","Réglages").contains(page);}
    static void media(Context c,String id){
        int key;switch(id){case "media.play":key=KeyEvent.KEYCODE_MEDIA_PLAY;break;case "media.pause":key=KeyEvent.KEYCODE_MEDIA_PAUSE;break;case "media.next":key=KeyEvent.KEYCODE_MEDIA_NEXT;break;case "media.previous":key=KeyEvent.KEYCODE_MEDIA_PREVIOUS;break;case "media.toggle":key=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;break;default:throw new IllegalArgumentException("Média inconnu");}
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
    }
    Reply execute(VoiceCommands.Match match){
        VoiceCommands.Action a=VoiceCommands.action(match.id,I18n.language(context));if(a==null)return new Reply(VoiceUi.t(context,"Commande non reconnue"),false);
        try{
            if(a.id.equals("cancel"))return new Reply(VoiceUi.t(context,"Annulé"),false);
            if(a.id.startsWith("media.")){media(context,a.id);return new Reply(a.label,false);}
            if(a.id.startsWith("app.")){String pkg=config.app(a.id);Intent open=context.getPackageManager().getLaunchIntentForPackage(pkg);if(open==null)return new Reply(VoiceUi.t(context,"Application indisponible. Choisissez sa cible dans Réglages > Vocal."),true);context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return new Reply(a.label,false);}
            if(a.id.startsWith("page.")){String page;switch(a.id){case "page.trips":page="Historique";break;case "page.can":page="CAN logger";break;case "page.settings":page="Réglages";break;default:page="Trajet";}context.startActivity(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(PAGE_EXTRA,page));return new Reply(a.label,false);}
            if(a.id.startsWith("camera.")||a.id.startsWith("parking.")){String action;switch(a.id){case "camera.show":action="Caméra";break;case "camera.hide":action="Quitter caméra";break;case "parking.show":action=SignalAssociation.PARKING_SHOW;break;default:action=SignalAssociation.PARKING_HIDE;}base.action(action);return new Reply(a.label+VoiceUi.t(context," · demandé"),false);}
            if(a.id.startsWith("info."))return information(a.id);
            if(a.id.startsWith("nav.")){
                Map<String,String> favorites=config.favorites();
                if(a.id.equals("nav.destination")&&VoiceDestinations.explicitFavorite(match.argument)&&VoiceDestinations.favorite(match.argument,favorites)==null)return new Reply(config.missingFavorite(),true);
                String destination=a.id.equals("nav.home")?VoiceUi.t(context,"Maison"):a.id.equals("nav.work")?VoiceUi.t(context,"Travail"):match.argument;
                return navigate(a.id,match.argument,destination,favorites);
            }
            return new Reply(VoiceUi.t(context,"Action indisponible"),true);
        }catch(RuntimeException e){return new Reply(VoiceUi.t(context,"Impossible d'effectuer cette action"),true);}
    }
    Reply navigateAddress(String address,String label){return navigate("nav.address",address,label,Collections.emptyMap());}
    private Reply navigate(String action,String argument,String label,Map<String,String> favorites){
        try{
            String pkg=config.prefs.getString("navigation_package","com.waze"),url=action.equals("nav.address")?VoiceDestinations.addressUrl(pkg,argument):VoiceDestinations.url(pkg,action,argument,config.prefs.getString("home",""),config.prefs.getString("work",""),favorites);
            Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(intent.resolveActivity(context.getPackageManager())==null)return new Reply(VoiceUi.t(context,"Application de navigation indisponible"),true);
            context.startActivity(intent);return new Reply(VoiceUi.t(context,"Destination transmise : ")+label,false);
        }catch(IllegalArgumentException error){return new Reply(VoiceUi.t(context,"Configurez cette destination dans Réglages > Vocal."),true);}
        catch(RuntimeException error){return new Reply(VoiceUi.t(context,"Impossible d'ouvrir l'application GPS"),true);}
    }
    private Reply information(String id){
        JSONObject snapshot=SimulationService.snapshot();Map<String,Object> state=new HashMap<>();
        Iterator<String> keys=snapshot.keys();while(keys.hasNext()){String key=keys.next();state.put(key,snapshot.opt(key));}
        String key=VoiceInformation.key(id);
        if(key!=null&&config.prefs.contains("source."+id)){
            state.remove(key);state.put("voiceFresh."+key,false);
            try{JSONObject source=new JSONObject(config.prefs.getString("source."+id,"{}"));VehicleDbc vehicle=VehicleDbc.getInstance(context);DbcCatalogue dbc=vehicle.catalogue();
                if(dbc!=null&&dbc.fingerprint.equals(source.optString("dbc"))&&VoiceInformation.unitMatches(key,source.optString("unit"))){String value=SimulationService.signalValues(dbc,vehicle.selectionRevision()).get(source.getString("bus")+";"+source.getString("signal"));if(value!=null){double decoded=Double.parseDouble(value);if(!Double.isNaN(decoded)&&!Double.isInfinite(decoded)){state.put(key,decoded);state.put("voiceFresh."+key,true);state.put("esp",true);}}}
            }catch(Exception ignored){}
        }
        return new Reply(VoiceInformation.answer(id,state,System.currentTimeMillis(),I18n.language(context)),true);
    }
}
