package com.fensoft.c4.migrationtest;
import android.app.*;
import android.content.*;
import android.os.*;
import java.lang.reflect.*;
import org.json.*;
/** Isolated preferences: never mutates the running dashboard, trips or captures. */
public final class LegacyDashboardMigrationInstrumentation extends Instrumentation {
    private static void check(boolean b, String why) {
        if (!b)
            throw new AssertionError(why);
    }
    private Object call(Class<?> c, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(null, args);
    }
    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        String prefix = "migration-test-" + System.nanoTime() + "-";
        Context isolated = new ContextWrapper(getTargetContext()) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences(prefix + name, mode);
            }
        };
        try {
            Class<?> c = getTargetContext().getClassLoader().loadClass("com.fensoft.c4.LegacyDashboardMigration");
            String named = (String) call(c, "removeObsolete", new Class<?>[] {String.class},
                "[{\"type\":\"openings\",\"title\":\"Voiture et ouvrants\"},{\"type\":\"openings\",\"title\":\"Mes "
                + "portes\"}]");
            JSONArray namedItems = new JSONArray(named);
            check("Ouvrants".equals(namedItems.getJSONObject(0).getString("title"))
                    && "Mes portes".equals(namedItems.getJSONObject(1).getString("title")),
                "Only default widget title renamed");
            String pageNames = (String) call(c, "renamePages", new Class<?>[] {String.class},
                "[{\"title\":\"C4 I · Conduite\"},{\"title\":\"Ma C4 I personnalisée\"}]");
            check(pageNames.contains("\"Conduite\"") && pageNames.contains("Ma C4 I personnalisée"),
                "Only exact shipped page title renamed");
            SharedPreferences p = isolated.getSharedPreferences("dashboard_layout", 0),
                              a = isolated.getSharedPreferences("rt3_associations", 0),
                              home = isolated.getSharedPreferences("MainActivity", 0),
                              records = isolated.getSharedPreferences("rt3_cockpit", 0);
            String widgets = "[{\"id\":\"old\",\"type\":\"rt3Odb\"},{\"id\":\"centre\",\"type\":\"vehicleCentre\"},{"
                             + "\"id\":\"keep\",\"type\":\"digital\",\"page\":\"personal\",\"x\":5,\"y\":3}]";
            p.edit()
                .putString("widgets", widgets)
                .putString("overlays", "[]")
                .putString("pages", "[{\"id\":\"personal\",\"name\":\"Mon écran\"}]")
                .putString("previous_backup", "undo-original")
                .commit();
            a.edit().putString("KEY 9", "@assoc1|ODB éclair|eq|1|").putString("KEY 10", "Caméra").commit();
            home.edit()
                .putString("reminders", "personal reminder")
                .putString("shortcuts", "[{\"page\":\"Centre véhicule\"},{\"page\":\"Historique\"}]")
                .commit();
            records.edit()
                .putString("records.fills", "personal fills")
                .putString("records.maintenance", "personal maintenance")
                .commit();
            call(c, "initialize", new Class<?>[] {Context.class}, isolated);
            JSONArray remaining = new JSONArray(p.getString("widgets", "[]"));
            check(remaining.length() == 1, "Only retired widgets removed");
            check(remaining.getJSONObject(0).getInt("x") == 5 && remaining.getJSONObject(0).getInt("y") == 3,
                "Coordinates preserved");
            check("undo-original".equals(p.getString("previous_backup", "")), "Restore undo untouched");
            check(p.getString("pages", "").contains("personal"), "Personal empty page retained");
            check("Caméra".equals(a.getString("KEY 10", "")), "Live association retained");
            check(a.getString("KEY 9", "").contains("Action à réaffecter"), "Retired action visibly disabled");
            check("personal reminder".equals(home.getString("reminders", ""))
                    && "personal fills".equals(records.getString("records.fills", ""))
                    && "personal maintenance".equals(records.getString("records.maintenance", "")),
                "Personal records preserved");
            check(new JSONArray(home.getString("shortcuts", "[]")).length() == 1, "Only old shortcut removed");
            SharedPreferences archive = isolated.getSharedPreferences("legacy_dashboard_migration", 0);
            String raw = archive.getString("raw", "");
            JSONObject original = new JSONObject(raw);
            check(widgets.equals(original.getJSONObject("dashboard_layout").getString("widgets")),
                "Raw dashboard archived byte-for-byte");
            check(original.getJSONObject("rt3_associations").getString("KEY 9").contains("ODB éclair"),
                "Raw learned action archived");
            p.edit().putString("widgets", "[]").commit();
            call(c, "initialize", new Class<?>[] {Context.class}, isolated);
            check(raw.equals(archive.getString("raw", "")), "Archive not overwritten");
            result.putString(
                "result", "PASS: removal, archive, undo, records, positions, action reassignment, idempotency");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable e) {
            result.putString("error", android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            for (String name : new String[] {"dashboard_layout", "rt3_associations", "rt3_association_names",
                     "rt3_cockpit", "MainActivity", "legacy_dashboard_migration"})
                isolated.getSharedPreferences(name, 0).edit().clear().commit();
        }
    }
}
