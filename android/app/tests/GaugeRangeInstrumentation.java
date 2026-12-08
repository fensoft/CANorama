package com.fensoft.c4.gaugerangetest;
import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.EditText;
import android.widget.Spinner;
import java.io.File;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicReference;

/** Real editor + runtime scale, with a temporary in-memory DBC and no preference writes. */
public final class GaugeRangeInstrumentation extends Instrumentation {
    Activity activity;
    Object vehicle, original;
    Class<?> vehicleClass, itemClass, sourceClass, editorClass, valuesClass;
    Object editor;
    static void check(boolean yes, String message) {
        if (!yes)
            throw new AssertionError(message);
    }
    static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void set(Object o, String name, Object value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }
    static Object call(Class<?> c, Object o, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }
    void main(Runnable run) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                run.run();
            } catch (Throwable e) {
                error.set(e);
            }
        });
        if (error.get() != null)
            throw new AssertionError(error.get());
        waitForIdleSync();
    }
    Object item(String type, String fingerprint) throws Exception {
        Class<?> layout = activity.getClassLoader().loadClass("com.fensoft.c4.DashboardLayout");
        Object item = call(layout, null, "create", new Class<?>[] {String.class}, type);
        Object source = field(item, "source");
        set(source, "key", "dbc");
        set(source, "dbc", fingerprint);
        set(source, "signal", "100:TEMPERATURE");
        set(source, "factor", -2d);
        set(source, "offset", 10d);
        set(item, "min", 111d);
        set(item, "max", 222d);
        return item;
    }
    void open(Object item, boolean overlay) throws Exception {
        Class<?> saved = activity.getClassLoader().loadClass("com.fensoft.c4.DashboardEditor$Saved");
        Object callback = Proxy.newProxyInstance(
            saved.getClassLoader(), new Class<?>[] {saved}, (p, m, a) -> m.getName().equals("save") ? true : null);
        Constructor<?> c = editorClass.getDeclaredConstructor(
            Activity.class, itemClass, boolean.class, boolean.class, saved, Runnable.class);
        c.setAccessible(true);
        editor = c.newInstance(activity, item, overlay, false, callback, (Runnable) () -> {});
        call(editorClass, editor, "open", new Class<?>[0]);
        call(editorClass, editor, "refresh", new Class<?>[0]);
    }
    void close() throws Exception {
        if (editor != null) {
            ((Dialog) field(editor, "dialog")).dismiss();
            editor = null;
        }
    }
    void bounds(double min, double max, boolean auto) throws Exception {
        EditText lo = (EditText) field(editor, "min"), hi = (EditText) field(editor, "max");
        check(lo.isEnabled() != auto&& hi.isEnabled() != auto, "DBC bounds should be read-only only in overlays");
        check(Double.parseDouble(lo.getText().toString()) == min && Double.parseDouble(hi.getText().toString()) == max,
            "Actual editor bounds " + lo.getText() + ".." + hi.getText() + " expected " + min + ".." + max);
    }
    void levelModes(String hash) throws Exception {
        ClassLoader loader = activity.getClassLoader();
        Class<?> config = loader.loadClass("com.fensoft.c4.DashboardConfig");
        for (String type : new String[] {"volume", "brightness"})
            for (boolean overlay : new boolean[] {false, true}) {
                Object original = item(type, hash), source = field(original, "source");
                set(source, "factor", 1d);
                set(source, "offset", 0d);
                open(original, overlay);
                Spinner mode = (Spinner) field(editor, "levelMode");
                check(mode != null && mode.getSelectedItemPosition() == 0, "Level editor defaults to Direct");
                Constructor<?> constructor = valuesClass.getDeclaredConstructor(Context.class);
                constructor.setAccessible(true);
                Object values = constructor.newInstance(activity);
                java.util.Map<String, String> signals = new java.util.HashMap<>();
                signals.put("Confort;100:TEMPERATURE", "42.5");
                set(values, "signals", signals);
                check(call(valuesClass, values, "displayValue", new Class<?>[] {itemClass}, original).equals(42.5d),
                    "Direct runtime preserves the received decimal");
                mode.setSelection(1);
                call(editorClass, editor, "refresh", new Class<?>[0]);
                Object draft = field(editor, "draft");
                check(field(draft, "levelMode").equals("percent") && field(original, "levelMode").equals("direct"),
                    "Percentage changes draft only");
                bounds(0, 100, true);
                check(call(valuesClass, values, "displayValue", new Class<?>[] {itemClass}, draft).equals(50d),
                    "Actual runtime normalizes 42.5 on -40..125 to 50 percent");
                check(call(valuesClass, values, "unit", new Class<?>[] {itemClass}, draft).equals("%"),
                    "Actual runtime displays percent unit");
                org.json.JSONObject json =
                    (org.json.JSONObject) call(config, null, "json", new Class<?>[] {itemClass}, draft);
                java.util.List<?> decoded = (java.util.List<?>) call(config, null, "decode",
                    new Class<?>[] {String.class, boolean.class}, "[" + json.toString() + "]", overlay);
                check(decoded.size() == 1 && field(decoded.get(0), "levelMode").equals("percent"),
                    "Saved config restores percentage mode");
                json.remove("levelMode");
                decoded = (java.util.List<?>) call(config, null, "decode", new Class<?>[] {String.class, boolean.class},
                    "[" + json.toString() + "]", overlay);
                check(field(decoded.get(0), "levelMode").equals("direct"), "Legacy configs default to Direct");
                mode.setSelection(0);
                call(editorClass, editor, "refresh", new Class<?>[0]);
                bounds(-40, 125, true);
                check(call(valuesClass, values, "displayValue", new Class<?>[] {itemClass}, draft).equals(42.5d),
                    "Switching back to Direct preserves source value");
                close();
            }
    }
    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        boolean changed = false;
        try {
            activity = startActivitySync(new Intent()
                                             .setClassName("com.fensoft.c4", "com.fensoft.c4.MainActivity")
                                             .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ClassLoader loader = activity.getClassLoader();
            vehicleClass = loader.loadClass("com.fensoft.c4.VehicleDbc");
            vehicle = call(vehicleClass, null, "getInstance", new Class<?>[] {Context.class}, activity);
            for (int n = 0; n < 100 && Boolean.TRUE.equals(field(vehicle, "busy")); n++) SystemClock.sleep(100);
            check(!Boolean.TRUE.equals(field(vehicle, "busy")), "Initial DBC load settled");
            original = field(vehicle, "active");
            Class<?> activeClass = loader.loadClass("com.fensoft.c4.VehicleDbc$Active");
            Constructor<?> constructor =
                activeClass.getDeclaredConstructor(File.class, String.class, String.class, String.class);
            constructor.setAccessible(true);
            Object active = constructor.newInstance(new File(activity.getCacheDir(), "gauge-range-fixture.dbc"),
                "Gauge fixture", "", "BO_ 100 TEST: 2 ECU\n SG_ TEMPERATURE : 0|16@1+ (0.5,-40) [-40|125] \"C\" ECU\n");
            String hash = (String) field(field(active, "catalogue"), "fingerprint");
            itemClass = loader.loadClass("com.fensoft.c4.DashboardLayout$Item");
            sourceClass = loader.loadClass("com.fensoft.c4.DashboardLayout$Source");
            editorClass = loader.loadClass("com.fensoft.c4.DashboardWidgetEditor");
            valuesClass = loader.loadClass("com.fensoft.c4.DashboardValues");
            main(() -> {
                try {
                    set(vehicle, "active", active);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            changed = true;
            for (String type : new String[] {"dial", "arc", "segments", "bar", "vertical", "history"}) {
                main(() -> {
                    try {
                        Object saved = item(type, hash);
                        open(saved, true);
                        bounds(-240, 90, true);
                        check(field(saved, "min").equals(111d) && field(saved, "max").equals(222d),
                            "Preview does not mutate saved instance");
                        Object tile = field(field(editor, "preview"), "tile");
                        Object scale = call(tile.getClass(), tile, "gaugeRange", new Class<?>[0]);
                        check(field(scale, "min").equals(-240d) && field(scale, "max").equals(90d),
                            "Actual overlay preview uses same converted DBC range");
                        close();
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                });
            }
            main(() -> {
                try {
                    Object existing = item("dial", hash);
                    Class<?> tileClass = loader.loadClass("com.fensoft.c4.DashboardTile");
                    Constructor<?> ctor = tileClass.getDeclaredConstructor(Context.class, itemClass);
                    ctor.setAccessible(true);
                    Object tile = ctor.newInstance(activity, existing);
                    call(tileClass, tile, "overlay", new Class<?>[] {boolean.class}, true);
                    Constructor<?> vc = valuesClass.getDeclaredConstructor(Context.class);
                    vc.setAccessible(true);
                    call(tileClass, tile, "update", new Class<?>[] {valuesClass}, vc.newInstance(activity));
                    Object scale = call(tileClass, tile, "gaugeRange", new Class<?>[0]);
                    check(
                        field(scale, "min").equals(-240d), "Existing saved overlay uses DBC without reopening editor");
                    open(existing, false);
                    bounds(111, 222, false);
                    close();
                    Object missing = item("dial", "missing-reference");
                    open(missing, true);
                    check(((EditText) field(editor, "min")).getText().toString().equals("—"),
                        "Wrong reference does not silently use generic bounds");
                    check(!((EditText) field(editor, "min")).isEnabled(),
                        "Wrong reference does not become an editable fake DBC range");
                    close();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            main(() -> {
                try {
                    levelModes(hash);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            result.putString("stream",
                "PASS gauge DBC range: six overlay renderers, preview, saved instances, read-only editor, conversions, "
                + "level Direct/percent modes and persistence, dashboard compatibility");
        } catch (Throwable failure) {
            result.putString("stream", "FAIL gauge DBC range: " + failure);
        } finally {
            boolean restore = changed;
            try {
                main(() -> {
                    try {
                        close();
                        if (restore)
                            set(vehicle, "active", original);
                        if (activity != null)
                            activity.finish();
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                });
            } catch (Throwable failure) {
                result.putString("stream", "FAIL cleanup: " + failure);
            }
        }
        finish(result.getString("stream", "").startsWith("PASS") ? -1 : 0, result);
    }
}
