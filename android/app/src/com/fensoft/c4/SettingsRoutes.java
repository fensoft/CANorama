package com.fensoft.c4;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Android-free, canonical settings ownership and legacy preference migration. */
final class SettingsRoutes {
    interface Titles { String title(String source); }
    static final class Route {
        final String id,parent,family,title,icon;
        private final String aliases;
        Route(String id,String parent,String family,String title,String icon,String aliases){
            this.id=id;this.parent=parent;this.family=family;this.title=title;this.icon=icon;this.aliases=aliases;
        }
    }
    private static final Map<String,Route> ROUTES=new LinkedHashMap<>();
    static {
        add("overview",null,"overview","Résumé","lucide_layout_grid","overview accueil résumé status");
        family("vehicle_group","Véhicule","lucide_car_front");
        family("display_group","Écran","lucide_pencil");
        family("commands_group","Commandes","lucide_link");
        family("connections_group","Connexions","lucide_radio");
        family("data_group","Données","lucide_history");
        family("system_group","Système","lucide_settings");
        leaf("vehicle","vehicle_group","Véhicule et DBC","vehicle reference voiture dbc");
        leaf("favorites","vehicle_group","Signaux favoris","favorites signaux apprentissage découverte");
        leaf("appearance","display_group","Langue et apparence","appearance language langue theme fond luminosité");
        leaf("dashboard","display_group","Pages et widgets","dashboard widgets pages édition tableau de bord");
        leaf("overlays","display_group","Superpositions","overlay affichage flottant");
        leaf("associations","commands_group","Touches et automatismes","association associations touches key signal filtres fonctions");
        leaf("voice","commands_group","Assistant vocal","voice vocal tts gps domicile travail");
        leaf("voice_preferences","voice","Voix et navigation","voix voice tts gps maison travail navigation confirmations");
        leaf("plugins","commands_group","Plugins ESP","plugin plugins catalogue esp");
        leaf("can","connections_group","ESP / simulateur Windows","liaison can usb tcp connexion esp");
        leaf("sync","connections_group","Home Assistant","sync synchronisation home assistant pairing identité adresse ha");
        leaf("sync_status","sync","État de la synchronisation","home assistant synchronisation trajets captures dbc état");
        leaf("sources","connections_group","Sources Android","sources intégrations navigation android");
        leaf("esp_info","connections_group","Informations ESP","esp identité version revision recovery");
        leaf("backup_save","data_group","Sauvegarder","backup save sauvegarde cloud local");
        leaf("backup_restore","data_group","Restaurer","restore restauration presets fusion annuler");
        leaf("exports","data_group","Exporter","exports dbc csv zip capture autonome");
        leaf("updates","system_group","Mises à jour","updates version android esp");
        leaf("android_updates","updates","Mise à jour Android","android apk téléchargement installation update");
        leaf("esp_firmware","updates","Firmware ESP","firmware esp github mise à jour update");
        leaf("permissions","system_group","Autorisations Android","permissions micro notification superposition accueil");
        leaf("applications","system_group","Applications et démarrage","applications startup démarrage adb zlink");
        leaf("diagnostics","system_group","Diagnostic et maintenance","diagnostics usb key transcription ylog logs maintenance");
        leaf("about","system_group","À propos","about version build github notes confidentialité privacy");
    }
    private static void family(String id,String title,String icon){add(id,"overview",id,title,icon,"");}
    private static void leaf(String id,String parent,String title,String aliases){Route owner=ROUTES.get(parent);add(id,parent,owner.family,title,owner.icon,aliases);}
    private static void add(String id,String parent,String family,String title,String icon,String aliases){
        if(ROUTES.containsKey(id))throw new IllegalStateException("Duplicate settings route: "+id);
        ROUTES.put(id,new Route(id,parent,family,title,icon,aliases));
    }
    static String normalize(String id){
        if("backup".equals(id))return "backup_save";
        return ROUTES.containsKey(id)?id:"overview";
    }
    static Route get(String id){return ROUTES.get(normalize(id));}
    static String parent(String id){return get(id).parent;}
    static String family(String id){return get(id).family;}
    static List<Route> all(){return Collections.unmodifiableList(new ArrayList<>(ROUTES.values()));}
    static List<Route> rail(){List<Route> routes=new ArrayList<>();for(Route r:ROUTES.values())if(r.id.equals("overview")||r.id.equals(r.family))routes.add(r);return Collections.unmodifiableList(routes);}
    static List<Route> children(String id){List<Route> routes=new ArrayList<>();String route=normalize(id);for(Route r:ROUTES.values())if(route.equals(r.parent))routes.add(r);return Collections.unmodifiableList(routes);}
    static List<Route> search(String query,Titles titles){
        String normalized=fold(query).trim();if(normalized.isEmpty())return Collections.emptyList();
        String[] words=normalized.split("\\s+");List<Route> matches=new ArrayList<>();
        for(Route r:ROUTES.values()){
            String haystack=fold(r.title+" "+(titles==null?"":titles.title(r.title))+" "+r.aliases+" "+r.id.replace('_',' '));
            boolean match=true;for(String word:words)if(!haystack.contains(word)){match=false;break;}
            if(match)matches.add(r);
        }
        return Collections.unmodifiableList(matches);
    }
    private static String fold(String value){return Normalizer.normalize(value==null?"":value,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replace("œ","oe").replace('’','\'');}
    private SettingsRoutes(){}
}
