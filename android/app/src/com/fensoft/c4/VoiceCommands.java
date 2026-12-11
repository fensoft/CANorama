package com.fensoft.c4;

import java.text.Normalizer;
import java.util.*;

/** Deterministic localized grammar. Only final recognition results may reach this class. */
final class VoiceCommands {
    static final class Action {
        final String id,label,group;final String[] expressions;
        private final Set<String> literals=new HashSet<>();
        Action(String id,String label,String group,String... expressions){
            this.id=id;this.label=label;this.group=group;this.expressions=expressions;
            for(String expression:expressions)if(!expression.contains("{destination}"))literals.add(normalize(expression));
        }
    }
    private static Action a(String id,String label,String group,String... expressions){
        List<String> all=new ArrayList<>(Arrays.asList(expressions));
        String extra;
        switch(id){
            case "media.play":extra="joue la musique|jouer la musique|jouer de la musique|lancer la musique|mettre la musique|mets de la musique|reprendre la lecture|reprends la musique|relance la musique|démarre la musique|démarrer la musique|remettre la musique|play";break;
            case "media.pause":extra="mettre en pause|mettre la musique en pause|mets la musique en pause|pause la musique|arrêter la musique|stop la musique|stop musique|stoppe la musique|couper la musique|suspendre la lecture|arrête la lecture";break;
            case "media.toggle":extra="lecture ou pause|play pause|basculer la lecture";break;
            case "media.next":extra="chanson d'après|morceau d'après|titre suivant|prochain morceau|prochaine chanson|piste d'après|passe à la chanson suivante|passe au morceau suivant|passe à la piste suivante|musique suivante|change de chanson|change la musique";break;
            case "media.previous":extra="titre précédent|chanson d'avant|morceau d'avant|piste d'avant|musique précédente|reviens à la chanson précédente|reviens au titre précédent|retour au morceau précédent";break;
            case "app.navigation":extra="ouvrir la navigation|lance la navigation|lancer la navigation|affiche la navigation|ouvrir le GPS|lance le GPS|lancer le GPS|mets le GPS|GPS|navigation";break;
            case "app.waze":extra="ouvrir Waze|lancer Waze|affiche Waze|afficher Waze|démarre Waze|démarrer Waze|Waze";break;
            case "app.maps":extra="ouvrir Maps|lance Maps|lancer Maps|mets Maps|affiche Maps|ouvrir Google Maps|lancer Google Maps|mets Google Maps|Google Maps";break;
            case "app.here":extra="ouvrir Here|lancer Here|lance Here|ouvre Here WeGo|ouvrir Here WeGo|lancer Here WeGo|affiche Here|mets Here WeGo";break;
            case "app.spotify":extra="ouvrir Spotify|lancer Spotify|mets Spotify|mettre Spotify|démarre Spotify|démarrer Spotify|Spotify";break;
            case "app.radio":extra="ouvrir la radio|lance la radio|lancer la radio|allume la radio|allumer la radio|mettre la radio|écouter la radio|radio";break;
            case "app.bluetooth":extra="ouvrir le Bluetooth|lance le Bluetooth|affiche le Bluetooth|ouvrir le téléphone|lance le téléphone|téléphone|téléphone Bluetooth|ouvre le téléphone Bluetooth|ouvrir le téléphone Bluetooth";break;
            case "page.home":extra="reviens à l'accueil|revenir à l'accueil|retour à l'accueil|retour accueil|afficher l'accueil|ouvrir CANorama|affiche CANorama|lance CANorama|revenir à CANorama|tableau de bord|affiche le tableau de bord|ouvrir le tableau de bord";break;
            case "page.trips":extra="historique de mes trajets|afficher les trajets|ouvrir les trajets|ouvre les trajets|mes trajets|affiche mes trajets|ouvre l'historique|affiche l'historique des trajets|historique des voyages";break;
            case "page.measures":extra="infos véhicule|infos voiture|informations voiture|affiche les informations du véhicule|afficher les mesures|ouvre les mesures|mesures du véhicule|état de la voiture|données du véhicule";break;
            case "page.can":extra="journal CAN|ouvrir le CAN|ouvrir le journal CAN|afficher le bus CAN|affiche le journal CAN|ouvre le logger CAN|CAN logger";break;
            case "page.settings":extra="ouvrir les réglages|ouvrir les paramètres|affiche les réglages|affiche les paramètres|afficher les paramètres|réglages|paramètres|réglages de CANorama|ouvre les paramètres de CANorama";break;
            case "camera.show":extra="afficher la caméra|ouvrir la caméra|montrer la caméra|mets la caméra|active la caméra|caméra|caméra de recul|affiche la caméra de recul|afficher la caméra de recul|ouvre la caméra de recul|allume la caméra";break;
            case "camera.hide":extra="fermer la caméra|quitter la caméra|masquer la caméra|cache la caméra|cacher la caméra|désactive la caméra|coupe la caméra|ferme la caméra de recul|éteins la caméra";break;
            case "parking.show":extra="affiche le radar|afficher le radar|ouvre le radar|montre le radar|radar de recul|afficher le radar de recul|affiche les capteurs de stationnement|active le radar de recul|aide au stationnement";break;
            case "parking.hide":extra="masque le radar|cache le radar|cacher le radar|ferme le radar|masquer le radar de recul|cache le radar de recul|ferme le radar de recul|masque les capteurs de stationnement|désactive le radar de recul";break;
            case "info.range":extra="autonomie|autonomie restante|quelle est l'autonomie|quelle est mon autonomie|combien d'autonomie reste-t-il|combien de kilomètres puis-je encore faire|combien de kilomètres je peux encore faire|combien de kilomètres reste-t-il|combien de bornes il me reste";break;
            case "info.fuel":extra="carburant restant|niveau de carburant|niveau d'essence|combien reste-t-il d'essence|combien il reste d'essence|combien reste-t-il de carburant|combien de gasoil reste-t-il|combien de gazole reste-t-il|quel est le niveau d'essence";break;
            case "info.average":extra="consommation moyenne|conso moyenne|quelle est ma consommation|quelle est la conso moyenne|combien consomme la voiture|combien consomme le véhicule|quelle est ma consommation moyenne";break;
            case "info.outside":extra="combien fait-il dehors|combien il fait dehors|il fait combien dehors|quelle est la température extérieure|température dehors|température à l'extérieur|quelle température dehors|combien de degrés fait-il dehors";break;
            case "info.distance":extra="distance parcourue|distance du trajet|combien de kilomètres avons-nous parcourus|combien de kilomètres j'ai parcouru|combien de kilomètres parcourus|on a roulé combien de kilomètres|quelle distance parcourue";break;
            case "info.duration":extra="temps de conduite|temps de trajet|durée de conduite|depuis combien de temps on roule|depuis combien de temps je conduis|combien de temps avons-nous roulé|ça fait combien de temps que je roule";break;
            case "cancel":extra="annuler|annulation|oublie ça|laisse faire|abandonne|abandonner|fermer l'assistant|quitte l'assistant|arrête l'assistant|stop|stoppe l'assistant";break;
            default:extra="";
        }
        if(!extra.isEmpty())for(String expression:extra.split("\\|"))if(!all.contains(expression))all.add(expression);
        moreExpressions(id,all);
        Map<String,String> unique=new LinkedHashMap<>();
        for(String expression:all)if(!unique.containsKey(normalize(expression)))unique.put(normalize(expression),expression);
        return new Action(id,label,group,unique.values().toArray(new String[0]));
    }
    private static void forms(List<String> expressions,String prefixes,String objects){
        for(String prefix:prefixes.split("\\|"))for(String object:objects.split("\\|"))expressions.add((prefix+" "+object).trim());
    }
    private static void moreExpressions(String id,List<String> expressions){
        String objects="",extra="";
        switch(id){
            case "app.navigation":objects="le GPS|la navigation|le navigateur GPS|la navigation GPS";break;
            case "app.waze":objects="Waze|l'application Waze";break;
            case "app.maps":objects="Maps|Google Maps|Google Map|l'application Maps";break;
            case "app.here":objects="Here|Here WeGo|Here We Go";break;
            case "app.spotify":objects="Spotify|l'application Spotify";break;
            case "app.radio":objects="la radio|l'application radio";extra="écoute la radio|écouter la radio|remets la radio|remettre la radio";break;
            case "app.bluetooth":objects="le Bluetooth|le téléphone|le téléphone Bluetooth|le kit mains libres";break;
            case "app.zlink":objects="ZLink|Z Link|Zed Link|Zède Link|CarPlay|Car Play|le CarPlay|Apple CarPlay|Apple Car Play|Android Auto|AndroidAuto|la projection du téléphone|la projection téléphone";
                forms(expressions,"connecte|connecter|connexion|connexion à","CarPlay|Android Auto");break;
            case "media.play":extra="reprendre la musique|fais jouer la musique|remets le son|reprends le morceau|reprends la chanson|reprends le titre|continue la musique|continuer la lecture|continue la lecture|relancer la musique|reprendre le morceau|remettre la lecture|lire la musique|joue de la musique|mets un peu de musique|un peu de musique|envoie la musique|balance la musique|fais péter la musique|musique";break;
            case "media.pause":extra="suspends la musique|suspendre la musique|arrêter la lecture|arrête le morceau|arrête la chanson|pause lecture|pause musique|mets le morceau en pause|mets la chanson en pause|mettre le morceau en pause|interromps la musique|interrompre la lecture|stop lecture|stoppe la lecture|suspends la lecture";break;
            case "media.toggle":extra="mettre lecture pause|bascule lecture pause|alterne lecture pause|basculer lecture pause|play ou pause|lecture et pause";break;
            case "media.next":extra="passe au titre suivant|saute cette chanson|saute ce morceau|saute ce titre|passe cette chanson|passe ce morceau|la suivante|le suivant|chanson suivante s'il te plaît|titre d'après|musique d'après|passe à la suivante|passer au suivant|passer à la chanson suivante|passer à la piste suivante|prochain titre|la prochaine chanson|le prochain morceau|change de titre|passe une autre chanson|passe à un autre morceau";break;
            case "media.previous":extra="retour à la chanson précédente|remets la chanson d'avant|la précédente|le précédent|titre d'avant|chanson précédente|retour au titre précédent|reviens à la piste précédente|reviens à la précédente|revenir au précédent|passe à la chanson précédente|passer au précédent|passer à la piste précédente|remets le morceau précédent|remets le titre précédent|la chanson d'avant|le morceau d'avant";break;
            case "page.home":objects="l'accueil|le tableau de bord|CANorama|cano rama";extra="revenir au tableau de bord|retour au tableau de bord|reviens au tableau de bord|reviens sur CANorama|retour sur CANorama|retour CANorama|écran d'accueil|page d'accueil|affiche la page d'accueil";break;
            case "page.trips":objects="les trajets|mes trajets|l'historique des trajets|l'historique|les anciens trajets|l'historique de mes trajets";extra="liste des trajets|mes derniers trajets|historique des déplacements|affiche mes derniers trajets";break;
            case "page.measures":objects="les infos voiture|les infos véhicule|les informations du véhicule|les données véhicule|les mesures|l'état du véhicule";extra="infos de la voiture|informations de la voiture|données voiture|état voiture|mesures véhicule|montre les données de la voiture";break;
            case "page.can":objects="le journal CAN|le bus CAN|le CAN|le logger CAN|les trames CAN";extra="journal du CAN|journal du bus CAN|trames CAN|affiche le journal du bus CAN";break;
            case "page.settings":objects="les réglages|les paramètres|les réglages de CANorama|les paramètres de CANorama";extra="va dans les réglages|aller dans les réglages|va dans les paramètres|aller dans les paramètres|retour aux réglages|menu des réglages|menu paramètres|affiche le menu des paramètres";break;
            case "camera.show":objects="la caméra|la caméra de recul|la caméra arrière|la vue caméra|la vue arrière";extra="vue arrière|caméra arrière|affiche la vue de recul";break;
            case "camera.hide":forms(expressions,"cache|cacher|masque|masquer|ferme|fermer|quitte|quitter|désactive|désactiver|coupe|couper|éteins|éteindre","la caméra|la caméra de recul|la caméra arrière|la vue caméra|la vue arrière");break;
            case "parking.show":objects="le radar|le radar de recul|les radars de recul|l'aide au stationnement|les capteurs de stationnement|l'aide au parking";extra="radar de stationnement|capteurs de stationnement|radars de recul|affiche les distances de stationnement";break;
            case "parking.hide":forms(expressions,"cache|cacher|masque|masquer|ferme|fermer|quitte|quitter|désactive|désactiver","le radar|le radar de recul|les radars de recul|l'aide au stationnement|les capteurs de stationnement|l'aide au parking");break;
            case "info.range":extra="je peux faire encore combien de kilomètres|il me reste combien d'autonomie|je peux rouler combien de kilomètres|combien de kilomètres avant la panne|combien de kilomètres avant la panne sèche|combien de bornes je peux faire|combien de bornes restantes|combien il reste d'autonomie|donne-moi l'autonomie|donne l'autonomie|dis-moi l'autonomie restante|quelle autonomie|autonomie de la voiture|c'est quoi l'autonomie|il reste combien de kilomètres|on peut encore rouler combien de kilomètres";break;
            case "info.fuel":extra="il reste combien dans le réservoir|combien de diesel il reste|il me reste combien d'essence|il me reste combien de carburant|il reste combien de gasoil|il reste combien de gazole|combien reste-t-il dans le réservoir|niveau du réservoir|carburant|essence restante|gasoil restant|gazole restant|diesel restant|donne-moi le niveau de carburant|quel est le niveau du réservoir|réservoir à combien|le réservoir est à combien";break;
            case "info.average":extra="c'est quoi ma consommation moyenne|quelle est la consommation aux cent|combien je consomme aux cent|consommation aux cent kilomètres|conso aux cent|conso aux 100|combien de litres aux cent|combien de litres aux 100|combien on consomme en moyenne|donne-moi la consommation moyenne|donne la conso moyenne|consommation du trajet|moyenne de consommation|je consomme combien en moyenne|quelle est la consommation de la voiture";break;
            case "info.outside":extra="il fait quelle température dehors|donne la température extérieure|donne-moi la température extérieure|il fait combien de degrés dehors|quelle température à l'extérieur|température extérieure actuelle|c'est quoi la température dehors|combien de degrés à l'extérieur|combien de degrés dehors|quelle est la température dehors|dis-moi la température extérieure|température extérieure de la voiture";break;
            case "info.distance":extra="on a fait combien de kilomètres|combien de bornes on a fait|j'ai fait combien de kilomètres|combien de kilomètres depuis le départ|distance depuis le départ|distance de ce trajet|kilomètres parcourus|kilométrage du trajet|combien de kilomètres on a roulé|on a parcouru combien de kilomètres|donne-moi la distance parcourue|donne la distance du trajet|combien de kilomètres pour ce trajet|distance totale du trajet";break;
            case "info.duration":extra="ça fait combien de temps qu'on roule|combien de temps je conduis|on roule depuis combien de temps|je roule depuis combien de temps|combien de temps depuis le départ|temps écoulé depuis le départ|durée de ce trajet|temps de route|temps passé sur la route|on a roulé combien de temps|ça fait combien de temps que je conduis|depuis combien de temps roule-t-on|donne-moi la durée du trajet|donne le temps de conduite";break;
            case "nav.home":extra="ramène-moi à mon domicile|ramène-moi à la maison|on rentre chez nous|on rentre à la maison|on rentre chez moi|rentrer au bercail|rentre au bercail|retour au bercail|retourne chez moi|retourner chez moi|retour au domicile|retour à mon domicile|ramener à la maison|ramener moi chez moi|ramène-nous à la maison|allons à la maison|allons chez moi|emmène-moi chez moi|amène-moi chez moi|conduis-moi chez moi|guide-moi chez moi|retourne chez nous";break;
            case "nav.work":extra="emmène-moi au boulot|allons au bureau|allons au travail|va au boulot|aller au boulot|on va au travail|on va au bureau|on va au boulot|amène-moi au travail|amène-moi au bureau|amène-moi au boulot|ramène-moi au travail|ramène-moi au bureau|ramène-moi au boulot|retour au boulot|rentre au boulot|conduis-moi au boulot|guide-moi au boulot|itinéraire pour aller au travail";break;
            case "cancel":extra="non laisse tomber|fermer le vocal|ferme le vocal|arrête le vocal|arrêter le vocal|quitte le vocal|quitter le vocal|ferme la commande vocale|annule la commande|annuler la commande|annule ça|annuler ça|ne fais rien|ne fais pas ça|non merci|c'est bon laisse tomber|laisse tomber la commande|oublie la commande|arrête d'écouter|arrêter d'écouter|fin de l'écoute|termine l'écoute|ferme l'assistance vocale";break;
        }
        if(!objects.isEmpty())forms(expressions,"ouvre|ouvrir|lance|lancer|affiche|afficher|mets|mettre|démarre|démarrer|active|activer|passe sur|passer sur|passe à|basculer sur|bascule sur|montre|montrer",objects);
        if(!extra.isEmpty())Collections.addAll(expressions,extra.split("\\|"));
    }
    private static final String[] NAV_TEMPLATES={
        "va à {destination}","aller à {destination}","va vers {destination}","aller vers {destination}",
        "navigue vers {destination}","naviguer vers {destination}","naviger vers {destination}",
        "navigue à {destination}","naviguer à {destination}","emmène-moi à {destination}",
        "emmener moi à {destination}","conduis-moi à {destination}","conduire à {destination}",
        "guide-moi vers {destination}","guider vers {destination}","itinéraire vers {destination}",
        "itinéraire pour {destination}","trajet vers {destination}","trajet pour {destination}",
        "direction {destination}","destination {destination}",
        "emmène-moi vers {destination}","emmener vers {destination}","amène-moi à {destination}","amener à {destination}",
        "amène-moi vers {destination}","conduis-moi vers {destination}","conduire vers {destination}",
        "guide-moi à {destination}","itinéraire jusqu'à {destination}","trajet jusqu'à {destination}",
        "lance la navigation vers {destination}","lancer la navigation vers {destination}",
        "démarre la navigation vers {destination}","démarrer la navigation vers {destination}",
        "lance un itinéraire vers {destination}","lancer un itinéraire vers {destination}",
        "calcule un itinéraire vers {destination}","calculer un itinéraire vers {destination}",
        "je veux aller à {destination}","je voudrais aller à {destination}","peux-tu me conduire à {destination}",
        "peux-tu m'emmener à {destination}","emmène-nous à {destination}"
    };
    // Keep saved places as literal commands: they must win over a free-text address.
    private static Action navigation(String id,String label,String[] places,String... expressions){
        List<String> all=new ArrayList<>(Arrays.asList(expressions));
        for(String template:NAV_TEMPLATES)for(String place:places){String expression=template.replace("{destination}",place);if(!all.contains(expression))all.add(expression);}
        return a(id,label,"Navigation",all.toArray(new String[0]));
    }
    private static Action projection(){
        List<String> expressions=new ArrayList<>();
        for(String name:new String[]{"ZLink","Z Link","CarPlay","Car Play","Android Auto","AndroidAuto","Apple CarPlay"})
            for(String prefix:new String[]{"","ouvre ","ouvrir ","lance ","lancer ","mets ","affiche ","démarre ","active ","passe sur "})expressions.add(prefix+name);
        Collections.addAll(expressions,"connecte CarPlay","connecte Android Auto","connexion CarPlay","connexion Android Auto","ouvre zède link","lance zède link");
        return a("app.zlink","Ouvrir ZLink / CarPlay / Android Auto","Applications",expressions.toArray(new String[0]));
    }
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
        projection(),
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
        navigation("nav.home","Aller à la maison",new String[]{"maison","la maison","chez moi","chez nous","mon domicile","le domicile","domicile","ma maison","mon chez moi"},
            "rentre à la maison","rentrer à la maison","rentre chez moi","rentrer chez moi","rentrons à la maison",
            "retour à la maison","retour maison","retour chez moi","retourne à la maison","retourner à la maison",
            "ramène-moi chez moi","ramène-moi à la maison","aller chez moi","direction mon domicile","rentre chez nous"),
        navigation("nav.work","Aller au travail",new String[]{"travail","le travail","le bureau","mon travail","mon bureau","boulot","le boulot","mon boulot"},
            "emmène-moi au travail","va au travail","aller au travail","retour au travail","retourne au travail",
            "rentre au travail","conduis-moi au travail","guide-moi au travail","va au bureau","aller au bureau",
            "emmène-moi au bureau","conduis-moi au bureau","retour au bureau","retourne au bureau","rentre au bureau"),
        a("nav.destination","Aller vers une destination","Navigation",NAV_TEMPLATES),
        a("cancel","Annuler","Assistant","annule","laisse tomber","oublie","ferme l'assistant")
    ));
    static List<Action> catalog(){return CATALOG;}
    static List<Action> catalog(String language){return VoiceLanguages.catalog(language);}
    static Action action(String id,String language){for(Action a:catalog(language))if(a.id.equals(id))return a;return null;}
    static Map<String,List<String>> defaults(String language){Map<String,List<String>> m=new LinkedHashMap<>();for(Action a:catalog(language))m.put(a.id,new ArrayList<>(Arrays.asList(a.expressions)));return m;}
    static Action action(String id){for(Action a:CATALOG)if(a.id.equals(id))return a;return null;}
    static Map<String,List<String>> defaults(){Map<String,List<String>> m=new LinkedHashMap<>();for(Action a:CATALOG)m.put(a.id,new ArrayList<>(Arrays.asList(a.expressions)));return m;}
    static String normalize(String s){return Normalizer.normalize(s==null?"":s.toLowerCase(Locale.FRANCE).replace("œ","oe"),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");}
    private static String polite(String s){
        for(String p:new String[]{"s il te plait","s il vous plait","please","could you","can you","bitte","kannst du","konnten sie","por favor","puedes","podrias","per favore","puoi","potresti"}){
            if(s.startsWith(p+" "))s=s.substring(p.length()+1);
            if(s.endsWith(" "+p))s=s.substring(0,s.length()-p.length()-1);
        }
        return s;
    }
    static void validate(String id,List<String> expressions){
        if(action(id)==null||expressions.size()>512)throw new IllegalArgumentException("Action inconnue ou trop d'expressions (512 maximum)");
        for(String s:expressions){if(s.length()>180||normalize(s).isEmpty())throw new IllegalArgumentException("Expression vide ou trop longue");int slot=s.indexOf("{destination}");if(s.contains("{")||s.contains("}")){if(!"nav.destination".equals(id)||slot<=0||s.indexOf("{",slot+1)>=0||s.indexOf("}",slot+13)>=0||normalize(s.substring(0,slot)).isEmpty())throw new IllegalArgumentException("Utiliser un seul {destination}, après une expression");}}
    }
    static final class Match {
        final String id,argument;final List<String> ids;
        Match(LinkedHashMap<String,String> hits){ids=Collections.unmodifiableList(new ArrayList<>(hits.keySet()));id=ids.size()==1?ids.get(0):"";argument=ids.size()==1?hits.get(id):"";}
    }
    static final class Recognition {
        final String text;final Match match;
        Recognition(String text,Match match){this.text=text;this.match=match;}
    }
    static Recognition recognize(List<String> alternatives,Map<String,List<String>> config){
        Recognition fallback=new Recognition("",resolve("",config));
        if(alternatives!=null)for(String text:alternatives){
            if(normalize(text).isEmpty())continue;
            Recognition candidate=new Recognition(text,resolve(text,config));
            if(fallback.text.isEmpty())fallback=candidate;
            // Google ranks hypotheses best first. Do not execute multiple alternatives,
            // or bypass an ambiguous command by taking a less likely hypothesis.
            if(!candidate.match.ids.isEmpty())return candidate;
        }
        return fallback;
    }
    static Match resolve(String raw,Map<String,List<String>> config){
        String text=polite(normalize(raw));LinkedHashMap<String,String> hits=new LinkedHashMap<>();if(text.isEmpty()||text.length()>1000)return new Match(hits);
        // Literal expressions have priority over destination templates (e.g. "va à la maison").
        for(Action a:CATALOG){
            List<String> expressions=config.get(a.id);if(expressions==null)continue;
            // Defaults are normalized once, not thousands of times per speech hypothesis.
            if(expressions.equals(Arrays.asList(a.expressions))){if(a.literals.contains(text))hits.put(a.id,"");}
            else for(String e:expressions)if(!e.contains("{destination}")&&text.equals(normalize(e)))hits.put(a.id,"");
        }
        if(!hits.isEmpty())return new Match(hits);
        List<String> templates=config.get("nav.destination");if(templates!=null)for(String e:templates){int slot=e.indexOf("{destination}");if(slot<0)continue;String start=normalize(e.substring(0,slot)),end=normalize(e.substring(slot+13));if(start.isEmpty()||!text.startsWith(start+" ")||(!end.isEmpty()&&!text.endsWith(" "+end)))continue;int stop=end.isEmpty()?text.length():text.length()-end.length()-1;String value=text.substring(start.length()+1,Math.max(start.length()+1,stop)).trim();if(!value.isEmpty()&&value.length()<=300)hits.put("nav.destination",value);}
        return new Match(hits);
    }
}
