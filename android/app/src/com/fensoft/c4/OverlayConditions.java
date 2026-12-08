package com.fensoft.c4;

import java.util.*;
import org.json.*;

/** Optional per-instance, three-valued gates. Unknown inputs never satisfy a comparison. */
final class OverlayConditions {
    interface Reader {
        double read(DashboardLayout.Source source);
        default boolean known(DashboardLayout.Source source) {
            return DashboardLayout.finite(read(source));
        }
    }
    static void validate(String encoded) {
        if (encoded == null || encoded.isEmpty())
            return;
        if (encoded.length() > 16384)
            throw new IllegalArgumentException("Condition trop longue");
        try {
            check(new JSONObject(encoded), 0);
        } catch (JSONException e) {
            throw new IllegalArgumentException("Condition invalide", e);
        }
    }
    private static void check(JSONObject node, int depth) throws JSONException {
        if (depth > 8)
            throw new IllegalArgumentException("Conditions trop imbriquées");
        if (node.has("any") || node.has("all")) {
            String key = node.has("any") ? "any" : "all";
            if (node.length() != 1)
                throw new IllegalArgumentException("Groupe de conditions ambigu");
            JSONArray children = node.getJSONArray(key);
            if (children.length() == 0 || children.length() > 32)
                throw new IllegalArgumentException("Groupe de conditions vide ou trop grand");
            for (int n = 0; n < children.length(); n++) check(children.getJSONObject(n), depth + 1);
            return;
        }
        JSONObject source = node.getJSONObject("source");
        String op = node.getString("op");
        if (!Arrays.asList("in", "eq", "gt", "lt", "known").contains(op))
            throw new IllegalArgumentException("Comparaison inconnue");
        if (!op.equals("known")) {
            JSONArray values = node.getJSONArray("values");
            if (values.length() == 0 || values.length() > 64 || !op.equals("in") && values.length() != 1)
                throw new IllegalArgumentException("Valeurs de comparaison invalides");
            for (int n = 0; n < values.length(); n++)
                if (!(values.get(n) instanceof Number) || !DashboardLayout.finite(values.getDouble(n)))
                    throw new IllegalArgumentException("Seuil invalide");
        }
        DashboardBackup.source(source);
        DashboardLayout.Source s = DashboardConfig.source(source);
        if (s.key.isEmpty())
            throw new IllegalArgumentException("Source de condition absente");
        if (s.key.equals("dbc")
            && (!s.dbc.matches("[0-9a-f]{64}") || s.signal.isEmpty()
                || !Arrays.asList("Confort", "Chargeur CD").contains(s.bus)))
            throw new IllegalArgumentException("Référence de condition invalide");
        VehicleModelSources.validate(s.recipe);
    }
    static boolean matches(String encoded, Reader reader) {
        if (encoded == null || encoded.isEmpty())
            return true;
        try {
            return evaluate(new JSONObject(encoded), reader, 0) == 1;
        } catch (JSONException | IllegalArgumentException e) {
            return false;
        }
    }
    // -1 unknown, 0 false, 1 true. Any(true,unknown)=true; all(false,unknown)=false.
    private static int evaluate(JSONObject node, Reader reader, int depth) throws JSONException {
        if (depth > 8)
            return -1;
        if (node.has("any") || node.has("all")) {
            boolean any = node.has("any"), unknown = false;
            JSONArray children = node.getJSONArray(any ? "any" : "all");
            if (children.length() == 0 || children.length() > 32)
                return -1;
            for (int n = 0; n < children.length(); n++) {
                int state = evaluate(children.getJSONObject(n), reader, depth + 1);
                if (any && state == 1)
                    return 1;
                if (!any && state == 0)
                    return 0;
                unknown |= state < 0;
            }
            return unknown ? -1 : any ? 0 : 1;
        }
        DashboardLayout.Source source = DashboardConfig.source(node.getJSONObject("source"));
        String op = node.getString("op");
        if (op.equals("known"))
            return reader.known(source) ? 1 : -1;
        double value = reader.read(source);
        if (!DashboardLayout.finite(value))
            return -1;
        JSONArray accepted = node.getJSONArray("values");
        if (op.equals("in") || op.equals("eq")) {
            for (int n = 0; n < accepted.length(); n++)
                if (Double.compare(value, accepted.getDouble(n)) == 0)
                    return 1;
            return 0;
        }
        double threshold = accepted.getDouble(0);
        return op.equals("gt") ? value > threshold ? 1 : 0 : op.equals("lt") ? value < threshold ? 1 : 0 : -1;
    }
    static List<DashboardLayout.Source> sources(String encoded) {
        List<DashboardLayout.Source> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty())
            return out;
        try {
            collect(new JSONObject(encoded), out, 0);
        } catch (JSONException ignored) {
        }
        return out;
    }
    static String describe(String encoded) {
        if (encoded == null || encoded.isEmpty())
            return "Sans condition supplémentaire";
        try {
            return describe(new JSONObject(encoded), 0);
        } catch (JSONException e) {
            return "Condition à vérifier dans l’éditeur";
        }
    }
    private static String describe(JSONObject node, int depth) throws JSONException {
        if (depth > 8)
            return "…";
        if (node.has("any") || node.has("all")) {
            boolean any = node.has("any");
            JSONArray children = node.getJSONArray(any ? "any" : "all");
            StringBuilder out = new StringBuilder(any ? "Au moins une : " : "Toutes : ");
            for (int n = 0; n < children.length() && n < 32; n++) {
                if (n > 0)
                    out.append(any ? " OU " : " ET ");
                out.append('(').append(describe(children.getJSONObject(n), depth + 1)).append(')');
            }
            return out.toString();
        }
        DashboardLayout.Source source = DashboardConfig.source(node.getJSONObject("source"));
        String name = source.label.isEmpty() ? DashboardEditor.sourceName(source) : source.label,
               op = node.getString("op");
        if (op.equals("known"))
            return name + " est disponible";
        StringBuilder text = new StringBuilder(name).append(op.equals("gt") ? " > "
                : op.equals("lt")                                           ? " < "
                : op.equals("in")                                           ? " parmi "
                                                                            : " = ");
        JSONArray values = node.getJSONArray("values");
        for (int n = 0; n < values.length(); n++) {
            if (n > 0)
                text.append(" / ");
            text.append(DashboardEditor.num(values.getDouble(n)));
        }
        return text.toString();
    }
    private static void collect(JSONObject node, List<DashboardLayout.Source> out, int depth) throws JSONException {
        if (depth > 8)
            return;
        if (node.has("source")) {
            out.add(DashboardConfig.source(node.getJSONObject("source")));
            return;
        }
        JSONArray nodes = node.optJSONArray(node.has("any") ? "any" : "all");
        if (nodes != null)
            for (int n = 0; n < nodes.length() && n < 32; n++) collect(nodes.getJSONObject(n), out, depth + 1);
    }
    private OverlayConditions() {}
}
