package com.fensoft.c4.portableeditortest;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Real editor dialogs: duplicate model independence, portable pickers and transactional cancel. */
public final class PortableEditorInstrumentation extends Instrumentation {
    Activity activity;
    Class<?> itemClass, editorClass, savedClass;
    Object editor;
    final List<Object> saved = new ArrayList<>();
    void check(boolean ok, String why) {
        if (!ok)
            throw new AssertionError(why);
    }
    Object field(Object owner, String name) {
        try {
            Field f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
    Object call(Object owner, String name, Class<?>[] types, Object... args) {
        try {
            Method m = (owner instanceof Class ? (Class<?>) owner : owner.getClass()).getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(owner instanceof Class ? null : owner, args);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
    void main(Runnable action) {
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
    View find(View view, String description) {
        if (description.equals(String.valueOf(view.getContentDescription()))
            || view instanceof TextView && description.equals(((TextView) view).getText().toString()))
            return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int n = 0; n < group.getChildCount(); n++) {
                View result = find(group.getChildAt(n), description);
                if (result != null)
                    return result;
            }
        }
        return null;
    }
    View root() {
        return ((Dialog) field(editor, "dialog")).getWindow().getDecorView();
    }
    View editable(View view, String name) {
        if (view instanceof EditText && name.equals(String.valueOf(view.getContentDescription())))
            return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int n = 0; n < group.getChildCount(); n++) {
                View result = editable(group.getChildAt(n), name);
                if (result != null)
                    return result;
            }
        }
        return null;
    }
    void edit(String name, String text) {
        main(() -> {
            View v = editable(root(), name);
            check(v instanceof EditText, "Missing field " + name);
            ((EditText) v).setText(text);
        });
    }
    void click(String name) {
        main(() -> {
            View v = find(root(), name);
            check(v != null, "Missing button " + name);
            check(v.performClick(), "Cannot click " + name);
        });
    }
    String firstLabel() {
        try {
            Class<?> panels = activity.getClassLoader().loadClass("com.fensoft.c4.PortablePanels");
            return (String) call(
                panels, "label", new Class<?>[] {String.class, String.class}, "portableValues", "value1");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
    void open(Object item, boolean fresh) {
        main(() -> {
            try {
                Object save = Proxy.newProxyInstance(
                    activity.getClassLoader(), new Class<?>[] {savedClass}, (proxy, method, args) -> {
                        if (method.getName().equals("save")) {
                            saved.add(args[0]);
                            return true;
                        }
                        return null;
                    });
                Constructor<?> constructor = editorClass.getDeclaredConstructor(
                    Activity.class, itemClass, boolean.class, boolean.class, savedClass, Runnable.class);
                constructor.setAccessible(true);
                editor = constructor.newInstance(activity, item, true, fresh, save, (Runnable) () -> {});
                call(editor, "open", new Class<?>[0]);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }
    @SuppressWarnings("unchecked")
    Object source(Object item) {
        return ((Map<String, Object>) field(item, "inputs")).get("value1");
    }
    android.view.accessibility.AccessibilityNodeInfo node(
        android.view.accessibility.AccessibilityNodeInfo root, String text) {
        if (root == null)
            return null;
        if (text.equals(String.valueOf(root.getText())))
            return root;
        for (int n = 0; n < root.getChildCount(); n++) {
            android.view.accessibility.AccessibilityNodeInfo result = node(root.getChild(n), text);
            if (result != null)
                return result;
        }
        return null;
    }
    void chooseText(String text) {
        waitForIdleSync();
        android.view.accessibility.AccessibilityNodeInfo view = null;
        for (int attempt = 0; attempt < 30 && view == null; attempt++) {
            view = node(getUiAutomation().getRootInActiveWindow(), text);
            if (view == null) {
                SystemClock.sleep(100);
                waitForIdleSync();
            }
        }
        check(view != null, "Missing source choice " + text);
        android.graphics.Rect bounds = new android.graphics.Rect();
        view.getBoundsInScreen(bounds);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event =
                MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, bounds.centerX(), bounds.centerY(), 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            check(getUiAutomation().injectInputEvent(event, true), "Cannot choose " + text);
            event.recycle();
        }
        SystemClock.sleep(120);
        waitForIdleSync();
    }
    void bind(String name) {
        main(() -> {
            Object first = ((List<?>) field(editor, "sourceFields")).get(0);
            check(((Button) field(first, "choose")).performClick(), "Open portable source picker");
        });
        chooseText("Donnée locale");
        chooseText(name);
    }
    void screenshot(String name) {
        try {
            SystemClock.sleep(150);
            android.graphics.Bitmap image = getUiAutomation().takeScreenshot();
            java.io.File directory =
                new java.io.File(getTargetContext().getExternalFilesDir(null), "portable-editor-previews");
            directory.mkdirs();
            try (java.io.FileOutputStream out =
                     new java.io.FileOutputStream(new java.io.File(directory, name + ".png"))) {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            image.recycle();
        } catch (Exception e) {
            throw new AssertionError(e);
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
        try {
            activity = startActivitySync(new Intent()
                                             .setClassName("com.fensoft.c4", "com.fensoft.c4.MainActivity")
                                             .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            ClassLoader loader = activity.getClassLoader();
            Class<?> layout = loader.loadClass("com.fensoft.c4.DashboardLayout");
            itemClass = loader.loadClass("com.fensoft.c4.DashboardLayout$Item");
            editorClass = loader.loadClass("com.fensoft.c4.DashboardWidgetEditor");
            savedClass = loader.loadClass("com.fensoft.c4.DashboardEditor$Saved");
            String label = firstLabel();
            String[] aliases = {"Mon autonomie", "Ma distance"};
            String[] keys = {"local.tripDuration", "local.tripDistance"};
            String[] sourceNames = {"Durée du trajet", "Distance du trajet"};
            int[] priorities = {23, 81};
            for (int n = 0; n < 2; n++) {
                Object item = call(layout, "create", new Class<?>[] {String.class}, "portableValues");
                check(((String) field(source(item), "key")).isEmpty(), "Portable model must not guess a source");
                open(item, true);
                check(field(editor, "renderer") == null, "Portable renderer must stay dedicated");
                bind(sourceNames[n]);
                edit("Libellé · " + label, aliases[n]);
                edit("Unité · " + label, "km");
                screenshot("panel-" + n + "-signals");
                click("Onglet Déclenchement");
                edit("Priorité (0 à 100)", Integer.toString(priorities[n]));
                screenshot("panel-" + n + "-trigger");
                click("Enregistrer");
                check(saved.size() == n + 1, "Save callback");
                check(field(item, "title").equals(field(saved.get(n), "title")),
                    "Field alias must not change global title");
            }
            check(!field(saved.get(0), "id").equals(field(saved.get(1), "id")), "Duplicate model IDs independent");
            for (int n = 0; n < 2; n++) {
                Object item = saved.get(n);
                check("portable_panel".equals(field(item, "renderer")), "Refresh cannot override portable renderer");
                check(aliases[n].equals(field(source(item), "label")), "Independent field alias");
                check(keys[n].equals(field(source(item), "key")), "Independent field source");
                check("km".equals(field(source(item), "unit")), "Per-field unit");
                check(((Integer) field(item, "priority")) == priorities[n], "Independent priority");
            }
            Object original = saved.get(0);
            open(original, false);
            bind("Distance du trajet");
            edit("Libellé · " + label, "Annulé");
            edit("Unité · " + label, "% ");
            click("Onglet Déclenchement");
            edit("Priorité (0 à 100)", "101");
            click("Enregistrer");
            check(saved.size() == 2, "Out-of-range priority rejected");
            edit("Priorité (0 à 100)", "2.5");
            click("Enregistrer");
            check(saved.size() == 2, "Fractional priority rejected");
            edit("Priorité (0 à 100)", "99");
            click("Annuler");
            check(saved.size() == 2, "Cancel never calls save");
            check(aliases[0].equals(field(source(original), "label")), "Cancel preserves original source alias");
            check(keys[0].equals(field(source(original), "key")), "Cancel preserves original source binding");
            check("km".equals(field(source(original), "unit")), "Cancel preserves original source unit");
            check(((Integer) field(original, "priority")) == 23, "Cancel preserves priority");
            result.putString(
                "stream", "PASS portable editor duplicate model aliases, units, source drafts, priority and cancel\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (editor != null)
                main(() -> ((Dialog) field(editor, "dialog")).dismiss());
        }
    }
}
