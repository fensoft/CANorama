package com.fensoft.c4;

import java.util.List;
import java.util.Locale;

/** Platform-independent language negotiation. Never used to encode protocol data. */
final class LocalePolicy {
    static final String[] LANGUAGES={"en","fr","de","es","it"};
    static String base(String tag){
        if(tag==null)return "";
        String base=tag.trim().replace('_','-').split("-",2)[0].toLowerCase(Locale.ROOT);
        for(String supported:LANGUAGES)if(supported.equals(base))return base;
        return "";
    }
    static String resolve(String preference,List<String> systemLanguages){
        String explicit=base(preference);if(!explicit.isEmpty())return explicit;
        if(systemLanguages!=null)for(String tag:systemLanguages){String language=base(tag);if(!language.isEmpty())return language;}
        return "en";
    }
    private LocalePolicy(){}
}
