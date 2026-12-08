package com.fensoft.c4;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Audits the complete offline model and evaluates recipes against exact DBC-decoded values. */
public final class VehicleDashboardModelTest {
    static final String HASH = "8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf";
    static final Yaml YAML = new Yaml(new SafeConstructor(new LoaderOptions()));
    static Map<String, Object> model;
    static DbcCatalogue dbc;
    static Map<String, String> signals = new HashMap<>();
    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return (Map<String, Object>) o;
    }
    @SuppressWarnings("unchecked")
    static List<Object> list(Object o) {
        return (List<Object>) o;
    }
    static void check(boolean b, String why) {
        if (!b)
            throw new AssertionError(why);
    }
    static String read(Path p) throws Exception {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }
    static Set<String> refs(Object o) {
        Set<String> result = new HashSet<>();
        walk(o, result);
        return result;
    }
    static void walk(Object o, Set<String> out) {
        if (o instanceof Map) {
            Map<String, Object> m = map(o);
            for (String k : new String[] {"signal", "guardSignal"})
                if (m.containsKey(k) && !m.get(k).toString().isEmpty()) {
                    String s = m.get(k).toString();
                    check(dbc.signalInfo(s) != null, "Real canonical signal: " + s);
                    out.add(s);
                }
            if (m.containsKey("key") && m.get("key").equals("dbc")) {
                check(HASH.equals(m.get("dbc")), "Exact fingerprint");
                check(Boolean.TRUE.equals(m.get("bounded")), "Bounded source");
            }
            for (Map.Entry<String, Object> e : m.entrySet())
                if (e.getKey().equals("recipe")) {
                    VehicleModelSources.validate(e.getValue().toString());
                    walk(YAML.load(e.getValue().toString()), out);
                } else if (e.getKey().equals("condition"))
                    walk(YAML.load(e.getValue().toString()), out);
                else
                    walk(e.getValue(), out);
        } else if (o instanceof List)
            for (Object v : list(o)) walk(v, out);
    }
    static Map<String, Object> source(String signal) {
        Map<String, Object> fallback = null;
        for (String section : Arrays.asList("widgets", "overlays"))
            for (Object item : list(model.get(section))) {
                Map<String, Object> fields = new HashMap<>(map(map(item).get("inputs")));
                fields.remove("trigger");
                List<Object> all = new ArrayList<>(fields.values());
                all.add(map(item).get("source"));
                for (Object value : all) {
                    Map<String, Object> s = map(value);
                    if (signal.equals(s.get("signal"))) {
                        if (s.containsKey("recipe"))
                            return s;
                        fallback = s;
                    }
                }
            }
        if (fallback != null)
            return fallback;
        throw new AssertionError("Missing display " + signal);
    }
    static void set(String key, double value) {
        String frame = dbc.encodeSignal(key, value, null);
        boolean found = false;
        for (DbcCatalogue.DecodedSignal s : dbc.decode("Confort", frame))
            if (s.info.key.equals(key)) {
                signals.put("Confort;" + key, s.exactValue);
                found = true;
                check(Math.abs(s.value - value) < .00001, "DBC round trip " + key);
            }
        check(found, "Decoded " + key);
    }
    static String shown(String key) {
        Map<String, Object> s = source(key);
        String raw = signals.get("Confort;" + key);
        if (raw == null)
            return null;
        double n = Double.parseDouble(raw);
        if (n < ((Number) s.get("min")).doubleValue() || n > ((Number) s.get("max")).doubleValue())
            return null;
        if (s.containsKey("guardSignal")
            && !Objects.equals(signals.get("Confort;" + s.get("guardSignal")), String.valueOf(s.get("guardValue"))))
            return null;
        String recipe = (String) s.get("recipe");
        if (recipe != null)
            return VehicleModelSources.text(recipe, n, signals, "Confort");
        String composite = compositeText(key);
        return composite == null ? raw : composite;
    }
    static String compositeText(String signal) {
        for (Object object : list(model.get("widgets"))) {
            Map<String, Object> widget = map(object);
            if (!widget.get("renderer").equals("vehicle_panel"))
                continue;
            Map<String, Object> inputs = map(widget.get("inputs"));
            String match = null;
            for (Map.Entry<String, Object> entry : inputs.entrySet())
                if (signal.equals(map(entry.getValue()).get("signal")))
                    match = entry.getKey();
            if (match == null)
                continue;
            DashboardLayout.Item item = DashboardLayout.create(widget.get("type").toString());
            item.inputs.clear();
            for (Map.Entry<String, Object> entry : inputs.entrySet()) {
                Map<String, Object> encoded = map(entry.getValue());
                DashboardLayout.Source s = new DashboardLayout.Source("dbc");
                s.dbc = encoded.get("dbc").toString();
                s.bus = encoded.get("bus").toString();
                s.signal = encoded.get("signal").toString();
                s.factor = ((Number) encoded.get("factor")).doubleValue();
                s.offset = ((Number) encoded.get("offset")).doubleValue();
                s.min = ((Number) encoded.get("min")).doubleValue();
                s.max = ((Number) encoded.get("max")).doubleValue();
                s.bounded = true;
                item.inputs.put(entry.getKey(), s);
            }
            return C4Widgets.read(item, s -> s.read(Collections.emptyMap(), signals, HASH)).text(match);
        }
        return null;
    }
    static void expect(String key, String text) {
        check(Objects.equals(shown(key), text), key + " expected " + text + ", got " + shown(key));
    }
    static double numericSource(Map<String, Object> s, Map<String, String> values) {
        String text = values.get("Confort;" + s.get("signal"));
        if (text == null)
            return Double.NaN;
        double n = Double.parseDouble(text);
        if (n < ((Number) s.get("min")).doubleValue() || n > ((Number) s.get("max")).doubleValue())
            return Double.NaN;
        if (s.containsKey("guardSignal")
            && !Objects.equals(values.get("Confort;" + s.get("guardSignal")), s.get("guardValue").toString()))
            return Double.NaN;
        if (s.containsKey("recipe"))
            n = VehicleModelSources.number(s.get("recipe").toString(), n, values, "Confort");
        return n * ((Number) s.get("factor")).doubleValue() + ((Number) s.get("offset")).doubleValue();
    }
    static boolean condition(Map<String, Object> c, Map<String, String> values) {
        if (c.containsKey("any")) {
            for (Object v : list(c.get("any")))
                if (condition(map(v), values))
                    return true;
            return false;
        }
        if (c.containsKey("all")) {
            for (Object v : list(c.get("all")))
                if (!condition(map(v), values))
                    return false;
            return true;
        }
        double n = numericSource(map(c.get("source")), values);
        if (!Double.isFinite(n))
            return false;
        String op = c.get("op").toString();
        if (op.equals("known"))
            return true;
        for (Object v : list(c.get("values")))
            if (n == ((Number) v).doubleValue())
                return true;
        return false;
    }
    static Map<String, Object> overlay(String id) {
        for (Object v : list(model.get("overlays")))
            if (map(v).get("id").equals("vehicle-" + id.toLowerCase(Locale.ROOT)))
                return map(v);
        throw new AssertionError(id);
    }
    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]);
        dbc = new DbcCatalogue(read(Paths.get(args[1])));
        check(HASH.equals(dbc.fingerprint), "Audited canonical DBC");
        model = map(YAML.load(read(root.resolve("android/app/assets/dashboard-presets/vehicle-dashboard.json"))));
        check(list(model.get("pages")).size() == 38, "38 pages");
        check(list(model.get("overlays")).size() == 24, "24 individually selectable overlays");
        refs(model);
        Set<String> renderers = new HashSet<>();
        int instruments = 0;
        for (Object o : list(model.get("widgets"))) {
            Map<String, Object> widget = map(o);
            renderers.add(widget.get("renderer").toString());
            if (!widget.get("renderer").equals("portable_panel"))
                instruments++;
        }
        check(renderers.containsAll(Arrays.asList("dial", "arc", "bar", "history", "led", "digital")),
            "Vehicle model uses actual visual instruments rather than text lists");
        check(instruments > 60, "Most model measurements are independent configurable visual widgets");
        for (Object o : list(model.get("widgets"))) {
            Map<String, Object> widget = map(o);
            if (widget.get("renderer").equals("led")) {
                Map<String, Object> s = map(widget.get("source"));
                check(((Number) s.get("min")).doubleValue() >= 0 && ((Number) s.get("max")).doubleValue() <= 1,
                    "Boolean lamp keeps invalid/reserved physical codes unavailable: " + s.get("signal"));
            }
        }
        Set<String> ids = new HashSet<>();
        for (Object o : list(model.get("widgets"))) {
            Map<String, Object> i = map(o);
            check(ids.add(i.get("id").toString()), "Unique item ID");
            int x = ((Number) i.get("x")).intValue(), y = ((Number) i.get("y")).intValue(),
                w = ((Number) i.get("w")).intValue(), h = ((Number) i.get("h")).intValue();
            check(x >= 0 && y >= 0 && x + w <= 8 && y + h <= 5, "Page bounds");
            for (Object p : list(model.get("widgets"))) {
                Map<String, Object> other = map(p);
                if (i == other || !i.get("page").equals(other.get("page")))
                    continue;
                int ox = ((Number) other.get("x")).intValue(), oy = ((Number) other.get("y")).intValue(),
                    ow = ((Number) other.get("w")).intValue(), oh = ((Number) other.get("h")).intValue();
                check(x >= ox + ow || ox >= x + w || y >= oy + oh || oy >= y + h, "No overlap");
            }
        }
        Map<String, Object> definition =
            map(YAML.load(read(root.resolve("android/scripts/vehicle-model-definition.json"))));
        check(HASH.equals(definition.get("dbcFingerprint")), "Versioned definition matches canonical DBC");
        List<Object> sections = new ArrayList<>(list(definition.get("pages")));
        sections.addAll(list(definition.get("overlays")));
        int checked = 0;
        for (Object section : sections) {
            Map<String, Object> spec = map(section);
            String code = spec.get("code").toString(), id = "vehicle-" + code.toLowerCase(Locale.ROOT);
            Set<String> present = new HashSet<>();
            if (code.startsWith("P")) {
                for (Object o : list(model.get("widgets")))
                    if (id.equals(map(o).get("page")))
                        present.addAll(refs(o));
            } else
                for (Object o : list(model.get("overlays")))
                    if (id.equals(map(o).get("id")))
                        present.addAll(refs(o));
            for (Object binding : list(spec.get("fields"))) {
                check(present.contains(binding.toString()), "Specified binding " + code + " " + binding);
                checked++;
            }
        }
        check(checked == 391, "Complete versioned binding inventory");
        // Coherent climate: actual 483 fields, min/max validity, nonlinear offsets, LO/HI.
        set("483:FRONT_LEFT_TEMPERATURE_SETPOINT", 11);
        set("483:CENTER_TEMPERATURE_SETPOINT", 3);
        set("483:FRONT_LEFT_MIN", 0);
        set("483:FRONT_LEFT_MAX", 0);
        expect("483:FRONT_LEFT_TEMPERATURE_SETPOINT", "21");
        set("483:FRONT_LEFT_TEMPERATURE_SETPOINT", 6);
        expect("483:FRONT_LEFT_TEMPERATURE_SETPOINT", "18.5");
        set("483:FRONT_LEFT_MIN", 1);
        expect("483:FRONT_LEFT_TEMPERATURE_SETPOINT", "LO");
        set("483:FRONT_LEFT_MAX", 1);
        expect("483:FRONT_LEFT_TEMPERATURE_SETPOINT", null);
        signals.remove("Confort;483:FRONT_LEFT_MIN");
        expect("483:FRONT_LEFT_TEMPERATURE_SETPOINT", null);
        set("483:AIR_SPEED_LEVEL", 0);
        expect("483:AIR_SPEED_LEVEL", "Vitesse 1");
        set("483:AIR_SPEED_LEVEL", 15);
        expect("483:AIR_SPEED_LEVEL", "Arrêt");
        set("483:AIR_SPEED_LEVEL", 8);
        expect("483:AIR_SPEED_LEVEL", null);
        set("483:COMPRESSOR_STATUS", 0);
        expect("483:COMPRESSOR_STATUS", "Marche");
        set("483:FRONT_LEFT_MIN", 0);
        set("483:FRONT_LEFT_MAX", 0);
        set("483:FRONT_LEFT_TEMPERATURE_SETPOINT", 14);
        Object climateResult = VehicleModelSources.result(
            source("483:FRONT_LEFT_TEMPERATURE_SETPOINT").get("recipe").toString(), 14, signals, "Confort");
        check(climateResult instanceof Number && ((Number) climateResult).doubleValue() == 22.5,
            "Climate branch remains numeric 22.5 for editable source factor/offset");
        check("°C".equals(source("483:FRONT_LEFT_TEMPERATURE_SETPOINT").get("unit")),
            "Default climate unit is independently editable");
        set("483:FRONT_LEFT_MIN", 1);
        check("LO".equals(VehicleModelSources.result(
                  source("483:FRONT_LEFT_TEMPERATURE_SETPOINT").get("recipe").toString(), 14, signals, "Confort")),
            "LO remains text");
        // All documented navigation boundaries; units are mandatory.
        set("361:NAVIGATION_STATUS", 1);
        set("535:DISTANCE_UNIT", 0);
        set("361:DISTANCE_TO_DESTINATION", 10000);
        expect("361:DISTANCE_TO_DESTINATION", "10 m");
        set("361:DISTANCE_TO_DESTINATION", 10025);
        expect("361:DISTANCE_TO_DESTINATION", "2,8 km");
        set("361:DISTANCE_TO_DESTINATION", 10026);
        expect("361:DISTANCE_TO_DESTINATION", null);
        int[] codes = {0, 10, 11, 18, 19, 20, 24, 29, 30, 34, 35, 4095, 8190, 8191};
        String[] distances = {"0 m", "100 m", "150 m", "800 m", "1,0 km", "1,2 km", "2,0 km", "3,0 km", "4,0 km",
            "8,0 km", "9,0 km", "4069,0 km", "8164,0 km", null};
        for (int n = 0; n < codes.length; n++) {
            set("361:DISTANCE_TO_NEXT_MANEUVER", codes[n]);
            expect("361:DISTANCE_TO_NEXT_MANEUVER", distances[n]);
        }
        int[] shortDestination = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 150, 200, 250, 300, 350, 400, 600, 800};
        for (int n = 0; n < shortDestination.length; n++) {
            set("361:DISTANCE_TO_DESTINATION", 10000 + n);
            expect("361:DISTANCE_TO_DESTINATION", shortDestination[n] + " m");
        }
        double[] longDestination = {1.2, 1.4, 1.6, 1.8, 2.2, 2.4, 2.6, 2.8};
        for (int n = 0; n < longDestination.length; n++) {
            set("361:DISTANCE_TO_DESTINATION", 10018 + n);
            expect("361:DISTANCE_TO_DESTINATION", String.format(Locale.FRANCE, "%.1f km", longDestination[n]));
        }
        int[] shortNext = {0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 150, 200, 250, 300, 350, 400, 600, 800};
        for (int n = 0; n < shortNext.length; n++) {
            set("361:DISTANCE_TO_NEXT_MANEUVER", n);
            expect("361:DISTANCE_TO_NEXT_MANEUVER", shortNext[n] + " m");
        }
        double[] longNext = {1, 1.2, 1.4, 1.6, 1.8, 2, 2.2, 2.4, 2.6, 2.8, 3, 4, 5, 6, 7, 8};
        for (int n = 0; n < longNext.length; n++) {
            set("361:DISTANCE_TO_NEXT_MANEUVER", 19 + n);
            expect("361:DISTANCE_TO_NEXT_MANEUVER", String.format(Locale.FRANCE, "%.1f km", longNext[n]));
        }
        set("535:DISTANCE_UNIT", 1);
        set("361:DISTANCE_TO_NEXT_MANEUVER", 11);
        expect("361:DISTANCE_TO_NEXT_MANEUVER", "150 yd");
        set("361:NAVIGATION_STATUS", 0);
        expect("361:DISTANCE_TO_NEXT_MANEUVER", null);
        set("361:NAVIGATION_STATUS", 1);
        signals.remove("Confort;535:DISTANCE_UNIT");
        set("361:DISTANCE_TO_NEXT_MANEUVER", 11);
        expect("361:DISTANCE_TO_NEXT_MANEUVER", null);
        set("935:DISTANCE", 1000);
        expect("935:DISTANCE", null);
        set("935:DISTANCE_SYMBOL", 1);
        expect("935:DISTANCE", "-1000");
        set("481:GENERAL_TPMS_STATUS", 7);
        expect("481:GENERAL_TPMS_STATUS", "OK");
        set("481:FRONT_LEFT_WHEEL_STATUS", 8);
        set("929:FRONT_LEFT_TYRE_PRESSURE", 2.2);
        expect("929:FRONT_LEFT_TYRE_PRESSURE", null);
        set("481:FRONT_LEFT_WHEEL_STATUS", 16);
        expect("929:FRONT_LEFT_TYRE_PRESSURE", "2.2");
        set("225:FRONT_LEFT_STATUS", 0);
        expect("225:FRONT_LEFT_STATUS", null);
        set("225:AAS_DISPLAY_REQUEST", 1);
        set("225:FRONT_STATUS", 4);
        expect("225:FRONT_LEFT_STATUS", "7");
        set("225:FRONT_STATUS", 1);
        expect("225:FRONT_LEFT_STATUS", null);
        set("268:VEHICLE_LOCK_STATE", 0);
        expect("268:VEHICLE_LOCK_STATE", null);
        set("268:VEHICLE_LOCK_STATE", 3);
        expect("268:VEHICLE_LOCK_STATE", "Déverrouillé");
        set("737:AUTOMATIC_WIPING_STATUS", 2);
        expect("737:AUTOMATIC_WIPING_STATUS", null);
        // Packed station text remains exact above double's integer precision; no raw 64-bit display.
        for (DbcCatalogue.DecodedSignal s : dbc.decode("Confort", "0x2A5 · 8 · 46 52 41 4E 43 45 20 20"))
            if (s.info.key.equals("677:NAME"))
                signals.put("Confort;677:NAME", s.exactValue);
        expect("677:NAME", "FRANCE");
        for (DbcCatalogue.DecodedSignal s : dbc.decode("Confort", "0x2A5 · 8 · 54 45 53 54 31 32 33 34"))
            if (s.info.key.equals("677:NAME")) {
                signals.put("Confort;677:NAME", s.exactValue);
                check(!java.math.BigDecimal.valueOf(s.value).toBigInteger().equals(
                          new java.math.BigInteger(s.exactValue)),
                    "TEST1234 must exceed exact double precision");
            }
        expect("677:NAME", "TEST1234");
        Map<String, Object> stationRecipe = map(YAML.load(source("677:NAME").get("recipe").toString()));
        check("input".equals(map(stationRecipe.get("value")).get("op")),
            "Packed text consumes exact original signal string, never rounded raw double");
        set("421:VOLUME", 15);
        Map<String, Object> volume = source("421:VOLUME");
        check(Math.abs(15 * ((Number) volume.get("factor")).doubleValue() - 50) < 1e-8, "Volume midpoint 50 percent");
        set("296:GEAR_POSITION_TO_DISPLAY", 10);
        expect("296:GEAR_POSITION_TO_DISPLAY", null);
        set("296:GEAR_POSITION_TO_DISPLAY", 11);
        expect("296:GEAR_POSITION_TO_DISPLAY", "Aucun rapport");
        set("720:REAR_LEFT_TEMP_SETPOINT", 11);
        expect("720:REAR_LEFT_TEMP_SETPOINT", null);
        set("720:REAR_LEFT_TEMP_SETPOINT", 22);
        expect("720:REAR_LEFT_TEMP_SETPOINT", "HI");
        String signature = "{\"op\":\"signature\",\"args\":[{\"op\":\"input\",\"signal\":\"357:MUTE\"}]}";
        check(Double.isNaN(VehicleModelSources.number(signature, 0, Collections.emptyMap(), "Confort")),
            "No signature for absent data");
        set("357:MUTE", 0);
        double a = VehicleModelSources.number(signature, 0, signals, "Confort");
        set("357:MUTE", 1);
        double b = VehicleModelSources.number(signature, 0, signals, "Confort");
        check(Double.isFinite(a) && Double.isFinite(b) && a != b, "Signature changes only when values change");
        String vector = "{\"op\":\"signature\",\"args\":[{\"op\":\"input\",\"signal\":\"357:MUTE\"},{\"op\":\"input\","
                        + "\"signal\":\"421:VOLUME\"}]}";
        Map<String, String> partial = new HashMap<>();
        partial.put("Confort;421:VOLUME", "0.0");
        Map<String, String> fields = VehicleModelSources.changeValues(vector, Double.NaN, partial, "Confort");
        check(fields.size() == 2 && fields.get("0") == null && "0".equals(fields.get("1")),
            "Change vectors preserve missing markers and canonical fresh zero independently");
        partial.put("Confort;357:MUTE", "1");
        check("1".equals(VehicleModelSources.changeValues(vector, Double.NaN, partial, "Confort").get("0")),
            "Recovered fields remain independently identifiable");
        String[][] active = {{"O01", "544:FRONT_LEFT_DOOR_STATUS"}, {"O09", "360:COOLANT_TEMPERATURE_ALERT"},
            {"O07", "481:FRONT_LEFT_WHEEL_STATUS"}, {"O16", "935:ICON_STATUS_2"}};
        for (String[] sample : active) {
            Map<String, Object> c = map(YAML.load(overlay(sample[0]).get("condition").toString()));
            Map<String, String> received = Collections.singletonMap("Confort;" + sample[1], "1");
            check(condition(c, received),
                "Raw active flag triggers " + sample[0] + " even though display maps to human text");
        }
        Map<String, Object> tpms = map(YAML.load(overlay("O07").get("condition").toString()));
        check(!condition(tpms, Collections.singletonMap("Confort;481:GENERAL_TPMS_STATUS", "7")),
            "Normal TPMS7 does not trigger alert");
        // Raw bus values can exceed a signal's declared valid range; they must never scale into UI values.
        for (DbcCatalogue.DecodedSignal s : dbc.decode("Confort", "0x1A5 · 1 · 1F"))
            if (s.info.key.equals("421:VOLUME"))
                signals.put("Confort;421:VOLUME", s.exactValue);
        expect("421:VOLUME", null);
        check(Double.isNaN(numericSource(source("421:VOLUME"), signals)), "Volume31 is unavailable, not103.3percent");
        String volumeSignature = map(map(overlay("O05").get("inputs")).get("trigger")).get("recipe").toString();
        check(VehicleModelSources.changeValues(volumeSignature, 31, signals, "Confort").get("0") == null,
            "Volume31 is absent from change signature too");
        for (String key : new String[] {"663:SPEED_DISPLAYED_ON_HUD", "869:TRACKS", "418:TRACKS", "933:TRACK_NUMBER",
                 "482:TRACK_NUMBER", "933:DURATION_MINUTES", "933:ELAPSED_MINUTES", "482:ELAPSED_MINUTES"}) {
            set(key, 255);
            expect(key, null);
        }
        for (String key : new String[] {"933:ELAPSED_SECONDS", "482:ELAPSED_SECONDS"}) {
            set(key, 127);
            expect(key, null);
        }
        for (String key : new String[] {"246:COOLANT_TEMPERATURE", "353:ENGINE_OIL_TEMPERATURE"}) {
            signals.put("Confort;" + key, "215");
            expect(key, null);
        }
        // Equalizer VAL codes54/63/72 are raw; the DBC offset-63 already produces physical-9/0/+9.
        for (String key : new String[] {"485:BASS_VALUE", "485:TREBLE_VALUE"})
            for (int raw : new int[] {53, 54, 63, 72, 73}) {
                String physical = null;
                String frame = key.endsWith("BASS_VALUE")
                    ? String.format(Locale.ROOT, "0x1E5 · 7 · 00 00 %02X 00 00 00 00", raw)
                    : String.format(Locale.ROOT, "0x1E5 · 7 · 00 00 00 00 %02X 00 00", raw);
                for (DbcCatalogue.DecodedSignal s : dbc.decode("Confort", frame))
                    if (s.info.key.equals(key)) {
                        physical = s.exactValue;
                        signals.put("Confort;" + key, physical);
                    }
                check(Objects.equals(physical, Integer.toString(raw - 63)),
                    "Real DBC equalizer offset " + key + " raw=" + raw + ", got=" + physical);
                expect(key, raw < 54 || raw > 72 ? null : Integer.toString(raw - 63));
            }
        for (String bad : new String[] {"{\"op\":\"exec\"}", "{\"op\":\"raw\",}",
                 "{\"op\":\"input\",\"signal\":\"fake\"}", "{\"op\":\"raw\"} trailing"}) {
            try {
                VehicleModelSources.validate(bad);
                throw new AssertionError("Accepted malformed recipe");
            } catch (IllegalArgumentException expected) {
            }
        }
        System.out.println("PASS 38 pages / 24 overlays; " + checked
            + (" exact specification bindings, valid placement, climate/nav/TPMS/radar/maintenance recipes and strict "
               + "JSON"));
    }
}
