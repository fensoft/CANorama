package com.fensoft.c4;

import java.text.Normalizer;
import java.util.*;

/** Deterministic French grammar. Only final recognition results may reach this class. */
final class VoiceCommands {
    static final class Action {
        final String id,label,group;final String[] expressions;
        Action(String id,String label,String group,String... expressions){this.id=id;this.label=label;this.group=group;this.expressions=expressions;}
    }
    private static Action a(String id,String label,String group,String... expressions){return new Action(id,label,group,expressions);}
    private static final List<Action> CATALOG=Collections.unmodifiableList(Arrays.asList(
        a("media.play","Lecture","Musique","lance la musique","mets la musique","reprends la lecture","remets la musique","lecture"),
        a("media.pause","Pause","Musique","pause","mets en pause","coupe la musique","arrête la musique"),
        a("media.toggle","Lecture / pause","Musique","lecture pause"),
        a("media.next","Piste suivante","Musique","suivant","morceau suivant","chanson suivante","piste suivante","passe au suivant","change de morceau"),
        a("media.previous","Piste précédente","Musique","précédent","morceau précédent","chanson précédente","piste précédente","reviens au morceau précédent"),
        a("app.navigation","Ouvrir la navigation","Applications","ouvre la navigation","affiche le GPS","ouvre le GPS"),
        a("app.waze","Ouvrir Waze","Applications","ouvre Waze","lance Waze","mets Waze"),
        a("app.maps","Ouvrir Google Maps","Applications","ouvre Maps","lance Google Maps","affiche Google Maps","ouvre Google Maps"),
        a("app.here","Ouvrir HERE","Applications","ouvre Here","lance Here WeGo"),
        a("app.spotify","Ouvrir Spotify","Applications","ouvre Spotify","lance Spotify","affiche Spotify"),
        a("app.radio","Ouvrir la radio","Applications","ouvre la radio","mets la radio","affiche la radio"),
        a("app.bluetooth","Ouvrir le téléphone Bluetooth","Applications","ouvre le Bluetooth","affiche le téléphone","ouvre le téléphone"),
        a("page.home","Accueil CANorama","CANorama","accueil","retourne à l'accueil","affiche l'accueil","ouvre CANorama","reviens à CANorama","retourne dans CANorama"),
        a("page.trips","Historique des trajets","CANorama","affiche les trajets","ouvre mes trajets","historique des trajets"),
        a("page.measures","Informations véhicule","CANorama","informations véhicule","affiche les données de la voiture","état du véhicule","affiche les mesures"),
        a("page.can","Journal CAN","CANorama","ouvre le CAN","affiche le bus CAN","ouvre le journal CAN"),
        a("page.settings","Réglages CANorama","CANorama","ouvre les réglages","ouvre les paramètres","paramètres de CANorama"),
        a("camera.show","Afficher la caméra","Affichage","affiche la caméra","ouvre la caméra","montre la caméra"),
        a("camera.hide","Fermer la caméra","Affichage","ferme la caméra","quitte la caméra","masque la caméra"),
        a("parking.show","Afficher le radar","Affichage","affiche le radar de recul","montre les capteurs de stationnement"),
        a("parking.hide","Masquer le radar","Affichage","masque le radar de recul","cache les capteurs de stationnement"),
        a("info.range","Autonomie restante","Informations","quelle autonomie reste-t-il","combien de kilomètres restants"),
        a("info.fuel","Carburant restant","Informations","quel est le niveau de carburant","combien de carburant reste-t-il"),
        a("info.average","Consommation moyenne","Informations","quelle est la consommation moyenne","combien je consomme"),
        a("info.outside","Température extérieure","Informations","quelle température fait-il dehors","température extérieure"),
        a("info.distance","Distance du trajet","Informations","quelle distance a-t-on parcourue","quelle distance avons-nous parcourue"),
        a("info.duration","Durée du trajet","Informations","depuis combien de temps je roule","durée du trajet"),
        a("nav.home","Aller à la maison","Navigation","rentre à la maison","emmène-moi à la maison","va à la maison"),
        a("nav.work","Aller au travail","Navigation","emmène-moi au travail","va au travail"),
        a("nav.destination","Aller vers une destination","Navigation","va à {destination}","navigue vers {destination}","emmène-moi à {destination}"),
        a("cancel","Annuler","Assistant","annule","laisse tomber","oublie","ferme l'assistant")
    ));
    static List<Action> catalog(){return CATALOG;}
    static Action action(String id){for(Action a:CATALOG)if(a.id.equals(id))return a;return null;}
    static Map<String,List<String>> defaults(){Map<String,List<String>> m=new LinkedHashMap<>();for(Action a:CATALOG)m.put(a.id,new ArrayList<>(Arrays.asList(a.expressions)));return m;}
    static String normalize(String s){return Normalizer.normalize(s==null?"":s.toLowerCase(Locale.FRANCE).replace("œ","oe"),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");}
    private static String polite(String s){String p="s il te plait ";if(s.startsWith(p))s=s.substring(p.length());if(s.endsWith(" s il te plait"))s=s.substring(0,s.length()-14).trim();return s;}
    static void validate(String id,List<String> expressions){
        if(action(id)==null||expressions.size()>80)throw new IllegalArgumentException("Action inconnue ou trop d'expressions");
        for(String s:expressions){if(s.length()>180||normalize(s).isEmpty())throw new IllegalArgumentException("Expression vide ou trop longue");int slot=s.indexOf("{destination}");if(s.contains("{")||s.contains("}")){if(!"nav.destination".equals(id)||slot<=0||s.indexOf("{",slot+1)>=0||s.indexOf("}",slot+13)>=0||normalize(s.substring(0,slot)).isEmpty())throw new IllegalArgumentException("Utiliser un seul {destination}, après une expression");}}
    }
    static final class Match {
        final String id,argument;final List<String> ids;
        Match(LinkedHashMap<String,String> hits){ids=Collections.unmodifiableList(new ArrayList<>(hits.keySet()));id=ids.size()==1?ids.get(0):"";argument=ids.size()==1?hits.get(id):"";}
    }
    static Match resolve(String raw,Map<String,List<String>> config){
        String text=polite(normalize(raw));LinkedHashMap<String,String> hits=new LinkedHashMap<>();if(text.isEmpty()||text.length()>1000)return new Match(hits);
        // Literal expressions have priority over destination templates (e.g. "va à la maison").
        for(Action a:CATALOG){List<String> expressions=config.get(a.id);if(expressions==null)continue;for(String e:expressions)if(!e.contains("{destination}")&&text.equals(normalize(e)))hits.put(a.id,"");}
        if(!hits.isEmpty())return new Match(hits);
        List<String> templates=config.get("nav.destination");if(templates!=null)for(String e:templates){int slot=e.indexOf("{destination}");if(slot<0)continue;String start=normalize(e.substring(0,slot)),end=normalize(e.substring(slot+13));if(start.isEmpty()||!text.startsWith(start+" ")||(!end.isEmpty()&&!text.endsWith(" "+end)))continue;int stop=end.isEmpty()?text.length():text.length()-end.length()-1;String value=text.substring(start.length()+1,Math.max(start.length()+1,stop)).trim();if(!value.isEmpty()&&value.length()<=300)hits.put("nav.destination",value);}
        return new Match(hits);
    }
}
