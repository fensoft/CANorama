package com.fensoft.c4;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;

/** Bounded, vehicle-independent expressions stored on each configurable source. */
final class VehicleModelSources {
    private static final Set<String> OPS = new HashSet<>(Arrays.asList(
        "raw", "input", "map", "add", "mul", "if", "eq", "in", "range", "format", "join", "ascii", "signature"));
    static void validate(String recipe) {
        if (recipe == null || recipe.isEmpty())
            return;
        if (recipe.length() > 8192)
            throw new IllegalArgumentException("Conversion trop longue");
        try {
            JSONTokener t = new JSONTokener(recipe);
            Object e = t.nextValue();
            if (!(e instanceof JSONObject))
                throw new IllegalArgumentException("Objet de conversion attendu");
            if (t.nextClean() != 0)
                throw new IllegalArgumentException("Conversion invalide");
            check(e, 0, new int[] {0});
        } catch (JSONException e) {
            throw new IllegalArgumentException("Conversion JSON invalide", e);
        }
    }
    private static void check(Object e, int depth, int[] count) throws JSONException {
        if (++count[0] > 512 || depth > 24)
            throw new IllegalArgumentException("Conversion trop complexe");
        if (e == null || e == JSONObject.NULL || e instanceof Boolean)
            return;
        if (e instanceof Number) {
            if (!Double.isFinite(((Number) e).doubleValue()))
                throw new IllegalArgumentException("Nombre invalide");
            return;
        }
        if (e instanceof String) {
            if (((String) e).length() > 512)
                throw new IllegalArgumentException("Texte trop long");
            return;
        }
        if (!(e instanceof JSONObject))
            throw new IllegalArgumentException("Expression invalide");
        JSONObject o = (JSONObject) e;
        String op = o.getString("op");
        if (!OPS.contains(op))
            throw new IllegalArgumentException("Conversion inconnue : " + op);
        switch (op) {
            case "raw":
                break;
            case "input":
                if (!o.getString("signal").matches("[0-9]+:[A-Za-z0-9_]+"))
                    throw new IllegalArgumentException("Dépendance invalide");
                break;
            case "map":
                check(o.get("value"), depth + 1, count);
                JSONObject m = o.getJSONObject("values");
                if (m.length() > 256)
                    throw new IllegalArgumentException("Table trop longue");
                Iterator<String> keys = m.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    if (!Double.isFinite(Double.parseDouble(k)))
                        throw new IllegalArgumentException("Code invalide");
                    check(m.get(k), depth + 1, count);
                }
                break;
            case "add":
            case "mul":
            case "join":
            case "signature":
                JSONArray a = o.getJSONArray("args");
                if (a.length() > 32)
                    throw new IllegalArgumentException("Trop de termes");
                for (int n = 0; n < a.length(); n++) check(a.get(n), depth + 1, count);
                break;
            case "if":
                check(o.get("test"), depth + 1, count);
                check(o.get("yes"), depth + 1, count);
                check(o.opt("no"), depth + 1, count);
                break;
            case "eq":
                check(o.get("value"), depth + 1, count);
                check(o.get("expected"), depth + 1, count);
                break;
            case "in":
                check(o.get("value"), depth + 1, count);
                JSONArray vs = o.getJSONArray("values");
                if (vs.length() > 256)
                    throw new IllegalArgumentException("Ensemble trop long");
                for (int n = 0; n < vs.length(); n++) check(vs.get(n), depth + 1, count);
                break;
            case "range":
                check(o.get("value"), depth + 1, count);
                if (o.getDouble("min") > o.getDouble("max"))
                    throw new IllegalArgumentException("Bornes invalides");
                break;
            default:
                check(o.get("value"), depth + 1, count);
                if (op.equals("format") && (o.optInt("decimals", 1) < 0 || o.optInt("decimals", 1) > 6))
                    throw new IllegalArgumentException("Précision invalide");
                break;
        }
    }
    /** A numeric result stays numeric so the owning source can apply its editable conversion. */
    static Object result(String recipe, double raw, Map<String, String> signals, String bus) {
        return value(recipe, raw, signals, bus);
    }
    /** Independent fresh fields for a change trigger; unknown fields deliberately remain null. */
    static Map<String, String> changeValues(String recipe, double raw, Map<String, String> signals, String bus) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(recipe);
            if (!"signature".equals(o.optString("op")))
                return values;
            JSONArray args = o.getJSONArray("args");
            for (int n = 0; n < args.length(); n++) {
                Object v = eval(args.get(n), raw, signals, bus, 0);
                String text = null;
                if (v != null) {
                    double numeric = num(v);
                    text = Double.isFinite(numeric) ? decimal(numeric) : v.toString();
                }
                values.put(Integer.toString(n), text);
            }
        } catch (Exception ignored) {
            values.clear();
        }
        return values;
    }
    static double number(String recipe, double raw, Map<String, String> signals, String bus) {
        return num(value(recipe, raw, signals, bus));
    }
    static String text(String recipe, double raw, Map<String, String> signals, String bus) {
        Object v = value(recipe, raw, signals, bus);
        if (v == null)
            return null;
        if (v instanceof Number)
            return decimal(((Number) v).doubleValue());
        return v.toString();
    }
    static boolean textual(String recipe) {
        if (recipe == null || recipe.isEmpty())
            return false;
        try {
            return isText(new JSONObject(recipe));
        } catch (Exception e) {
            return false;
        }
    }
    private static boolean isText(Object e) throws JSONException {
        if (e instanceof String)
            return true;
        if (!(e instanceof JSONObject))
            return false;
        JSONObject o = (JSONObject) e;
        String op = o.optString("op");
        if (op.equals("format") || op.equals("join") || op.equals("ascii"))
            return true;
        if (op.equals("if"))
            return isText(o.opt("yes")) || isText(o.opt("no"));
        if (op.equals("map")) {
            JSONObject m = o.getJSONObject("values");
            Iterator<String> it = m.keys();
            while (it.hasNext())
                if (isText(m.get(it.next())))
                    return true;
        }
        return false;
    }
    private static Object value(String recipe, double raw, Map<String, String> signals, String bus) {
        if (recipe == null || recipe.isEmpty())
            return Double.isFinite(raw) ? raw : null;
        try {
            return eval(new JSONObject(recipe), raw, signals, bus, 0);
        } catch (Exception e) {
            return null;
        }
    }
    private static double num(Object v) {
        try {
            double n = v instanceof Number ? ((Number) v).doubleValue() : Double.parseDouble(String.valueOf(v));
            return Double.isFinite(n) ? n : Double.NaN;
        } catch (Exception e) {
            return Double.NaN;
        }
    }
    private static String decimal(double v) {
        return Double.isFinite(v) ? BigDecimal.valueOf(v).stripTrailingZeros().toPlainString() : null;
    }
    private static Object eval(Object e, double raw, Map<String, String> signals, String bus, int depth)
        throws Exception {
        if (depth > 24 || e == null || e == JSONObject.NULL)
            return null;
        if (!(e instanceof JSONObject))
            return e;
        JSONObject o = (JSONObject) e;
        String op = o.getString("op");
        if (op.equals("raw"))
            return Double.isFinite(raw) ? raw : null;
        if (op.equals("input")) {
            String s = signals.get(bus + ";" + o.getString("signal"));
            double n = num(s);
            if (!Double.isFinite(n) || n < o.optDouble("min", -Double.MAX_VALUE)
                || n > o.optDouble("max", Double.MAX_VALUE))
                return null;
            return s;
        }
        if (op.equals("if")) {
            Object t = eval(o.get("test"), raw, signals, bus, depth + 1);
            if (t == null)
                return null;
            return eval(
                Boolean.TRUE.equals(t) || num(t) == 1 ? o.get("yes") : o.opt("no"), raw, signals, bus, depth + 1);
        }
        if (op.equals("signature")) {
            JSONArray a = o.getJSONArray("args");
            long hash = 0xcbf29ce484222325L;
            boolean known = false;
            for (int k = 0; k < a.length(); k++) {
                Object v = eval(a.get(k), raw, signals, bus, depth + 1);
                if (v != null)
                    known = true;
                String token = (v == null ? "?" : v.toString()) + ":";
                for (int q = 0; q < token.length(); q++) {
                    hash ^= token.charAt(q);
                    hash *= 0x100000001b3L;
                }
            }
            return known ? (double) (hash & 0x1fffffffffffffL) : null;
        }
        if (op.equals("add") || op.equals("mul") || op.equals("join")) {
            JSONArray a = o.getJSONArray("args");
            double n = op.equals("mul") ? 1 : 0;
            StringBuilder text = new StringBuilder();
            for (int k = 0; k < a.length(); k++) {
                Object v = eval(a.get(k), raw, signals, bus, depth + 1);
                if (v == null)
                    return null;
                if (op.equals("join")) {
                    if (k > 0)
                        text.append(o.optString("separator", ""));
                    text.append(v instanceof Number ? decimal(((Number) v).doubleValue()) : v);
                } else {
                    double x = num(v);
                    if (!Double.isFinite(x))
                        return null;
                    n = op.equals("add") ? n + x : n * x;
                }
            }
            return op.equals("join") ? text.toString() : Double.isFinite(n) ? n : null;
        }
        Object v = eval(o.get("value"), raw, signals, bus, depth + 1);
        if (v == null)
            return null;
        double n = num(v);
        switch (op) {
            case "map":
                return Double.isFinite(n)
                    ? eval(o.getJSONObject("values").opt(decimal(n)), raw, signals, bus, depth + 1)
                    : null;
            case "eq":
                Object expected = eval(o.get("expected"), raw, signals, bus, depth + 1);
                return expected == null                                    ? null
                    : Double.isFinite(n) && Double.isFinite(num(expected)) ? n == num(expected)
                                                                           : v.equals(expected);
            case "in":
                JSONArray a = o.getJSONArray("values");
                for (int k = 0; k < a.length(); k++)
                    if (n == num(a.get(k)))
                        return true;
                return false;
            case "range":
                return Double.isFinite(n) && n >= o.getDouble("min") && n <= o.getDouble("max");
            case "format":
                if (!Double.isFinite(n))
                    return null;
                return String.format(Locale.FRANCE, "%." + o.optInt("decimals", 1) + "f", n)
                    + o.optString("suffix", "");
            case "ascii":
                BigInteger packed = new BigDecimal(v.toString()).toBigIntegerExact();
                if (packed.signum() < 0 || packed.bitLength() > 64)
                    return null;
                StringBuilder text = new StringBuilder();
                for (int k = 7; k >= 0; k--) {
                    int c = packed.shiftRight(k * 8).intValue() & 255;
                    if (c == 0 || c == 255)
                        continue;
                    if (c < 32 || c > 126)
                        return null;
                    text.append((char) c);
                }
                String s = text.toString().trim();
                return s.isEmpty() ? null : s;
            default:
                return null;
        }
    }

    // Minimal strict JSON reader keeps this evaluator testable without Android classes.
    private static final class JSONException extends RuntimeException {
        JSONException(String m) {
            super(m);
        }
    }
    private static final class JSONObject {
        static final Object NULL = new Object();
        final Map<String, Object> values;
        JSONObject(Map<String, Object> v) {
            values = v;
        }
        JSONObject(String text) {
            JSONTokener t = new JSONTokener(text);
            Object v = t.nextValue();
            if (!(v instanceof JSONObject) || t.nextClean() != 0)
                throw new JSONException("Objet JSON attendu");
            values = ((JSONObject) v).values;
        }
        Object get(String k) {
            if (!values.containsKey(k))
                throw new JSONException("Champ absent : " + k);
            return values.get(k);
        }
        Object opt(String k) {
            return values.get(k);
        }
        String getString(String k) {
            Object v = get(k);
            if (!(v instanceof String))
                throw new JSONException("Texte attendu : " + k);
            return (String) v;
        }
        String optString(String k) {
            return optString(k, "");
        }
        String optString(String k, String d) {
            Object v = opt(k);
            return v instanceof String ? (String) v : d;
        }
        double getDouble(String k) {
            Object v = get(k);
            if (!(v instanceof Number))
                throw new JSONException("Nombre attendu");
            return ((Number) v).doubleValue();
        }
        double optDouble(String k, double d) {
            Object v = opt(k);
            return v instanceof Number ? ((Number) v).doubleValue() : d;
        }
        int optInt(String k, int d) {
            Object v = opt(k);
            return v instanceof Number ? ((Number) v).intValue() : d;
        }
        JSONObject getJSONObject(String k) {
            Object v = get(k);
            if (!(v instanceof JSONObject))
                throw new JSONException("Objet attendu");
            return (JSONObject) v;
        }
        JSONArray getJSONArray(String k) {
            Object v = get(k);
            if (!(v instanceof JSONArray))
                throw new JSONException("Tableau attendu");
            return (JSONArray) v;
        }
        int length() {
            return values.size();
        }
        Iterator<String> keys() {
            return values.keySet().iterator();
        }
    }
    private static final class JSONArray {
        final List<Object> values;
        JSONArray(List<Object> v) {
            values = v;
        }
        int length() {
            return values.size();
        }
        Object get(int n) {
            return values.get(n);
        }
    }
    private static final class JSONTokener {
        final String text;
        int at, nodes;
        JSONTokener(String t) {
            if (t == null || t.length() > 8192)
                throw new JSONException("JSON trop long");
            text = t;
        }
        char nextClean() {
            space();
            return at < text.length() ? text.charAt(at++) : 0;
        }
        void space() {
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        }
        Object nextValue() {
            return parse(0);
        }
        Object parse(int depth) {
            if (depth > 32 || ++nodes > 2048)
                throw new JSONException("JSON trop complexe");
            space();
            if (at >= text.length())
                throw new JSONException("JSON incomplet");
            char c = text.charAt(at++);
            if (c == '"')
                return string();
            if (c == '{') {
                Map<String, Object> v = new LinkedHashMap<>();
                space();
                if (take('}'))
                    return new JSONObject(v);
                do {
                    space();
                    if (!take('"'))
                        throw new JSONException("Clé attendue");
                    String k = string();
                    space();
                    if (!take(':') || v.containsKey(k))
                        throw new JSONException("Champ invalide");
                    v.put(k, parse(depth + 1));
                    space();
                    if (take('}'))
                        return new JSONObject(v);
                } while (take(','));
                throw new JSONException("Objet incomplet");
            }
            if (c == '[') {
                List<Object> v = new ArrayList<>();
                space();
                if (take(']'))
                    return new JSONArray(v);
                do {
                    v.add(parse(depth + 1));
                    space();
                    if (take(']'))
                        return new JSONArray(v);
                } while (take(','));
                throw new JSONException("Tableau incomplet");
            }
            at--;
            for (String token : new String[] {"true", "false", "null"})
                if (text.startsWith(token, at)) {
                    at += token.length();
                    return token.equals("null") ? JSONObject.NULL : token.equals("true");
                }
            int start = at;
            while (at < text.length() && "0123456789.eE+-".indexOf(text.charAt(at)) >= 0) at++;
            String token = text.substring(start, at);
            if (!token.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?"))
                throw new JSONException("Nombre invalide");
            try {
                double d = Double.parseDouble(token);
                if (!Double.isFinite(d))
                    throw new JSONException("Nombre hors limites");
                return d;
            } catch (NumberFormatException e) {
                throw new JSONException("Nombre invalide");
            }
        }
        boolean take(char c) {
            if (at < text.length() && text.charAt(at) == c) {
                at++;
                return true;
            }
            return false;
        }
        String string() {
            StringBuilder b = new StringBuilder();
            while (at < text.length()) {
                char c = text.charAt(at++);
                if (c == '"')
                    return b.toString();
                if (c < 32)
                    throw new JSONException("Contrôle JSON invalide");
                if (c == '\\') {
                    if (at >= text.length())
                        throw new JSONException("Échappement incomplet");
                    c = text.charAt(at++);
                    switch (c) {
                        case '"':
                        case '\\':
                        case '/':
                            break;
                        case 'b':
                            c = '\b';
                            break;
                        case 'f':
                            c = '\f';
                            break;
                        case 'n':
                            c = '\n';
                            break;
                        case 'r':
                            c = '\r';
                            break;
                        case 't':
                            c = '\t';
                            break;
                        case 'u':
                            if (at + 4 > text.length())
                                throw new JSONException("Unicode incomplet");
                            try {
                                c = (char) Integer.parseInt(text.substring(at, at + 4), 16);
                            } catch (NumberFormatException e) {
                                throw new JSONException("Unicode invalide");
                            }
                            at += 4;
                            break;
                        default:
                            throw new JSONException("Échappement invalide");
                    }
                }
                b.append(c);
            }
            throw new JSONException("Texte incomplet");
        }
    }

    private VehicleModelSources() {}
}
