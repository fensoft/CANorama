package com.fensoft.c4.relocationtest;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Actual settings view assertions; modified preferences are restored even after failure. */
public final class OverlayRelocationInstrumentation extends Instrumentation {
    private Activity activity;
    private static void check(boolean value, String why) {
        if (!value)
            throw new AssertionError(why);
    }
    private void main(Runnable action) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                action.run();
            } catch (Throwable e) {
                error.set(e);
            }
        });
        if (error.get() != null)
            throw new AssertionError(error.get());
        waitForIdleSync();
    }
    private View find(View view, String description) {
        if (description.equals(String.valueOf(view.getContentDescription())))
            return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int n = 0; n < group.getChildCount(); n++) {
                View found = find(group.getChildAt(n), description);
                if (found != null)
                    return found;
            }
        }
        return null;
    }
    private String texts(View view) {
        StringBuilder out = new StringBuilder();
        if (view instanceof TextView)
            out.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int n = 0; n < group.getChildCount(); n++) out.append(texts(group.getChildAt(n)));
        }
        return out.toString();
    }
    private View root() {
        return activity.getWindow().getDecorView();
    }
    private String content() {
        return texts(root().findViewWithTag("settings-content-scroll"));
    }
    private void click(String description) {
        main(() -> {
            View v = find(root(), description);
            check(v != null && v.performClick(), "Missing action: " + description);
        });
    }
    @SuppressWarnings("unchecked")
    private static void restore(SharedPreferences prefs, Map<String, ?> snapshot) {
        SharedPreferences.Editor edit = prefs.edit().clear();
        for (Map.Entry<String, ?> entry : snapshot.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof String)
                edit.putString(key, (String) value);
            else if (value instanceof Integer)
                edit.putInt(key, (Integer) value);
            else if (value instanceof Long)
                edit.putLong(key, (Long) value);
            else if (value instanceof Float)
                edit.putFloat(key, (Float) value);
            else if (value instanceof Boolean)
                edit.putBoolean(key, (Boolean) value);
            else if (value instanceof Set)
                edit.putStringSet(key, new HashSet<>((Set<String>) value));
        }
        check(edit.commit(), "Restore prefs");
    }
    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        Map<String, Map<String, ?>> snapshots = new HashMap<>();
        Context context = getTargetContext();
        boolean passed = false;
        try {
            for (String name : new String[] {"MainActivity", "dashboard_layout", "cockpit_android_events"})
                snapshots.put(name, new HashMap<>(context.getSharedPreferences(name, 0).getAll()));
            // Seed two ordinary independent common instances. No vehicle bindings or legacy engine.
            context.getSharedPreferences("dashboard_layout", 0)
                .edit()
                .putString("overlays",
                    "[{\"id\":\"relocation-a\",\"type\":\"clock\",\"title\":\"Instance "
                    + "Alpha\"},{\"id\":\"relocation-b\",\"type\":\"clock\",\"title\":\"Instance Beta\"}]")
                .commit();
            activity = startActivitySync(new Intent()
                                             .setClassName("com.fensoft.c4", "com.fensoft.c4.MainActivity")
                                             .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            click("Réglages");
            click("Catégorie : Overlay");
            main(() -> {
                String s = content();
                check(s.contains("Ajouter un overlay"), "Common add action");
                check(s.contains("Instance Alpha") && s.contains("Instance Beta"), "Common instance list");
                for (String forbidden : new String[] {"RT3", "C4", "Choisir les overlays", "notifications",
                         "Fournisseur navigation", "DARK", "Taille et zones protégées"})
                    check(!s.contains(forbidden), "Overlay leaks unrelated UI: " + forbidden);
            });
            click("Catégorie : Sources / intégrations");
            main(() -> {
                String s = content();
                check(s.contains("notifications"), "Notification source access relocated");
                check(s.contains("Fournisseur navigation"), "Navigation provider relocated");
                check(s.contains("facultatives") || s.contains("optionnelles"), "Android sources optional");
                check(!s.contains("Ajouter un overlay"), "Sources do not own instance catalogue");
            });
            click("Catégorie : Apparence");
            main(() -> check(content().contains("DARK Android"), "DARK global appearance entry"));
            click("Catégorie : Véhicule et DBC");
            main(() -> {
                check(!content().contains("Centre véhicule") && !content().contains("Préréglages véhicule"),
                    "Vehicle centre and old model entry are removed");
                check(!content().contains("Profils RT3"), "No old RT3 overlay profile label");
            });
            passed = true;
        } catch (Throwable failure) {
            result.putString("stream", "FAIL " + failure + "\n");
        } finally {
            try {
                if (activity != null)
                    main(() -> activity.finish());
                for (Map.Entry<String, Map<String, ?>> entry : snapshots.entrySet())
                    restore(context.getSharedPreferences(entry.getKey(), 0), entry.getValue());
            } catch (Throwable failure) {
                passed = false;
                result.putString("stream", "FAIL cleanup " + failure + "\n");
            }
        }
        if (passed)
            result.putString("stream",
                "PASS overlay settings relocation: common instances only, optional sources, appearance DARK, models "
                + "only in restore\n");
        finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
