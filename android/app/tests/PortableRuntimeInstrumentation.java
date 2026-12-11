package com.fensoft.c4.portableruntime;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.lang.reflect.*;
import java.util.*;
import org.json.*;

/** Tests actual Android snapshot conversion and config serialization without changing preferences. */
public final class PortableRuntimeInstrumentation extends Instrumentation {
    private boolean liveRadar;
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
    static Object call(Class<?> c, Object o, String name, Class<?>[] args, Object... values) throws Exception {
        Method m = c.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m.invoke(o, values);
    }
    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        liveRadar=args!=null&&"true".equals(args.getString("liveRadar"));
        start();
    }
    private void probeRadar() throws Exception {
        Context context=getTargetContext();ClassLoader loader=context.getClassLoader();
        Class<?> service=loader.loadClass("com.fensoft.c4.SimulationService"),config=loader.loadClass("com.fensoft.c4.DashboardConfig"),values=loader.loadClass("com.fensoft.c4.DashboardValues"),source=loader.loadClass("com.fensoft.c4.DashboardLayout$Source");
        context.startForegroundService(new android.content.Intent(context,service));
        Constructor<?> ctor=values.getDeclaredConstructor(Context.class);ctor.setAccessible(true);
        List<?> overlays=(List<?>)call(config,null,"load",new Class<?>[]{Context.class,boolean.class},context,true);
        Object radar=null;for(Object item:overlays)if("radar".equals(field(item,"type"))){radar=item;break;}
        check(radar!=null,"No configured radar overlay");
        for(int tick=0;tick<14;tick++){
            Thread.sleep(500);Object snapshot=ctor.newInstance(context);Map state=(Map)field(snapshot,"state"),inputs=(Map)field(radar,"inputs");
            StringBuilder levels=new StringBuilder();
            for(String key:new String[]{"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"}){
                Object selected=inputs.get(key);if(selected!=null)levels.append(key).append('=').append(call(values,snapshot,"read",new Class<?>[]{source},selected)).append(' ');
            }
            Field runningField=service.getDeclaredField("running");runningField.setAccessible(true);Object running=runningField.get(null);boolean visible=false,dismissed=false;
            if(running!=null){Object manager=field(running,"dashboardOverlays");if(manager!=null)for(Object slot:((Map<?,?>)field(manager,"slots")).values())if(field(field(slot,"item"),"id").equals(field(radar,"id"))){visible=field(slot,"view")!=null;dismissed=(Boolean)field(slot,"dismissed");}}
            Bundle line=new Bundle();line.putString("stream","radar t="+(tick+1)*500+" esp="+state.get("esp")+" trigger="+field(radar,"trigger")+" value="+call(values,snapshot,"read",new Class<?>[]{radar.getClass()},radar)+" visible="+visible+" dismissed="+dismissed+" "+levels+"\n");sendStatus(0,line);
        }
        Bundle done=new Bundle();done.putString("stream","DONE live radar observation (read-only configuration)\n");finish(-1,done);
    }
    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            if(liveRadar){probeRadar();return;}
            ClassLoader loader = getTargetContext().getClassLoader();
            Class<?> source = loader.loadClass("com.fensoft.c4.DashboardLayout$Source"),
                     values = loader.loadClass("com.fensoft.c4.DashboardValues"),
                     layout = loader.loadClass("com.fensoft.c4.DashboardLayout"),
                     config = loader.loadClass("com.fensoft.c4.DashboardConfig");
            Constructor<?> sourceConstructor = source.getDeclaredConstructor(String.class);
            sourceConstructor.setAccessible(true);
            Object duration = sourceConstructor.newInstance("local.tripDuration");
            set(duration, "factor", 1d / 60);
            set(duration, "offset", 2d);
            set(duration, "unit", "min");
            set(duration, "label", "Durée personnalisée");
            Constructor<?> snapshotConstructor = values.getDeclaredConstructor(Context.class);
            snapshotConstructor.setAccessible(true);
            Object snapshot = snapshotConstructor.newInstance(getTargetContext());
            Map state = (Map) field(snapshot, "state");
            state.clear();
            state.put("tripStarted", ((Number) field(snapshot, "now")).longValue() - 120000);
            String text = (String) call(values, snapshot, "readText", new Class<?>[] {source}, duration);
            check(Math.abs(Double.parseDouble(text) - 4) < .00001,
                "Duration in seconds must apply factor1/60 and offset2 before displaying minutes, got " + text);
            state.clear();
            check(call(values, snapshot, "readText", new Class<?>[] {source}, duration) == null,
                "Unknown trip duration stays unknown after conversion");
            Object radar = call(layout, null, "create", new Class<?>[] {String.class}, "radar");
            Class<?> radarItem = radar.getClass();
            String[] sensors = {"frontLeft", "frontCenter", "frontRight", "rearLeft", "rearCenter", "rearRight"};
            check(Double.isNaN((Double)call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar)),
                "Radar fallback stays unknown without sensor sources or readings");
            for(String sensor:sensors)state.put(sensor,-1d);
            check(Double.isNaN((Double)call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar)),
                "Unavailable -1 radar sentinels never trigger fallback");
            for(String sensor:sensors)state.put(sensor,0d);
            check(call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar).equals(0d),
                "All six received zeros leave radar fallback inactive");
            for(String sensor:sensors){
                state.put(sensor,3d);
                check(call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar).equals(3d),
                    "Each radar sensor independently activates fallback: "+sensor);
                state.put(sensor,0d);
            }
            Map radarInputs=(Map)field(radar,"inputs");
            set(radar,"trigger","nonzero");
            Object primaryRadar=sourceConstructor.newInstance("radarPrimary");set(radar,"source",primaryRadar);
            state.put("radarPrimary",0d);state.put("rearLeft",3d);
            check(call(values,snapshot,"read",new Class<?>[]{radarItem},radar).equals(3d),
                "Radar nonzero trigger must follow any active sensor, not the zero primary source");
            state.put("rearLeft",0d);
            check(call(values,snapshot,"read",new Class<?>[]{radarItem},radar).equals(0d),
                "Radar nonzero trigger clears when all sensors return to zero");
            Object customRadar=sourceConstructor.newInstance("local.customRadar");set(customRadar,"factor",2d);
            radarInputs.put("rearRight",customRadar);state.put("customRadar",2d);
            check(call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar).equals(4d),
                "Radar fallback uses configured source and conversion, not the default sensor key");
            state.put("customRadar",Double.NaN);
            check(call(values,snapshot,"radarActivity",new Class<?>[]{radarItem},radar).equals(0d),
                "An unavailable custom sensor does not invent activity");
            state.clear();
            Object panel = call(layout, null, "create", new Class<?>[] {String.class}, "portableValues");
            set(panel, "priority", 87);
            Map inputs = (Map) field(panel, "inputs");
            inputs.put("value1", duration);
            String encoded =
                (String) call(config, null, "encode", new Class<?>[] {List.class}, Collections.singletonList(panel));
            List<?> decoded =
                (List<?>) call(config, null, "decode", new Class<?>[] {String.class, boolean.class}, encoded, true);
            Object restored = decoded.get(0), restoredSource = ((Map) field(restored, "inputs")).get("value1");
            check(field(restored, "priority").equals(87), "Per-instance priority survives persistence");
            check(field(restoredSource, "unit").equals("min")
                    && field(restoredSource, "label").equals("Durée personnalisée"),
                "Per-field unit and alias survive persistence");
            check(Math.abs(((Number) field(restoredSource, "factor")).doubleValue() - 1d / 60) < 1e-10,
                "Conversion survives persistence");
            JSONObject backup = new JSONObject()
                                    .put("format", "CANorama.dashboard")
                                    .put("version", 1)
                                    .put("columns", 8)
                                    .put("rows", 5)
                                    .put("widgets", new JSONArray())
                                    .put("overlays", new JSONArray(encoded));
            Class<?> backupClass = loader.loadClass("com.fensoft.c4.DashboardBackup");
            Object document = call(backupClass, null, "parse", new Class<?>[] {String.class}, backup.toString());
            Object imported = ((List<?>) field(document, "overlays")).get(0);
            check(field(imported, "priority").equals(87)
                    && field(((Map) field(imported, "inputs")).get("value1"), "unit").equals("min"),
                "Strict backup import preserves generic overlay fields");
            backup.getJSONArray("overlays").getJSONObject(0).put("priority", 101);
            boolean rejected = false;
            try {
                call(backupClass, null, "parse", new Class<?>[] {String.class}, backup.toString());
            } catch (InvocationTargetException expected) {
                rejected = expected.getCause() instanceof IllegalArgumentException;
            }
            check(rejected, "Strict backup import rejects invalid priority before writing data");
            Class<?> conditions = loader.loadClass("com.fensoft.c4.OverlayConditions"),
                     reader = loader.loadClass("com.fensoft.c4.OverlayConditions$Reader");
            JSONObject gateSource = new JSONObject().put("key", "speed");
            JSONObject leaf =
                new JSONObject().put("source", gateSource).put("op", "in").put("values", new JSONArray().put(0).put(2));
            Object unknown =
                       Proxy.newProxyInstance(loader, new Class<?>[] {reader}, (proxy, method, argv) -> Double.NaN),
                   zero = Proxy.newProxyInstance(loader, new Class<?>[] {reader}, (proxy, method, argv) -> 0d);
            check(!(Boolean) call(
                      conditions, null, "matches", new Class<?>[] {String.class, reader}, leaf.toString(), unknown),
                "Unknown is never the zero member of a condition");
            check((Boolean) call(
                      conditions, null, "matches", new Class<?>[] {String.class, reader}, leaf.toString(), zero),
                "Received zero is a valid condition member");
            JSONObject any = new JSONObject().put("any",
                new JSONArray().put(leaf).put(new JSONObject()
                                                  .put("source", new JSONObject().put("key", "rpm"))
                                                  .put("op", "eq")
                                                  .put("values", new JSONArray().put(1))));
            Object mixed = Proxy.newProxyInstance(loader, new Class<?>[] {reader},
                (proxy, method, argv) -> field(argv[0], "key").equals("speed") ? 0d : Double.NaN);
            check((Boolean) call(
                      conditions, null, "matches", new Class<?>[] {String.class, reader}, any.toString(), mixed),
                "Known active alert survives an unknown sibling");
            JSONObject all = new JSONObject().put("all", any.getJSONArray("any"));
            check(!(Boolean) call(
                      conditions, null, "matches", new Class<?>[] {String.class, reader}, all.toString(), mixed),
                "Compound radar gate needs all sources");
            gateSource.put("factor", "bad");
            boolean invalidGate = false;
            try {
                call(conditions, null, "validate", new Class<?>[] {String.class}, leaf.toString());
            } catch (InvocationTargetException expected) {
                invalidGate = true;
            }
            check(invalidGate, "Invalid condition source is rejected, not silently normalized");
            Class<?> models = loader.loadClass("com.fensoft.c4.C4DashboardProfiles");
            Object model = call(models, null, "load", new Class<?>[] {Context.class}, getTargetContext());
            Object temperature = null;
            for (String section : new String[] {"widgets", "overlays"})
                for (Object widget : (List<?>) field(model, section)) {
                    List<Object> candidates = new ArrayList<>(((Map<?, ?>) field(widget, "inputs")).values());
                    candidates.add(field(widget, "source"));
                    for (Object candidate : candidates)
                        if (field(candidate, "signal").equals("483:FRONT_LEFT_TEMPERATURE_SETPOINT")
                            && !field(candidate, "recipe").equals(""))
                            temperature = candidate;
                }
            check(temperature != null, "Model exposes a default climate source");
            set(temperature, "factor", 1.8d);
            set(temperature, "offset", 32d);
            set(temperature, "unit", "Fahrenheit");
            set(snapshot, "fingerprint", field(temperature, "dbc"));
            Map<String, String> received = new HashMap<>();
            received.put("Confort;483:FRONT_LEFT_TEMPERATURE_SETPOINT", "12");
            received.put("Confort;483:CENTER_TEMPERATURE_SETPOINT", "4");
            received.put("Confort;483:FRONT_LEFT_MIN", "0");
            received.put("Confort;483:FRONT_LEFT_MAX", "0");
            set(snapshot, "signals", received);
            String converted = (String) call(values, snapshot, "readText", new Class<?>[] {source}, temperature);
            check(Math.abs(Double.parseDouble(converted) - 72.5) < .00001,
                "Actual climate pipeline applies editable conversion to decoded half-degrees: " + converted);
            received.put("Confort;483:FRONT_LEFT_MIN", "1");
            check(call(values, snapshot, "readText", new Class<?>[] {source}, temperature).equals("LO"),
                "LO remains text instead of being converted to an invented temperature");
            Object local = sourceConstructor.newInstance("local.tripDistance");
            state.put("tripDistance", 7d);
            set(local, "factor", 2d);
            set(local, "offset", 3d);
            check(call(values, snapshot, "read", new Class<?>[] {source}, local).equals(17d),
                "Local numeric conditions share converted source semantics");
            Object enumWidget = call(layout, null, "create", new Class<?>[] {String.class}, "digital"),
                   enumSource = field(enumWidget, "source");
            set(enumSource, "key", "dbc");
            set(enumSource, "dbc", field(temperature, "dbc"));
            set(enumSource, "signal", "100:GEAR");
            set(enumSource, "recipe", "{\"op\":\"map\",\"value\":{\"op\":\"raw\"},\"values\":{\"1\":\"D\"}}");
            received.put("Confort;100:GEAR", "1");
            check(call(values, snapshot, "readText", new Class<?>[] {source}, enumSource).equals("D")
                    && (Boolean) call(
                        values, snapshot, "available", new Class<?>[] {enumWidget.getClass()}, enumWidget),
                "Native visual instruments accept decoded text as a known state, not a missing number");
            result.putString("stream",
                "PASS portable runtime local/climate conversions, unknowns, conditions, aliases, units and priority "
                + "serialization, six-sensor radar activity fallback");
            finish(-1, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL portable runtime: " + failure);
            finish(0, result);
        }
    }
}
