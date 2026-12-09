package com.fensoft.c4;
import java.util.*;
public final class VoiceDestinationsTest {
    static int checks;
    static void check(boolean yes){checks++;if(!yes)throw new AssertionError("destination check "+checks);}
    public static void main(String[] args){
        Map<String,String> favorites=new LinkedHashMap<>();favorites.put("Garage", "12 rue de l'Église Lyon");
        check(VoiceDestinations.url("com.waze","nav.home","","","",favorites).contains("favorite=home"));
        check(VoiceDestinations.url("com.waze","nav.work","","","",favorites).contains("favorite=work"));
        check(VoiceDestinations.url("com.waze","nav.destination","mon favori garage","","",favorites).contains("q=12"));
        check(VoiceDestinations.url("com.waze","nav.destination","garage","","",favorites).contains("navigate=yes"));
        check(VoiceDestinations.url("com.google.android.apps.maps","nav.home","","Paris","",favorites).startsWith("google.navigation:q=Paris"));
        try{VoiceDestinations.url("com.google.android.apps.maps","nav.home","","","",favorites);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
        String link="https://www.waze.com/ul?ll=45.2%2C4.8&navigate=no";favorites.put("Bureau",link);
        String result=VoiceDestinations.url("com.waze","nav.destination","favori bureau","","",favorites);check(result.contains("ll=45.2%2C4.8"));check(result.contains("navigate=yes"));check(!result.contains("navigate=no"));
        for(String bad:new String[]{"https://waze.com.evil.test/ul?a=1","http://waze.com/ul?a=1","https://evil.test/ul","intent://waze/ul","https://waze.com@evil.test/ul"})try{VoiceDestinations.validateTarget(bad);throw new AssertionError(bad);}catch(IllegalArgumentException expected){checks++;}
        VoiceDestinations.validateTarget("40 avenue de la République");check(true);
        check(VoiceDestinations.favorite("GARAGE",favorites).equals(favorites.get("Garage")));
        check(VoiceDestinations.favorite("garagiste",favorites)==null);
        check(VoiceDestinations.url("com.google.android.apps.maps","nav.destination","mon favori garage","","",favorites).contains("q=12%20rue"));
        for(String provider:new String[]{"com.waze","com.google.android.apps.maps"})
            try{VoiceDestinations.url(provider,"nav.destination","mon favori inconnu","","",favorites);throw new AssertionError("Unknown explicit favorite must not geocode");}catch(IllegalArgumentException expected){checks++;}
        check(VoiceDestinations.addressUrl("com.waze","Le Favori Lyon").contains("q=Le%20Favori%20Lyon"));
        try{VoiceDestinations.url("com.google.android.apps.maps","nav.destination","favori bureau","","",favorites);throw new AssertionError("Waze-only legacy link must not become a Maps street query");}catch(IllegalArgumentException expected){checks++;}
        System.out.println("PASS "+checks+" Waze favorite/destination checks");
    }
}
