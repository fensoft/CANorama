package com.fensoft.c4;
import java.net.*;
import java.util.*;

/** Official navigation links only; a favorite is a user-provided address or Waze shared link. */
final class VoiceDestinations {
    private static final String[] FAVORITE_PREFIXES={"mon favori","le favori","favori","my favorite","my favourite","the favorite","the favourite","favorite","favourite","meinem favoriten","meinen favoriten","mein favorit","favoriten","favorit","mi favorito","el favorito","favorito","mio preferito","il mio preferito","preferito"};
    private static String encode(String text){try{return URLEncoder.encode(text,"UTF-8").replace("+","%20");}catch(java.io.UnsupportedEncodingException e){throw new AssertionError(e);}}
    static String favorite(String text,Map<String,String> favorites){
        String query=VoiceCommands.normalize(text);for(String prefix:FAVORITE_PREFIXES)if(query.startsWith(prefix+" ")){query=query.substring(prefix.length()+1);break;}
        for(Map.Entry<String,String> f:favorites.entrySet())if(VoiceCommands.normalize(f.getKey()).equals(query))return f.getValue();return null;
    }
    static boolean explicitFavorite(String text){String query=VoiceCommands.normalize(text);for(String prefix:FAVORITE_PREFIXES)if(query.equals(prefix)||query.startsWith(prefix+" "))return true;return false;}
    static void validateTarget(String text){if(text==null||text.trim().isEmpty()||text.length()>2048)throw new IllegalArgumentException("Adresse ou lien requis (2048 caractères maximum)");if(text.contains("://")||text.startsWith("http:"))shared(text.trim());}
    private static String shared(String text){
        try{
            URI u=new URI(text);String host=u.getHost();String path=u.getRawPath();
            if(!"https".equalsIgnoreCase(u.getScheme())||host==null||!(host.equalsIgnoreCase("waze.com")||host.equalsIgnoreCase("www.waze.com"))||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||path==null||!(path.equals("/ul")||path.startsWith("/ul/"))||path.contains(".."))throw new IllegalArgumentException("Utiliser un lien partagé https://waze.com/ul ou une adresse");
            List<String> query=new ArrayList<>();String raw=u.getRawQuery();if(raw!=null)for(String part:raw.split("&")){String key=URLDecoder.decode(part.split("=",2)[0],"UTF-8");if(!key.equalsIgnoreCase("navigate"))query.add(part);}
            query.add("navigate=yes");return "https://"+host+path+"?"+join(query);
        }catch(URISyntaxException|java.io.UnsupportedEncodingException e){throw new IllegalArgumentException("Lien Waze invalide");}
    }
    private static String join(List<String> list){StringBuilder b=new StringBuilder();for(String s:list){if(b.length()>0)b.append('&');b.append(s);}return b.toString();}
    static String addressUrl(String provider,String address){return url(provider,"nav.address",address,"","",Collections.emptyMap());}
    static String url(String provider,String action,String argument,String home,String work,Map<String,String> favorites){
        boolean waze="com.waze".equals(provider);if(!waze&&!"com.google.android.apps.maps".equals(provider))throw new IllegalArgumentException("Application de navigation inconnue");
        if(waze&&(action.equals("nav.home")||action.equals("nav.work")))return "https://waze.com/ul?favorite="+(action.equals("nav.home")?"home":"work")+"&navigate=yes&utm_source=canorama";
        String destination=action.equals("nav.home")?home:action.equals("nav.work")?work:argument;
        if(action.equals("nav.destination")){String saved=favorite(destination,favorites);if(saved!=null)destination=saved;else if(explicitFavorite(destination))throw new IllegalArgumentException("Favori absent : chargez les adresses Home Assistant.");}
        validateTarget(destination);destination=destination.trim();
        if(!waze){if(destination.contains("://"))throw new IllegalArgumentException("Ce lien partagé nécessite Waze");return "google.navigation:q="+encode(destination)+"&mode=d";}
        return destination.contains("://")?shared(destination):"https://waze.com/ul?q="+encode(destination)+"&navigate=yes&utm_source=canorama";
    }
}
