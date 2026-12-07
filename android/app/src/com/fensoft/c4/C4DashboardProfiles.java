package com.fensoft.c4;

import android.content.Context;
import java.io.*;
import org.json.*;

/** Audited against bundled PSA-RE B5/c4, not C4 Picasso or a guessed signal-name remap. */
final class C4DashboardProfiles {
    static final String HASH="8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf";
    static final String[] IDS={"c4-i-conduite","c4-i-economie","c4-i-diagnostic","c4-i-confort"};
    static final String[] NAMES={"C4 I · Conduite","C4 I · Économie","C4 I · Diagnostic","C4 I · Confort et stationnement"};
    /** One vehicle profile, with four peer pages and one shared set of overlays. */
    static DashboardBackup.Document load(Context c)throws IOException{
        try{
            // Diagnostic contains the three common overlays plus the engine temperature alert.
            JSONObject root=new JSONObject(load(c,2).encode());JSONArray pages=new JSONArray(),widgets=new JSONArray();
            String[] titles={"Conduite","Économie","Diagnostic","Confort et stationnement"};
            for(int n=0;n<IDS.length;n++){
                pages.put(DashboardPages.page(IDS[n],titles[n]));
                JSONArray items=new JSONObject(load(c,n).encode()).getJSONArray("widgets");
                for(int w=0;w<items.length();w++)widgets.put(items.getJSONObject(w).put("page",IDS[n]));
            }
            root.put("version",2).put("name","C4 I · Profil complet").put("pages",pages).put("selectedPage",IDS[0]).put("widgets",widgets);
            return DashboardBackup.parse(root.toString());
        }catch(JSONException|IllegalArgumentException e){throw new IOException("Profil C4 I invalide",e);}
    }
    static DashboardBackup.Document load(Context c,int index)throws IOException{if(index<0||index>=IDS.length)throw new IOException("Profil inconnu");try(InputStream input=c.getAssets().open("dashboard-presets/"+IDS[index]+".json")){DashboardBackup.Document doc=DashboardBackup.read(input);if(doc.references.size()!=1||!doc.references.contains(HASH))throw new IOException("Référence C4 I du profil invalide");return doc;}}
    private C4DashboardProfiles(){}
}
