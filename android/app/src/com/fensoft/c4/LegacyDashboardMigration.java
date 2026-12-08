package com.fensoft.c4;
import android.content.*;
import java.util.*;
import org.json.*;
/** One-time raw archive and removal of retired centre entry points, never personal records. */
final class LegacyDashboardMigration {
    static final String PREFERENCES = "legacy_dashboard_migration", REASSIGN = "Action à réaffecter";
    static boolean isObsoleteType(String type) {
        return Arrays
            .asList("rt3Odb", "rt3Alerts", "rt3Functions", "rt3Trip", "rt3Fillups", "rt3Maintenance", "rt3Media",
                "rt3Call", "rt3Navigation", "rt3Voice", "rt3Centre", "vehicleCentre", "cockpit")
            .contains(type);
    }
    static boolean isObsoleteAction(String action) {
        return "ODB éclair".equals(action) || "Dernières alertes".equals(action)
            || "Autonomie compacte".equals(action) || "Centre véhicule".equals(action);
    }
    private static JSONObject snapshot(SharedPreferences prefs) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            Object value = entry.getValue();
            out.put(entry.getKey(), value instanceof Set ? new JSONArray((Set<?>) value) : value);
        }
        return out;
    }
    static String removeObsolete(String raw) throws JSONException {
        JSONArray source = new JSONArray(raw), out = new JSONArray();
        for (int n = 0; n < source.length(); n++) {
            Object value = source.get(n);
            if (value instanceof JSONObject) {
                JSONObject item = (JSONObject) value;
                if (isObsoleteType(item.optString("type")))
                    continue;
                String type = item.optString("type"), title = item.optString("title");
                if (type.equals("openings") && title.equals("Voiture et ouvrants"))
                    item.put("title", "Ouvrants");
                if (type.equals("exteriorLights") && title.equals("Éclairage extérieur"))
                    item.put("title", "Eclairage");
                if (type.equals("seatbelts") && title.equals("Alertes ceintures"))
                    item.put("title", "Ceintures");
            }
            out.put(value);
        }
        return out.toString();
    }
    static String renamePages(String raw) throws JSONException {
        JSONArray pages = new JSONArray(raw);
        String[] old = {"C4 I · Carrosserie", "C4 I · Conduite", "C4 I · Moteur et clim", "C4 I · Profil complet",
            "C4 I · Économie", "C4 I · Diagnostic", "C4 I · Confort et stationnement"};
        String[] names = {"Carrosserie", "Conduite", "Moteur et clim", "Tableau de bord véhicule", "Économie",
            "Diagnostic", "Confort et stationnement"};
        for (int n = 0; n < pages.length(); n++) {
            JSONObject page = pages.optJSONObject(n);
            if (page == null)
                continue;
            String title = page.optString("title");
            for (int k = 0; k < old.length; k++)
                if (title.equals(old[k])) {
                    page.put("title", names[k]);
                    break;
                }
        }
        return pages.toString();
    }
    static String removeShortcuts(String raw) throws JSONException {
        JSONArray source = new JSONArray(raw), out = new JSONArray();
        for (int n = 0; n < source.length(); n++) {
            Object value = source.get(n);
            JSONObject item = value instanceof JSONObject ? (JSONObject) value : null;
            if (item == null && value instanceof String)
                try {
                    item = new JSONObject((String) value);
                } catch (JSONException ignored) {
                }
            if (item != null
                && ("Centre véhicule".equals(item.optString("page")) || isObsoleteType(item.optString("page"))))
                continue;
            out.put(value);
        }
        return out.toString();
    }
    static synchronized void initialize(Context context) {
        SharedPreferences archive = context.getSharedPreferences(PREFERENCES, 0);
        if (archive.getBoolean("complete", false))
            return;
        SharedPreferences dashboard = context.getSharedPreferences("dashboard_layout", 0),
                          associations = context.getSharedPreferences("rt3_associations", 0);
        try {
            // The archive must be durable before any mutation, and never overwrites restore undo.
            if (!archive.contains("raw")) {
                JSONObject raw = new JSONObject()
                                     .put("dashboard_layout", snapshot(dashboard))
                                     .put("rt3_associations", snapshot(associations))
                                     .put("rt3_association_names",
                                         snapshot(context.getSharedPreferences("rt3_association_names", 0)))
                                     .put("rt3_cockpit", snapshot(context.getSharedPreferences("rt3_cockpit", 0)))
                                     .put("MainActivity", snapshot(context.getSharedPreferences("MainActivity", 0)));
                if (!archive.edit()
                         .putString("raw", raw.toString())
                         .putLong("created", System.currentTimeMillis())
                         .commit())
                    return;
            }
            SharedPreferences home = context.getSharedPreferences("MainActivity", 0);
            String shortcuts = home.contains("shortcuts") ? removeShortcuts(home.getString("shortcuts", "[]")) : null;
            SharedPreferences.Editor display = dashboard.edit();
            for (String key : new String[] {"widgets", "overlays"})
                if (dashboard.contains(key))
                    display.putString(key, removeObsolete(dashboard.getString(key, "[]")));
            if (dashboard.contains("pages"))
                display.putString("pages", renamePages(dashboard.getString("pages", "[]")));
            if (!display.commit())
                return;
            SharedPreferences.Editor actions = associations.edit();
            for (Map.Entry<String, ?> entry : associations.getAll().entrySet())
                if (entry.getValue() instanceof String) {
                    String stored = (String) entry.getValue();
                    SignalAssociation rule = SignalAssociation.parse(stored);
                    if (isObsoleteAction(rule.action))
                        actions.putString(entry.getKey(),
                            rule.legacy ? REASSIGN : new SignalAssociation(REASSIGN, rule.filter).encode());
                }
            if (!actions.commit())
                return;
            if (shortcuts != null && !home.edit().putString("shortcuts", shortcuts).commit())
                return;
            archive.edit().putBoolean("complete", true).commit();
        } catch (JSONException | ClassCastException e) {
            android.util.Log.w("DashboardMigration", "Configuration conservée : migration non appliquée", e);
        }
    }
    private LegacyDashboardMigration() {}
}
