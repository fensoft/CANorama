package com.fensoft.c4;

import android.content.Context;
import java.io.*;

/** Audited against bundled PSA-RE B5/c4, not C4 Picasso or a guessed signal-name remap. */
final class C4DashboardProfiles {
    static final String HASH="8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf";
    static final String[] IDS={"c4-i-conduite","c4-i-economie","c4-i-diagnostic","c4-i-confort"};
    static final String[] NAMES={"C4 I · Conduite","C4 I · Économie","C4 I · Diagnostic","C4 I · Confort et stationnement"};
    static DashboardBackup.Document load(Context c,int index)throws IOException{if(index<0||index>=IDS.length)throw new IOException("Profil inconnu");try(InputStream input=c.getAssets().open("dashboard-presets/"+IDS[index]+".json")){DashboardBackup.Document doc=DashboardBackup.read(input);if(doc.references.size()!=1||!doc.references.contains(HASH))throw new IOException("Référence C4 I du profil invalide");return doc;}}
    private C4DashboardProfiles(){}
}
