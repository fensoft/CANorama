package com.fensoft.c4;
import java.util.*;
public final class VoiceLanguagesTest {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    static void expect(String language,String text,String id){VoiceCommands.Match m=VoiceCommands.resolve(text,VoiceCommands.defaults(language));check(m.ids.size()==1&&m.id.equals(id),language+": "+text+" -> "+m.ids+" expected "+id);}
    public static void main(String[] args){
        String[] languages={"en","fr","de","es","it"};
        String[] polite={"please","s'il vous plaît","bitte","por favor","per favore"};
        for(int i=0;i<languages.length;i++){
            String language=languages[i];Map<String,List<String>> grammar=VoiceCommands.defaults(language);
            check(grammar.size()==VoiceCommands.catalog().size(),language+" complete action catalog");
            for(VoiceCommands.Action a:VoiceCommands.catalog(language)){
                check(!a.label.isEmpty()&&!a.group.isEmpty(),language+" label "+a.id);
                VoiceCommands.validate(a.id,Arrays.asList(a.expressions));
                for(String e:a.expressions){String text=e.replace("{destination}","Paris");expect(language,text,a.id);expect(language,polite[i]+" "+text,a.id);expect(language,text+" "+polite[i],a.id);}
            }
            grammar.put("media.next",Arrays.asList("my personal phrase"));
            check(VoiceCommands.resolve("my personal phrase",grammar).id.equals("media.next"),"custom phrase preserved "+language);
            grammar.put("media.previous",Arrays.asList("my personal phrase"));
            check(VoiceCommands.resolve("my personal phrase",grammar).ids.size()==2,"ambiguity preserved "+language);
            check(VoiceCommands.recognize(Arrays.asList("my personal phrase", "anything"),grammar).match.id.isEmpty(),"no ambiguity bypass "+language);
            grammar.remove("media.previous");check(VoiceCommands.resolve("my personal phrase",grammar).id.equals("media.next"),"disabled action "+language);
        }
        String[][] commands={{"en","play music","media.play"},{"de","Musik abspielen","media.play"},{"es","reproducir música","media.play"},{"it","riprodurre musica","media.play"},
            {"en","navigate home","nav.home"},{"de","nach Hause navigieren","nav.home"},{"es","navegar a casa","nav.home"},{"it","navigare a casa","nav.home"},
            {"en","navigate to work","nav.work"},{"de","zur Arbeit navigieren","nav.work"},{"es","navegar al trabajo","nav.work"},{"it","navigare al lavoro","nav.work"}};
        for(String[] c:commands)expect(c[0],c[1],c[2]);
        String[] destinations={"navigate to my favorite garage","naviguer vers mon favori garage","navigiere zu meinem Favoriten garage","navegar a mi favorito garage","navigare al mio preferito garage"};
        Map<String,String> favorites=new HashMap<>();favorites.put("Garage","1 Test Street");
        for(int i=0;i<languages.length;i++){
            VoiceCommands.Match m=VoiceCommands.resolve(destinations[i],VoiceCommands.defaults(languages[i]));check(m.id.equals("nav.destination"),"favorite navigation "+languages[i]);
            check(VoiceDestinations.explicitFavorite(m.argument),"explicit favorite "+languages[i]);check("1 Test Street".equals(VoiceDestinations.favorite(m.argument,favorites)),"favorite lookup "+languages[i]);
            check(VoiceInformation.answer("info.range",Collections.emptyMap(),1,languages[i]).length()>10,"unavailable reply "+languages[i]);
        }
        for(String language:new String[]{"en","de","es","it"})check(VoiceCommands.resolve("ouvre la caméra",VoiceCommands.defaults(language)).ids.isEmpty(),"no French grammar leakage "+language);
        check(VoiceCommands.defaults("xx").equals(VoiceCommands.defaults("en")),"English fallback");
        for(String source:VoiceTranslations.sources()){
            for(String language:languages)check(!VoiceTranslations.t(language,source).trim().isEmpty(),"nonempty translation "+language+" "+source);
            check(VoiceTranslations.t("xx",source).equals(VoiceTranslations.t("en",source)),"English UI fallback "+source);
        }
        String[] answerLabels={"Remaining range","Autonomie restante","Restreichweite","Autonomía restante","Autonomia residua"};
        Map<String,Object> fresh=new HashMap<>();fresh.put("esp",true);fresh.put("voiceFresh.range",true);fresh.put("range",123.4);
        for(int i=0;i<languages.length;i++){
            String answer=VoiceInformation.answer("info.range",fresh,100000,languages[i]);
            check(answer.startsWith(answerLabels[i]),"localized spoken label "+answer);
            check(answer.contains(i==0?"123.4":"123,4"),"localized spoken decimal "+answer);
            for(String id:Arrays.asList("info.range","info.fuel","info.average","info.outside","info.distance","info.duration")){
                check(VoiceInformation.answer(id,Collections.emptyMap(),100000,languages[i]).equals(VoiceTranslations.t(languages[i],VoiceInformation.UNAVAILABLE)),"no fabricated information "+id+" "+languages[i]);
            }
            Map<String,Object> trip=new HashMap<>();trip.put("tripStarted",40000L);String one=VoiceInformation.answer("info.duration",trip,100000,languages[i]);String two=VoiceInformation.answer("info.duration",trip,160000,languages[i]);check(one.contains("1 ")&&two.contains("2 "),"trip duration "+languages[i]);
        }
        for(String language:new String[]{"en","de","es","it"}){
            Map<String,List<String>> grammar=VoiceCommands.defaults(language);String old=grammar.get("media.next").get(0);grammar.put("media.next",Arrays.asList("ma commande personnelle"));
            check(VoiceCommands.resolve("ma commande personnelle",grammar).id.equals("media.next"),"French custom phrase intentionally preserved "+language);
            check(VoiceCommands.resolve(old,grammar).ids.isEmpty(),"custom phrases replace defaults "+language);
        }
        System.out.println("PASS "+checks+" multilingual voice checks");
        System.out.println("Voice UI catalog: "+VoiceTranslations.sources().size()+" entries in five languages");
    }
}
