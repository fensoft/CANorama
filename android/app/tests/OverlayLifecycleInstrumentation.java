package com.fensoft.c4.overlaylifecycle;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import java.util.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicReference;
public final class OverlayLifecycleInstrumentation extends Instrumentation {
    static void check(boolean value, String why) {
        if (!value)
            throw new AssertionError(why);
    }
    static Object field(Object o, String key) throws Exception {
        Field f = o.getClass().getDeclaredField(key);
        f.setAccessible(true);
        return f.get(o);
    }
    static Object call(Object o, String key) throws Exception {
        Method m = o.getClass().getDeclaredMethod(key);
        m.setAccessible(true);
        return m.invoke(o);
    }
    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        start();
    }
    @Override
    public void onStart() {
        Bundle out = new Bundle();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            Context c = getTargetContext();
            SharedPreferences p = c.getSharedPreferences("dashboard_layout", 0);
            String overlays = p.getString("overlays", "[]"), positions = p.getString("overlay_positions", "{}");
            String oldPreview = p.getString("preview", "");
            long oldUntil = p.getLong("preview_until", 0);
            SharedPreferences dark = c.getSharedPreferences("rt3_cockpit", 0);
            boolean wasDark = dark.getBoolean("dark", false);
            dark.edit().putBoolean("dark", false).commit();
            Object manager = null;
            try {
                check(
                    android.provider.Settings.canDrawOverlays(c), "Overlay permission required for actual window test");
                p.edit()
                    .putString("overlays",
                        "[{\"id\":\"lifecycle-clock\",\"type\":\"clock\",\"title\":\"Horloge\",\"trigger\":\"always\"}"
                        + "]")
                    .putString("overlay_positions", "{}")
                    .remove("preview")
                    .remove("preview_until")
                    .commit();
                Class<?> type = c.getClassLoader().loadClass("com.fensoft.c4.DashboardOverlays");
                Constructor<?> ctor = type.getDeclaredConstructor(Context.class);
                ctor.setAccessible(true);
                manager = ctor.newInstance(c);
                call(manager, "update");
                Object slot = ((Map<?, ?>) field(manager, "slots")).get("lifecycle-clock");
                View view = (View) field(slot, "view");
                check(view != null && view.getParent() != null,
                    "Known clock creates real overlay: item=" + field(field(slot, "item"), "type")
                        + " renderer=" + field(field(slot, "item"), "renderer")
                        + " source=" + field(field(field(slot, "item"), "source"), "key") + " enabled="
                        + field(field(slot, "item"), "enabled") + " trigger=" + field(field(slot, "item"), "trigger")
                        + " dark=" + dark.getBoolean("dark", false));
                check(view.performClick(), "Overlay tap has a dismissal action");
                check(field(slot, "view") == null, "Tap removes overlay window");
                call(manager, "update");
                check(field(slot, "view") == null, "Always-visible overlay stays dismissed on next refresh");
                p.edit()
                    .putString("preview", "lifecycle-clock")
                    .putLong("preview_until", SystemClock.elapsedRealtime() + 5000)
                    .commit();
                call(manager, "update");
                check(field(slot, "view") != null, "Explicit preview reopens dismissed overlay");
                p.edit().putString("overlays",
                    "[{\"id\":\"unknown-preview\",\"type\":\"digital\",\"trigger\":\"nonzero\",\"source\":{\"key\":\"dbc\",\"dbc\":\"missing\",\"signal\":\"missing\"}}]")
                    .putString("preview","unknown-preview")
                    .putLong("preview_until",SystemClock.elapsedRealtime()+3600000).commit();
                call(manager,"update");
                Object unknownSlot=((Map<?,?>)field(manager,"slots")).get("unknown-preview");
                check(field(unknownSlot,"view")==null,"Stale preview from a previous boot cannot force an unknown overlay visible");
                check(!p.contains("preview_until")&&!p.contains("preview"),"Invalid preview is cleared permanently");
            } catch (Throwable e) {
                failure.set(e);
            } finally {
                try {
                    if (manager != null)
                        call(manager, "close");
                } catch (Exception e) {
                    failure.set(e);
                }
                dark.edit().putBoolean("dark", wasDark).commit();
                p.edit()
                    .putString("overlays", overlays)
                    .putString("overlay_positions", positions)
                    .putString("preview", oldPreview)
                    .putLong("preview_until", oldUntil)
                    .commit();
            }
        });
        out.putString("stream",
            failure.get() == null
                ? "PASS overlay lifecycle: real window, tap dismissal, no resurrection, explicit preview"
                : "FAIL overlay lifecycle: " + failure.get());
        finish(failure.get() == null ? -1 : 0, out);
    }
}
