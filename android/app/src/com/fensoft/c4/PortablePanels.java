package com.fensoft.c4;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Vehicle-independent multi-input models. Readers supply already converted physical values. */
final class PortablePanels {
    interface Reader {
        String read(DashboardLayout.Source source);
        default int precision(DashboardLayout.Source source, int fallback) {
            return fallback;
        }
    }
    private static final String UNKNOWN = "—";
    private static final String[][] MODELS = {
        {"portableOpenings", "frontLeft", "frontRight", "rearLeft", "rearRight", "trunk", "bonnet", "fuelCap"},
        {"portableSeatbelts", "frontLeft", "frontRight", "rearLeft", "rearCenter", "rearRight"},
        {"portableClimate", "leftTemp", "rightTemp", "fanLevel", "compressorOn", "recirculation"},
        {"portableValues", "value1", "value2", "value3", "value4", "value5", "value6"},
        {"portableAlerts", "alert1", "alert2", "alert3", "alert4"},
        {"portableTrip", "distance", "duration", "averageFuel", "averageSpeed", "range"},
        {"portableMedia", "title", "artist", "album", "state"}, {"portableCall", "contact", "number", "state"},
        {"portableNavigation", "instruction", "distance", "eta"},
        {"portableTyres", "frontLeft", "frontRight", "rearLeft", "rearRight"},
        {"portableConnection", "connected", "status", "quality"}};
    static boolean isPanel(String type) {
        for (String[] model : MODELS)
            if (model[0].equals(type))
                return true;
        return false;
    }
    static String[] keys(String type) {
        for (String[] model : MODELS)
            if (model[0].equals(type)) {
                String[] result = new String[model.length - 1];
                System.arraycopy(model, 1, result, 0, result.length);
                return result;
            }
        return new String[0];
    }
    static String label(String type, String key) {
        switch (key) {
            case "frontLeft":
                return "Avant gauche";
            case "frontRight":
                return "Avant droit";
            case "rearLeft":
                return "Arrière gauche";
            case "rearRight":
                return "Arrière droit";
            case "trunk":
                return "Coffre";
            case "bonnet":
                return "Capot";
            case "fuelCap":
                return "Trappe carburant";
            case "rearCenter":
                return "Arrière centre";
            case "leftTemp":
                return "Température gauche";
            case "rightTemp":
                return "Température droite";
            case "fanLevel":
                return "Ventilation";
            case "compressorOn":
                return "Climatisation";
            case "recirculation":
                return "Recyclage";
            case "distance":
                return "Distance";
            case "duration":
                return "Durée";
            case "averageFuel":
                return "Consommation moyenne";
            case "averageSpeed":
                return "Vitesse moyenne";
            case "range":
                return "Autonomie";
            case "title":
                return "Titre";
            case "artist":
                return "Artiste";
            case "album":
                return "Album";
            case "state":
                return "État";
            case "contact":
                return "Contact téléphonique";
            case "number":
                return "Numéro";
            case "instruction":
                return "Instruction";
            case "eta":
                return "Arrivée";
            case "connected":
                return "Connexion";
            case "status":
                return "Statut";
            case "quality":
                return "Qualité";
            default:
                if (key.startsWith("value"))
                    return "Valeur " + key.substring(5);
                if (key.startsWith("alert"))
                    return "Alerte " + key.substring(5);
                return key;
        }
    }
    static String unit(String type, String key) {
        if (type.equals("portableTyres"))
            return "bar";
        if (key.equals("leftTemp") || key.equals("rightTemp"))
            return "°C";
        if (key.equals("fanLevel") || key.equals("quality"))
            return "%";
        if (key.equals("distance"))
            return type.equals("portableNavigation") ? "m" : "km";
        if (key.equals("range"))
            return "km";
        if (key.equals("duration"))
            return "s";
        if (key.equals("averageFuel"))
            return "L/100 km";
        if (key.equals("averageSpeed"))
            return "km/h";
        return "";
    }
    static String description(String type, String key) {
        if (binary(type, key))
            return label(type, key) + " · 0 = inactif / fermé, 1 = actif / ouvert, autre = inconnu";
        String unit = unit(type, key);
        return label(type, key)
            + (textual(type, key)    ? " · texte libre"
                    : unit.isEmpty() ? " · valeur numérique"
                                     : " · valeur physique en " + unit);
    }
    static void configure(DashboardLayout.Item item) {
        if (!isPanel(item.type))
            return;
        item.renderer = "portable_panel";
        if (item.type.equals("portableSeatbelts") && item.onText.equals("Actif") && item.offText.equals("Inactif")) {
            item.onText = "Ouverte";
            item.offText = "Bouclée";
        }
        if (item.source == null)
            item.source = new DashboardLayout.Source("");
        for (String key : keys(item.type))
            if (!item.inputs.containsKey(key))
                item.inputs.put(key, new DashboardLayout.Source(""));
    }
    private static boolean binary(String type, String key) {
        return type.equals("portableOpenings") || type.equals("portableSeatbelts") || type.equals("portableAlerts")
            || key.equals("compressorOn") || key.equals("recirculation") || key.equals("connected");
    }
    private static boolean textual(String type, String key) {
        return type.equals("portableMedia") || type.equals("portableCall")
            || (type.equals("portableNavigation") && !key.equals("distance")) || key.equals("status");
    }
    private static boolean included(DashboardLayout.Item item, String key) {
        return !(item.type.equals("portableOpenings") && item.doors == 3
            && (key.equals("rearLeft") || key.equals("rearRight")));
    }
    private static double number(String text) {
        try {
            double value = Double.parseDouble(text);
            return DashboardLayout.finite(value) ? value : Double.NaN;
        } catch (Exception ignored) {
            return Double.NaN;
        }
    }
    static boolean knownText(String text) {
        if(text==null)return false;
        String value=text.trim();
        return !value.isEmpty()&&!value.equals("-")&&!value.equals(UNKNOWN)
            &&!value.equalsIgnoreCase("NaN")&&!value.equalsIgnoreCase("Infinity")&&!value.equalsIgnoreCase("-Infinity");
    }
    static Panel read(DashboardLayout.Item item, Reader reader) {
        Map<String, String> values = new LinkedHashMap<>();
        Map<String, Integer> precisions = new LinkedHashMap<>();
        for (String key : keys(item.type)) {
            if (!included(item, key))
                continue;
            DashboardLayout.Source source = item.inputs.get(key);
            String raw = source == null || source.key == null || source.key.isEmpty() ? null : reader.read(source);
            if (!knownText(raw))raw = null;
            if (raw != null && !textual(item.type, key)
                && !(source != null && !source.recipe.isEmpty() && !DashboardLayout.finite(number(raw)))) {
                double value = number(raw);
                if (!DashboardLayout.finite(value) || (binary(item.type, key) && value != 0 && value != 1))
                    raw = null;
                else
                    raw = Double.toString(value);
            }
            values.put(key, raw);
            if (raw != null && !textual(item.type, key) && !binary(item.type, key))
                precisions.put(key, item.autoPrecision ? reader.precision(source, item.decimals) : item.decimals);
        }
        return new Panel(item, values, precisions);
    }
    static final class Panel {
        private final DashboardLayout.Item item;
        private final Map<String, String> values;
        private final Map<String, Integer> precisions;
        Panel(DashboardLayout.Item item, Map<String, String> values, Map<String, Integer> precisions) {
            this.item = item;
            this.values = values;
            this.precisions = precisions;
        }
        boolean available() {
            for (String value : values.values())
                if (value != null)
                    return true;
            return false;
        }
        Map<String,String> changeValues() { return new LinkedHashMap<>(values); }
        double value(String key) {
            return number(values.get(key));
        }
        String text(String key) {
            String raw = values.get(key);
            return raw == null ? UNKNOWN : raw;
        }
        /** Presentation metadata remains instance-local; unbound slots are not instruments. */
        String[] configuredKeys() {
            List<String> result = new ArrayList<>();
            for (String key : values.keySet()) {
                DashboardLayout.Source source = item.inputs.get(key);
                if (source != null && source.key != null && !source.key.trim().isEmpty())
                    result.add(key);
            }
            return result.toArray(new String[0]);
        }
        String name(String key) {
            DashboardLayout.Source source = item.inputs.get(key);
            return source != null && source.label != null && !source.label.trim().isEmpty() ? source.label
                                                                                            : label(item.type, key);
        }
        boolean hasCustomName(String key) {
            DashboardLayout.Source source = item.inputs.get(key);
            return source != null && source.label != null && !source.label.trim().isEmpty();
        }
        boolean isTextual(String key) { return textual(item.type, key); }
        boolean isState(String key) {
            return binary(item.type, key);
        }
        boolean usesDefaultStateText(String key) {
            if (!isState(key) || !known(key)) return false;
            boolean seatbelt = item.type.equals("portableSeatbelts");
            return value(key) == 1 ? item.onText.equals(seatbelt ? "Ouverte" : "Actif")
                                   : item.offText.equals(seatbelt ? "Bouclée" : "Inactif");
        }
        boolean known(String key) {
            return values.get(key) != null;
        }
        String display(String key) {
            String raw = values.get(key);
            if (raw == null)
                return UNKNOWN;
            if (binary(item.type, key))
                return value(key) == 1 ? item.onText : item.offText;
            DashboardLayout.Source source = item.inputs.get(key);
            if (textual(item.type, key)
                || source != null && !source.recipe.isEmpty() && !DashboardLayout.finite(number(raw)))
                return raw;
            return DashboardLayout.format(
                value(key), precisions.containsKey(key) ? precisions.get(key) : item.decimals);
        }
        String unit(String key) {
            if (!known(key) || binary(item.type, key) || textual(item.type, key) || !DashboardLayout.finite(value(key)))
                return "";
            DashboardLayout.Source source = item.inputs.get(key);
            return source != null && source.unit != null && !"auto".equalsIgnoreCase(source.unit)
                ? source.unit
                : PortablePanels.unit(item.type, key);
        }
        String[] lines() {
            List<String> result = new ArrayList<>();
            for (Map.Entry<String, String> e : values.entrySet()) {
                String key = e.getKey(), raw = e.getValue(), shown = UNKNOWN;
                DashboardLayout.Source source = item.inputs.get(key);
                String name = source != null && source.label != null && !source.label.trim().isEmpty()
                    ? source.label
                    : label(item.type, key);
                if (raw != null) {
                    if (binary(item.type, key))
                        shown = value(key) == 1 ? item.onText : item.offText;
                    else if (textual(item.type, key)
                        || source != null && !source.recipe.isEmpty() && !DashboardLayout.finite(number(raw)))
                        shown = raw;
                    else {
                        shown = DashboardLayout.format(
                            value(key), precisions.containsKey(key) ? precisions.get(key) : item.decimals);
                        String unit = source != null && source.unit != null && !"auto".equalsIgnoreCase(source.unit)
                            ? source.unit
                            : PortablePanels.unit(item.type, key);
                        if (!unit.isEmpty())
                            shown += " " + unit;
                    }
                }
                result.add(name + " : " + shown);
            }
            return result.toArray(new String[0]);
        }
        /** 53-bit exact integer hash: unknown markers participate whenever any field is known. */
        double signature() {
            if (!available())
                return Double.NaN;
            long hash = 0xcbf29ce484222325L;
            for (Map.Entry<String, String> e : values.entrySet()) {
                String token = e.getKey() + "\u0000" + (e.getValue() == null ? "?" : "=" + e.getValue()) + "\u0001";
                for (int n = 0; n < token.length(); n++) {
                    hash ^= token.charAt(n);
                    hash *= 0x100000001b3L;
                }
            }
            return (double) (hash & 0x1fffffffffffffL);
        }
        double trigger(String trigger) {
            if ("change".equals(trigger))
                return signature();
            if ("nonzero".equals(trigger)) {
                boolean unknown = false, configured = false;
                for (Map.Entry<String, String> entry : values.entrySet()) {
                    DashboardLayout.Source source = item.inputs.get(entry.getKey());
                    if (source == null || source.key.isEmpty())
                        continue;
                    configured = true;
                    String raw = entry.getValue();
                    if (raw == null) {
                        unknown = true;
                        continue;
                    }
                    double value = number(raw);
                    if (!DashboardLayout.finite(value) || value != 0)
                        return 1;
                }
                return unknown || !configured ? Double.NaN : 0;
            }
            for (String raw : values.values()) {
                double value = number(raw);
                if (DashboardLayout.finite(value))
                    return value;
            }
            return available() ? 1 : Double.NaN;
        }
    }
    private PortablePanels() {}
}
