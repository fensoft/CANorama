package com.fensoft.c4;

import java.net.URL;

/** Builds receiver URLs from a server prefix, including legacy trip URLs. */
public final class SyncAddress {
    private static final String API_SUFFIX="/api/c4_vts";
    private SyncAddress() {}
    public static String endpoint(String prefix, String collection) {
        if (!collection.equals("trips") && !collection.equals("captures") && !collection.equals("dbcs") && !collection.equals("favorite-addresses") && !collection.equals("dashboard-backups") && !collection.equals("pairing/requests") && !collection.equals("pairing/status")) throw new IllegalArgumentException("Destination invalide");
        String server=serverAddress(prefix);
        if(server.isEmpty())throw new IllegalArgumentException("Adresse HTTPS invalide");
        return server+API_SUFFIX+"/"+collection;
    }
    /** Server address shown and stored in settings, without the API suffix. */
    public static String serverAddress(String prefix) {
        if(prefix.trim().isEmpty())return "";
        try {
            URL url=new URL(prefix.trim());
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty() || url.getUserInfo()!=null || url.getQuery()!=null || url.getRef()!=null) throw new IllegalArgumentException("Adresse HTTPS invalide");
            String path=url.getPath().replaceAll("/+$", "");
            path=path.replaceFirst(API_SUFFIX+"(?:/(?:trips|captures|dbcs))?$", "");
            return new URL("https",url.getHost(),url.getPort(),path).toExternalForm();
        } catch(java.net.MalformedURLException e) { throw new IllegalArgumentException("Adresse HTTPS invalide",e); }
    }
}
