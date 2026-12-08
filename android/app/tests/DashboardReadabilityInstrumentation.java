package com.fensoft.c4.readabilitytest;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.view.View;
import java.lang.reflect.*;
import java.util.*;

/** Measures actual rendered ink, not a font constant or a proposed sizing formula. */
public final class DashboardReadabilityInstrumentation extends Instrumentation {
    static final class Ink {
        String text;
        RectF bounds;
        float size;
        Ink(String t, RectF b, float size) {
            text = t;
            bounds = b;
            this.size = size;
        }
    }
    static final class Recording extends Canvas {
        final List<Ink> inks = new ArrayList<>();
        Recording(Bitmap b) {
            super(b);
        }
        @Override
        public void drawText(String s, float x, float y, Paint p) {
            Rect r = new Rect();
            p.getTextBounds(s, 0, s.length(), r);
            float shift = p.getTextAlign() == Paint.Align.CENTER ? -p.measureText(s) / 2
                : p.getTextAlign() == Paint.Align.RIGHT          ? -p.measureText(s)
                                                                 : 0;
            RectF bounds = new RectF(r);
            bounds.offset(x + shift, y);
            if (!bounds.isEmpty())
                inks.add(new Ink(s, bounds, p.getTextSize()));
            super.drawText(s, x, y, p);
        }
    }
    static void check(boolean yes, String message) {
        if (!yes)
            throw new AssertionError(message);
    }
    static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void set(Object o, String name, Object v) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, v);
    }
    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        final Throwable[] failure = {null};
        runOnMainSync(() -> {
            try {
                ClassLoader loader = getTargetContext().getClassLoader();
                Class<?> layout = loader.loadClass("com.fensoft.c4.DashboardLayout"),
                         itemClass = loader.loadClass("com.fensoft.c4.DashboardLayout$Item"),
                         valuesClass = loader.loadClass("com.fensoft.c4.DashboardValues"),
                         tileClass = loader.loadClass("com.fensoft.c4.DashboardTile");
                Method create = layout.getDeclaredMethod("create", String.class);
                create.setAccessible(true);
                Constructor<?> valuesCtor = valuesClass.getDeclaredConstructor(Context.class);
                valuesCtor.setAccessible(true);
                Constructor<?> tileCtor = tileClass.getDeclaredConstructor(Context.class, itemClass);
                tileCtor.setAccessible(true);
                Method update = tileClass.getDeclaredMethod("update", valuesClass);
                update.setAccessible(true);
                String[] renderers = {"digital", "dial", "arc", "vertical", "history", "segments", "bar", "minmax"};
                float[] minimum = {16, 14, 14, 14, 10, 14, 14, 14};
                int count = 0;
                for (int n = 0; n < renderers.length; n++) {
                    Object item = create.invoke(null, "digital");
                    set(item, "renderer", renderers[n]);
                    set(item, "title", "Vitesse");
                    set(item, "unit", "km/h");
                    set(item, "decimals", 0);
                    set(item, "w", 1);
                    set(item, "h", 1);
                    set(field(item, "source"), "key", "readability");
                    Object values = valuesCtor.newInstance(getTargetContext());
                    Map state = (Map) field(values, "state");
                    state.clear();
                    state.put("readability", 86d);
                    View tile = (View) tileCtor.newInstance(getTargetContext(), item);
                    update.invoke(tile, values);
                    checkRender(tile, "86", 120, 81, minimum[n], renderers[n]);
                    count++;
                }
                for (String[] data :
                    new String[][] {{"64.7", "1", "L/100 km", "64,7"}, {"2350", "0", "tr/min", "2350"}}) {
                    Object item = create.invoke(null, "digital");
                    set(item, "title", "Mesure");
                    set(item, "unit", data[2]);
                    set(item, "decimals", Integer.parseInt(data[1]));
                    set(field(item, "source"), "key", "readability");
                    Object values = valuesCtor.newInstance(getTargetContext());
                    ((Map) field(values, "state")).put("readability", Double.parseDouble(data[0]));
                    View tile = (View) tileCtor.newInstance(getTargetContext(), item);
                    update.invoke(tile, values);
                    checkRender(tile, data[3], 120, 81, 16, "digital with " + data[2]);
                    count++;
                }
                for (String title : new String[] {"Valeur numérique", "Température moteur", "Consommation moyenne",
                         "Temperature moteur et informations du vehicule tres detaillees"}) {
                    Object item = create.invoke(null, "digital");
                    set(item, "title", title);
                    set(item, "unit", "km/h");
                    set(item, "decimals", 0);
                    set(field(item, "source"), "key", "readability");
                    Object values = valuesCtor.newInstance(getTargetContext());
                    ((Map) field(values, "state")).put("readability", 86d);
                    View tile = (View) tileCtor.newInstance(getTargetContext(), item);
                    update.invoke(tile, values);
                    checkRender(tile, "86", 120, 81, 14, "wrapped title " + title);
                    count++;
                }
                result.putString("stream",
                    "PASS readability: " + count
                        + " small instruments have readable titles, balanced values and no text clipping/overlap");
            } catch (Throwable e) {
                failure[0] = e;
            }
        });
        if (failure[0] != null) {
            result.putString("stream", "FAIL readability: " + failure[0]);
            finish(0, result);
        } else
            finish(-1, result);
    }
    private void checkRender(View tile, String value, int w, int h, float minimum, String kind) {
        tile.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        tile.layout(0, 0, w, h);
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Recording canvas = new Recording(bitmap);
        tile.draw(canvas);
        boolean found = false;
        int titles = 0;
        for (int n = 0; n < canvas.inks.size(); n++) {
            Ink ink = canvas.inks.get(n);
            if (ink.bounds.top < 25 && !ink.text.equals(value) && !ink.text.equals("km/h") && !ink.text.equals("tr/min")
                && !ink.text.equals("L/100 km")) {
                titles++;
                check(ink.size >= 16, "Title too small in " + kind + ": " + ink.size + "px");
            }
            check(ink.bounds.left >= -1 && ink.bounds.top >= -1 && ink.bounds.right <= w + 1
                    && ink.bounds.bottom <= h + 1,
                "Clipped " + kind + " text " + ink.text);
            if (ink.text.equals(value)) {
                found = true;
                check(ink.bounds.height() >= minimum,
                    kind + " primary value too small: " + ink.bounds.height() + "px; requires " + minimum + "px");
            }
            for (int j = 0; j < n; j++) {
                RectF other = canvas.inks.get(j).bounds;
                float dx = Math.min(ink.bounds.right, other.right) - Math.max(ink.bounds.left, other.left),
                      dy = Math.min(ink.bounds.bottom, other.bottom) - Math.max(ink.bounds.top, other.top);
                check(dx <= 1 || dy <= 1, "Overlapping " + kind + " labels");
            }
        }
        check(found, "Missing numeric value " + kind);
        check(titles >= 1, "Readable title retained " + kind);
        bitmap.recycle();
    }
}
