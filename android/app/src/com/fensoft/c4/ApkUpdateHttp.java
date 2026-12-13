package com.fensoft.c4;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

/** Injectable transport; production and fake HTTP use the same redirect policy. */
final class ApkUpdateHttp {
    interface Factory {HttpURLConnection open(URL url)throws IOException;}
    static HttpURLConnection connect(String address,Factory factory)throws IOException{
        for(int hop=0;hop<=5;hop++){
            UpdatePolicy.checkDownloadUrl(address);
            HttpURLConnection c=factory.open(new URL(address));
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);
            c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","CANorama-updater");
            int status;
            try{status=c.getResponseCode();}catch(IOException e){c.disconnect();throw e;}
            if(status==200)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if(status==301||status==302||status==303||status==307||status==308){UpdatePolicy.require(location!=null,"Redirection invalide");address=new URL(new URL(address),location).toString();continue;}
            throw new IOException(status==404?"aucune mise à jour publiée":"serveur indisponible (HTTP "+status+")");
        }
        throw new IOException("Trop de redirections");
    }
}
