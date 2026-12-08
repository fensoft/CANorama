package com.fensoft.c4;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Android-independent cache: absent/stale observations are unknown, never false. */
final class CockpitNotificationData {
    private static final long MAX_AGE_MS = 120000;
    private static final class Entry {
        String pkg, category, title, text;
        long observed;
    }
    private final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();
    synchronized void put(String key, String pkg, String category, String title, String text, long now) {
        Entry e = new Entry();
        e.pkg = clean(pkg);
        e.category = clean(category);
        e.title = clean(title);
        e.text = clean(text);
        e.observed = now;
        entries.remove(key);
        entries.put(key, e);
    }
    synchronized void remove(String key) {
        entries.remove(key);
    }
    synchronized void clear() {
        entries.clear();
    }
    synchronized Map<String, String> snapshot(long now, String navigationPackage) {
        Map<String, String> out = new HashMap<String, String>();
        Iterator<Entry> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            Entry e = iterator.next();
            if (now < e.observed || now - e.observed > MAX_AGE_MS) {
                iterator.remove();
                continue;
            }
            if ("transport".equals(e.category) && !e.title.isEmpty()) {
                out.put("media.title", e.title);
                // Notification body may contain elapsed time or controls, not an artist.
                out.put("media.source", e.pkg + " (notification)");
                out.put("media.id", e.pkg + "|" + e.title);
            } else if ("call".equals(e.category)) {
                out.put("call.state", "notification");
                if (!e.title.isEmpty())
                    out.put("call.name", e.title);
            } else if ("navigation".equals(e.category) && e.pkg.equals(navigationPackage) && !e.pkg.isEmpty()) {
                String instruction = e.title + (e.title.isEmpty() || e.text.isEmpty() ? "" : " — ") + e.text;
                if (!instruction.isEmpty()) {
                    out.put("navigation.instruction", instruction);
                    out.put("navigation.source", e.pkg + " (notification, texte non structuré)");
                }
            }
        }
        return out;
    }
    static String voiceIntent(String text) {
        String value = clean(text).toLowerCase(Locale.ROOT);
        if (value.equals("mode nuit") || value.equals("night mode"))
            return "darkness";
        if (value.equals("retour") || value.equals("go back"))
            return "back";
        if (value.equals("ordinateur de bord") || value.equals("trip computer"))
            return "trip";
        return "";
    }
    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
