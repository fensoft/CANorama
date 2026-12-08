package com.fensoft.c4.modelvisual;
import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Render actual model tiles with isolated, explicitly synthetic physical values. */
public final class VehicleModelVisualInstrumentation extends Instrumentation {
    static Object field(Object o, String n) throws Exception {
        Field f = o.getClass().getDeclaredField(n);
        f.setAccessible(true);
        return f.get(o);
    }
    static void set(Object o, String n, Object v) throws Exception {
        Field f = o.getClass().getDeclaredField(n);
        f.setAccessible(true);
        f.set(o, v);
    }
    static Object call(Class<?> c, Object o, String n, Class<?>[] types, Object... args) throws Exception {
        Method m = c.getDeclaredMethod(n, types);
        m.setAccessible(true);
        return m.invoke(o, args);
    }
    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) != -1) out.write(b, 0, n);
        return out.toString("UTF-8");
    }
    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        start();
    }
    @Override
    public void onStart() {
        Bundle out = new Bundle();
        try {
            Context context = getTargetContext();
            ClassLoader cl = context.getClassLoader();
            Class<?> catalogue = cl.loadClass("com.fensoft.c4.DbcCatalogue"),
                     models = cl.loadClass("com.fensoft.c4.C4DashboardProfiles"),
                     values = cl.loadClass("com.fensoft.c4.DashboardValues"),
                     tileClass = cl.loadClass("com.fensoft.c4.DashboardTile"),
                     itemClass = cl.loadClass("com.fensoft.c4.DashboardLayout$Item");
            Constructor<?> dbcConstructor = catalogue.getDeclaredConstructor(String.class);
            dbcConstructor.setAccessible(true);
            Object dbc;
            try (InputStream in = getContext().getAssets().open("canonical.dbc")) {
                dbc = dbcConstructor.newInstance(read(in));
            }
            Constructor<?> valuesConstructor = values.getDeclaredConstructor(Context.class);
            valuesConstructor.setAccessible(true);
            Object snapshot = valuesConstructor.newInstance(context);
            set(snapshot, "catalogue", dbc);
            set(snapshot, "fingerprint", field(dbc, "fingerprint"));
            Map<String, String> signals = new HashMap<>();
            for (Object info : (List<?>) call(catalogue, dbc, "signalDefinitions", new Class<?>[0])) {
                double min = ((Number) field(info, "min")).doubleValue(),
                       max = ((Number) field(info, "max")).doubleValue();
                signals.put("Confort;" + field(info, "key"), Double.toString(min <= 0 && max >= 0 ? 0 : min));
            }
            String[][] samples = {{"182:SPEED", "86"}, {"182:RPM", "2350"}, {"246:MAIN_STATUS", "1"},
                {"353:FILTERED_FUEL_LEVEL", "54"}, {"545:AUTONOMY", "620"},
                {"545:TRIP_INSTANT_FUEL_CONSUMPTION", "5.8"}, {"246:EXTERNAL_FILTERED_TEMPERATURE", "12"},
                {"246:COOLANT_TEMPERATURE", "88"}, {"353:ENGINE_OIL_TEMPERATURE", "94"},
                {"483:CENTER_TEMPERATURE_SETPOINT", "3"}, {"483:FRONT_LEFT_TEMPERATURE_SETPOINT", "11"},
                {"483:FRONT_RIGHT_TEMPERATURE_SETPOINT", "13"}, {"483:AIR_SPEED_LEVEL", "3"},
                {"483:AC_AUTOMATIC_MODE_STATUS", "1"}, {"483:AC_DUAL_MODE", "1"}, {"400:CABIN_AIR_TEMPERATURE", "20.5"},
                {"658:DRIVER_SEATBELT_STATUS", "2"}, {"658:FRONT_PASSENGER_SEATBELT_STATUS", "2"},
                {"658:REAR_ROW2_LEFT_SEATBELT_STATUS", "2"}, {"658:REAR_ROW2_CENTER_SEATBELT_STATUS", "2"},
                {"658:REAR_ROW2_RIGHT_SEATBELT_STATUS", "2"}, {"658:SEATBELT_EQUIPPED_SEAT_COUNT", "5"},
                {"481:GENERAL_TPMS_STATUS", "7"}, {"225:AAS_DISPLAY_REQUEST", "1"}, {"225:FRONT_STATUS", "4"},
                {"225:REAR_PARK_ASSIST_STATUS", "4"}, {"225:FRONT_LEFT_STATUS", "6"}, {"225:FRONT_MIDDLE_STATUS", "5"},
                {"225:FRONT_RIGHT_STATUS", "6"}, {"225:REAR_LEFT_STATUS", "3"}, {"225:REAR_MIDDLE_STATUS", "2"},
                {"225:REAR_RIGHT_STATUS", "4"}, {"421:VOLUME", "15"}, {"357:SRC_SEL", "6"},
                {"296:GEAR_POSITION_TO_DISPLAY", "3"}, {"268:VEHICLE_LOCK_STATE", "1"}, {"935:DISTANCE", "12000"},
                {"935:TIME", "240"}, {"296:LOW_BEAM", "1"}, {"296:SIDELIGHTS", "1"}};
            for (String[] pair : samples) signals.put("Confort;" + pair[0], pair[1]);
            for (String corner : new String[] {"FRONT_LEFT", "FRONT_RIGHT", "REAR_LEFT", "REAR_RIGHT"}) {
                signals.put("Confort;929:" + corner + "_TYRE_PRESSURE", "2.4");
                signals.put("Confort;481:" + corner + "_WHEEL_STATUS", "16");
            }
            set(snapshot, "signals", signals);
            Object model = call(models, null, "load", new Class<?>[] {Context.class}, context);
            List<?> widgets = (List<?>) field(model, "widgets");
            Constructor<?> tileConstructor = tileClass.getDeclaredConstructor(Context.class, itemClass);
            tileConstructor.setAccessible(true);
            File directory = new File(context.getExternalFilesDir(null), "model-visual-preview");
            directory.mkdirs();
            for (String page :
                new String[] {"p01", "p02", "p04", "p09", "p10", "p11", "p21", "p25", "p26", "p36", "p42"}) {
                final Throwable[] error = {null};
                runOnMainSync(() -> {
                    try {
                        Bitmap image = Bitmap.createBitmap(1024, 448, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(image);
                        canvas.drawColor(0xff111820);
                        for (Object item : widgets)
                            if (field(item, "page").equals("vehicle-" + page)) {
                                View tile = (View) tileConstructor.newInstance(context, item);
                                call(tileClass, tile, "update", new Class<?>[] {values}, snapshot);
                                int x = ((Number) field(item, "x")).intValue() * 128 + 4,
                                    y = (int) (((Number) field(item, "y")).intValue() * 89.6f) + 4,
                                    w = ((Number) field(item, "w")).intValue() * 128 - 8,
                                    h = (int) (((Number) field(item, "h")).intValue() * 89.6f) - 8;
                                tile.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                                tile.layout(0, 0, w, h);
                                int save = canvas.save();
                                canvas.translate(x, y);
                                tile.draw(canvas);
                                canvas.restoreToCount(save);
                            }
                        try (OutputStream stream = new FileOutputStream(new File(directory, page + "-synthetic.png"))) {
                            image.compress(Bitmap.CompressFormat.PNG, 100, stream);
                        }
                        image.recycle();
                    } catch (Throwable e) {
                        error[0] = e;
                    }
                });
                if (error[0] != null)
                    throw new AssertionError(error[0]);
            }
            out.putString(
                "stream", "PASS visual model: 11 pages rendered using actual widgets and isolated synthetic data");
            finish(-1, out);
        } catch (Throwable e) {
            StringWriter trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            out.putString("stream", "FAIL visual model: " + trace);
            finish(0, out);
        }
    }
}
