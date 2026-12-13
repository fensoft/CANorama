package com.fensoft.c4;

import java.text.Normalizer;
import java.util.Locale;

/** Read-only matching for the settings catalogue; never resolves or executes commands. */
final class VoiceCatalogueFilter {
    static boolean matches(String selectedGroup,String query,String group,String label,String id,Iterable<String> expressions){
        if(!selectedGroup.isEmpty()&&!selectedGroup.equals(group))return false;
        String needle=normalize(query);
        if(needle.isEmpty())return true;
        StringBuilder fields=new StringBuilder(group).append(' ').append(label).append(' ').append(id);
        for(String expression:expressions)fields.append(' ').append(expression);
        String haystack=normalize(fields.toString());
        for(String token:needle.split("\\s+"))if(!haystack.contains(token))return false;
        return true;
    }
    private static String normalize(String value){return Normalizer.normalize(value,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();}
    private VoiceCatalogueFilter(){}
}
