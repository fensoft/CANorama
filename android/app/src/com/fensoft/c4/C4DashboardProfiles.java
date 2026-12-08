package com.fensoft.c4;

import android.content.Context;
import java.io.*;

/** Offline display templates bound to the audited B5/c4 Confort definitions. */
final class C4DashboardProfiles {
    static final String HASH = "8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf";
    /** Preparing a model never selects or activates any page or overlay. */
    static DashboardBackup.Document load(Context c) throws IOException {
        try (InputStream input = c.getAssets().open("dashboard-presets/vehicle-dashboard.json")) {
            DashboardBackup.Document doc = DashboardBackup.read(input);
            if (doc.references.size() != 1 || !doc.references.contains(HASH))
                throw new IOException("Référence DBC du modèle invalide");
            return doc;
        } catch (IllegalArgumentException e) {
            throw new IOException("Modèle de tableau de bord invalide", e);
        }
    }
    private C4DashboardProfiles() {}
}
