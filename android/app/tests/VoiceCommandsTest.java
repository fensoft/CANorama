package com.fensoft.c4;
import java.util.*;
public final class VoiceCommandsTest {
    static int checks;
    static void check(boolean yes){checks++;if(!yes)throw new AssertionError("check "+checks);}
    static VoiceCommands.Match match(String text){return VoiceCommands.resolve(text,VoiceCommands.defaults());}
    public static void main(String[] args){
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
    }
}
