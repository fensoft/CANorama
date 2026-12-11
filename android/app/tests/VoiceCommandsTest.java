package com.fensoft.c4;
import java.util.*;
public final class VoiceCommandsTest {
    static int checks;
    static void check(boolean yes){checks++;if(!yes)throw new AssertionError("check "+checks);}
    static VoiceCommands.Match match(String text){return VoiceCommands.resolve(text,VoiceCommands.defaults());}
    static void expect(String text,String id,String argument){
        VoiceCommands.Match result=match(text);
        checks++;if(!result.id.equals(id)||!result.argument.equals(argument))throw new AssertionError(text+" -> "+result.ids+" / "+result.argument+", expected "+id+" / "+argument);
    }
    static void expectAlternatives(List<String> texts,Map<String,List<String>> grammar,String text,String id,String argument){
        VoiceCommands.Recognition result=VoiceCommands.recognize(texts,grammar);
        checks++;if(!result.text.equals(text)||!result.match.id.equals(id)||!result.match.argument.equals(argument))throw new AssertionError(texts+" -> "+result.text+" / "+result.match.ids+" / "+result.match.argument);
    }
    public static void main(String[] args){
        String[][] moreSynonyms={
            {"démarrer ZLink","app.zlink"},{"ouvre zed link","app.zlink"},{"activer le CarPlay","app.zlink"},{"basculer sur Android Auto","app.zlink"},{"afficher Apple Car Play","app.zlink"},{"lance la projection du téléphone","app.zlink"},{"connecter Android Auto","app.zlink"},
            {"reprendre la musique","media.play"},{"fais jouer la musique","media.play"},{"remets le son","media.play"},{"suspends la musique","media.pause"},{"arrêter la lecture","media.pause"},{"mettre lecture pause","media.toggle"},{"passe au titre suivant","media.next"},{"saute cette chanson","media.next"},{"la suivante","media.next"},{"retour à la chanson précédente","media.previous"},{"remets la chanson d'avant","media.previous"},{"la précédente","media.previous"},
            {"démarre le navigateur GPS","app.navigation"},{"afficher la navigation GPS","app.navigation"},{"basculer sur Waze","app.waze"},{"afficher Google Map","app.maps"},{"démarrer Here WeGo","app.here"},{"passe à Spotify","app.spotify"},{"écoute la radio","app.radio"},{"affiche le kit mains libres","app.bluetooth"},
            {"revenir au tableau de bord","page.home"},{"ouvre cano rama","page.home"},{"montre l'historique des trajets","page.trips"},{"afficher les infos voiture","page.measures"},{"montre le journal CAN","page.can"},{"aller dans les réglages","page.settings"},
            {"montre la caméra arrière","camera.show"},{"activer la caméra de recul","camera.show"},{"cacher la caméra arrière","camera.hide"},{"quitte la vue caméra","camera.hide"},{"montre l'aide au stationnement","parking.show"},{"active les radars de recul","parking.show"},{"désactiver les radars de recul","parking.hide"},{"ferme l'aide au parking","parking.hide"},
            {"je peux faire encore combien de kilomètres","info.range"},{"il me reste combien d'autonomie","info.range"},{"il reste combien dans le réservoir","info.fuel"},{"combien de diesel il reste","info.fuel"},{"c'est quoi ma consommation moyenne","info.average"},{"quelle est la consommation aux cent","info.average"},{"il fait quelle température dehors","info.outside"},{"donne la température extérieure","info.outside"},{"on a fait combien de kilomètres","info.distance"},{"combien de bornes on a fait","info.distance"},{"ça fait combien de temps qu'on roule","info.duration"},{"combien de temps je conduis","info.duration"},{"non laisse tomber","cancel"},{"fermer le vocal","cancel"},
            {"ramène-moi à mon domicile","nav.home"},{"on rentre chez nous","nav.home"},{"rentrer au bercail","nav.home"},{"itinéraire jusqu'à chez moi","nav.home"},{"démarre la navigation vers mon domicile","nav.home"},{"emmène-moi au boulot","nav.work"},{"allons au bureau","nav.work"},{"itinéraire jusqu'à mon travail","nav.work"}
        };
        for(String[] row:moreSynonyms)expect(row[0],row[1],"");
        for(String text:new String[]{"emmène-moi vers Paris","amène-moi à Paris","itinéraire jusqu'à Paris","démarre la navigation vers Paris","je veux aller à Paris","peux-tu me conduire à Paris"})expect(text,"nav.destination","paris");
        for(String text:new String[]{"ne lance pas CarPlay","je ne veux pas ouvrir ZLink","ne rentre pas chez moi","j'ai dit ouvre la caméra arrière hier","connecte mon téléphone à Internet"})expect(text,"","");
        Map<String,List<String>> grammar=VoiceCommands.defaults();
        expectAlternatives(Arrays.asList("ouvre cette ligne","ouvre ZLink","ouvre Waze"),grammar,"ouvre ZLink","app.zlink","");
        expectAlternatives(Arrays.asList("incompréhensible","rien de connu","ouvrir CarPlay"),grammar,"ouvrir CarPlay","app.zlink","");
        expectAlternatives(Arrays.asList(null,"","   ","Android Auto"),grammar,"Android Auto","app.zlink","");
        expectAlternatives(Arrays.asList("ouvre Waze","ouvre CarPlay"),grammar,"ouvre Waze","app.waze","");
        expectAlternatives(Arrays.asList("CarPlay","car play","ZLink"),grammar,"CarPlay","app.zlink","");
        expectAlternatives(Arrays.asList("rien de connu","naviguer vers maison"),grammar,"naviguer vers maison","nav.home","");
        expectAlternatives(Arrays.asList("incompréhensible","va à Paris","va à Lyon"),grammar,"va à Paris","nav.destination","paris");
        expectAlternatives(Arrays.asList("annule","ouvre CarPlay"),grammar,"annule","cancel","");
        expectAlternatives(Arrays.asList("incompréhensible","annule"),grammar,"annule","cancel","");
        expectAlternatives(Arrays.asList("incompréhensible","toujours inconnu"),grammar,"incompréhensible","","");
        expectAlternatives(Collections.emptyList(),grammar,"","","");
        expectAlternatives(null,grammar,"","","");
        expectAlternatives(Arrays.asList(null,""),grammar,"","","");
        grammar.put("app.waze",Arrays.asList("ouvre CarPlay"));
        VoiceCommands.Recognition ambiguous=VoiceCommands.recognize(Arrays.asList("ouvre CarPlay","ouvre Spotify"),grammar);
        check(ambiguous.match.ids.size()==2&&ambiguous.match.id.isEmpty());
        grammar=VoiceCommands.defaults();grammar.remove("app.zlink");
        expectAlternatives(Arrays.asList("ouvre ZLink","ouvre Waze"),grammar,"ouvre Waze","app.waze","");
        grammar=VoiceCommands.defaults();grammar.put("app.zlink",Arrays.asList("projection téléphone"));
        expectAlternatives(Arrays.asList("ouvre CarPlay","projection téléphone"),grammar,"projection téléphone","app.zlink","");
        for(String text:new String[]{"ouvre ZLink","ouvrir z link","lance CarPlay","lancer car play","mets Android Auto","affiche AndroidAuto","démarre Apple CarPlay","active CarPlay","passe sur Android Auto","ZLink","CarPlay","Android Auto","connecte CarPlay","connexion Android Auto"})expect(text,"app.zlink","");
        for(String text:new String[]{"naviger vers maison","naviguer vers maison","naviguer vers la maison","navigue vers chez moi","aller à la maison","rentrer chez moi","retour à la maison","ramène-moi chez moi","itinéraire pour la maison","direction mon domicile"})expect(text,"nav.home","");
        for(String text:new String[]{"naviguer vers travail","naviguer vers le travail","navigue vers le bureau","aller au travail","conduis-moi au bureau","itinéraire pour le travail","direction le travail"})expect(text,"nav.work","");
        for(String text:new String[]{"naviguer vers Paris","aller à Paris","emmener moi à Paris","itinéraire pour Paris","guide-moi vers Paris","conduis-moi à Paris"})expect(text,"nav.destination","paris");
        String[][] synonyms={{"jouer de la musique","media.play"},{"mettre la musique en pause","media.pause"},{"chanson d'après","media.next"},{"titre précédent","media.previous"},{"lancer le GPS","app.navigation"},{"ouvrir Waze","app.waze"},{"lancer Maps","app.maps"},{"ouvrir Here WeGo","app.here"},{"mettre Spotify","app.spotify"},{"allumer la radio","app.radio"},{"ouvrir le téléphone","app.bluetooth"},{"revenir à l'accueil","page.home"},{"historique de mes trajets","page.trips"},{"infos véhicule","page.measures"},{"journal CAN","page.can"},{"ouvrir les paramètres","page.settings"},{"afficher la caméra de recul","camera.show"},{"fermer la caméra","camera.hide"},{"afficher le radar","parking.show"},{"cacher le radar","parking.hide"},{"combien de kilomètres puis-je encore faire","info.range"},{"combien reste-t-il d'essence","info.fuel"},{"consommation moyenne","info.average"},{"combien fait-il dehors","info.outside"},{"distance parcourue","info.distance"},{"temps de conduite","info.duration"},{"annuler","cancel"}};
        for(String[] row:synonyms)expect(row[0],row[1],"");
        expect("S'il vous plaît, naviguer vers maison !","nav.home","");
        expect("ouvre Waze s'il te plaît","app.waze","");
        expect("ouvre Waze s'il vous plaît","app.waze","");
        for(String text:new String[]{"ne navigue pas vers la maison","je ne veux pas aller au travail","hier je voulais ouvrir Waze","naviguer vers","direction"})expect(text,"","");
        check(match("PISTE SUIVANTE !").id.equals("media.next"));
        check(match("ouvre les paramètres").id.equals("page.settings"));
        check(match("s'il te plaît, ouvre Waze").id.equals("app.waze"));
        check(match("ne lance pas la musique").ids.isEmpty());
        check(match("j'ai dit suivant hier").ids.isEmpty());
        check(match("mets le volume à 50").ids.isEmpty());
        check(match("affiche le GPS").id.equals("app.navigation"));
        check(match("rentre à la maison").id.equals("nav.home"));
        check(match("retourne à l'accueil").id.equals("page.home"));
        check(match("va à 12 rue de l'Église Lyon").id.equals("nav.destination"));
        check(match("va à 12 rue de l'Église Lyon").argument.contains("12 rue"));
        check(match("va à").ids.isEmpty());
        check(match("").ids.isEmpty());
        Map<String,List<String>> config=VoiceCommands.defaults();
        config.put("media.next",Arrays.asList("avance"));
        check(VoiceCommands.resolve("suivant",config).ids.isEmpty());
        check(VoiceCommands.resolve("avance",config).id.equals("media.next"));
        config.put("media.previous",Arrays.asList("avance"));
        check(VoiceCommands.resolve("avance",config).ids.size()==2);
        config.remove("media.previous");check(VoiceCommands.resolve("avance",config).id.equals("media.next"));
        for(VoiceCommands.Action a:VoiceCommands.catalog())for(String expression:a.expressions){
            if(expression.contains("{destination}"))continue;
            VoiceCommands.Match m=match(expression);check(m.ids.size()==1&&m.id.equals(a.id));
        }
        for(VoiceCommands.Action a:VoiceCommands.catalog())VoiceCommands.validate(a.id,Arrays.asList(a.expressions));
        for(String template:VoiceCommands.action("nav.destination").expressions)expect(template.replace("{destination}","12 rue de l'Église Lyon"),"nav.destination","12 rue de l eglise lyon");
        check(VoiceDestinations.url("com.waze",match("naviguer vers maison").id,"","","",Collections.emptyMap()).contains("favorite=home"));
        check(VoiceDestinations.url("com.waze",match("naviguer vers travail").id,"","","",Collections.emptyMap()).contains("favorite=work"));
        config=VoiceCommands.defaults();config.remove("nav.home");
        check(!VoiceCommands.resolve("naviguer vers maison",config).id.equals("nav.home"));
        config=VoiceCommands.defaults();config.put("nav.home",Arrays.asList("retour au bercail"));
        check(!VoiceCommands.resolve("naviguer vers maison",config).id.equals("nav.home"));
        check(VoiceCommands.resolve("retour au bercail",config).id.equals("nav.home"));
        VoiceInputGate gate=new VoiceInputGate();
        check(gate.pulse("key",1000));for(long t=1100;t<10000;t+=100)check(!gate.pulse("key",t));check(gate.pulse("key",11000));
        check(gate.level("decoded",true));check(!gate.level("decoded",true));check(!gate.level("decoded",false));check(gate.level("decoded",true));
        VoiceSession session=new VoiceSession();long first=session.begin();check(session.accept(first));check(!session.accept(first));long next=session.begin();check(!session.accept(first));session.cancel();check(!session.accept(next));
        Map<String,Object> state=new HashMap<>();
        for(String id:Arrays.asList("info.range","info.fuel","info.average","info.outside","info.distance","info.duration"))check(VoiceInformation.answer(id,state,100000).contains("pas disponible"));
        state.put("averageFuel",5.7);state.put("esp",true);check(VoiceInformation.answer("info.average",state,100000).contains("pas disponible"));state.put("voiceFresh.averageFuel",true);check(VoiceInformation.answer("info.average",state,100000).contains("5,7"));state.put("averageFuel",Double.NaN);check(VoiceInformation.answer("info.average",state,100000).contains("pas disponible"));
        state.put("tripStarted",40000L);check(VoiceInformation.answer("info.duration",state,100000).contains("1 minute"));state.put("tripDistance",12.3);check(VoiceInformation.answer("info.distance",state,100000).contains("pas disponible"));state.put("tripComplete",true);check(VoiceInformation.answer("info.distance",state,100000).contains("12,3"));
        check(VoiceInformation.unitMatches("range","km"));check(!VoiceInformation.unitMatches("range","m"));check(VoiceInformation.unitMatches("fuelLevel","%"));check(!VoiceInformation.unitMatches("fuelLevel","litres"));check(VoiceInformation.unitMatches("averageFuel","L/100 km"));check(VoiceInformation.unitMatches("outsideTemp","°C"));
        check(VoiceInformation.requiredSignals("info.distance").containsAll(Arrays.asList("ignition","rpm","speed","fuel")));check(VoiceInformation.requiredSignals("info.duration").containsAll(Arrays.asList("ignition","rpm")));check(VoiceInformation.requiredSignals("media.play").isEmpty());
        System.out.println("PASS "+checks+" voice command/gate/session checks");
        int expressions=0;for(VoiceCommands.Action a:VoiceCommands.catalog())expressions+=a.expressions.length;
        System.out.println("Catalog: "+expressions+" expressions, including "+VoiceCommands.action("app.zlink").expressions.length+" ZLink/CarPlay/Android Auto expressions");
    }
}
