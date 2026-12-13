package com.fensoft.c4;

import android.app.*;
import android.widget.*;
import org.json.*;

/** Small native rule builder: no vehicle-specific rule names or opaque expression entry. */
final class OverlayConditionEditor {
    interface Saved {
        void save(String condition);
    }
    static void show(Activity a, String encoded, Saved saved) {
        try {
            JSONObject draft =
                encoded.isEmpty() ? new JSONObject().put("all", new JSONArray()) : new JSONObject(encoded);
            ScrollView scroll = new ScrollView(a);
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(1);
            scroll.addView(body);
            Runnable[] redraw = new Runnable[1];
            redraw[0] = () -> {
                body.removeAllViews();
                render(a, body, draft, redraw[0], null, 0);
            };
            redraw[0].run();
            AlertDialog dialog = new AlertDialog.Builder(a)
                                     .setTitle(I18n.t("Conditions d’affichage"))
                                     .setView(scroll)
                                     .setNegativeButton(I18n.t("Annuler"), null)
                                     .setNeutralButton(I18n.t("Sans condition"), (d, w) -> saved.save(""))
                                     .setPositiveButton(I18n.t("Enregistrer"), null)
                                     .create();
            dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
                try {
                    String result = draft.toString();
                    OverlayConditions.validate(result);
                    saved.save(result);
                    dialog.dismiss();
                } catch (IllegalArgumentException e) {
                    Toast.makeText(a, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }));
            dialog.show();
            UiNavigation.track(dialog);
        } catch (JSONException e) {
            Toast.makeText(a, I18n.t("Condition illisible"), Toast.LENGTH_LONG).show();
        }
    }
    private static void put(JSONObject node, String key, Object value) {
        try {
            node.put(key, value);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }
    private static void render(
        Activity a, LinearLayout parent, JSONObject node, Runnable redraw, Runnable remove, int depth) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(1);
        box.setPadding(16, 8, 8, 8);
        parent.addView(box);
        if (node.has("all") || node.has("any")) {
            String key = node.has("all") ? "all" : "any";
            JSONArray children = node.optJSONArray(key);
            Button mode = new Button(a);
            mode.setAllCaps(false);
            mode.setText(key.equals("all") ? I18n.t("Toutes les conditions (ET)") : I18n.t("Au moins une condition (OU)"));
            box.addView(mode);
            mode.setOnClickListener(v -> {
                node.remove(key);
                put(node, key.equals("all") ? "any" : "all", children);
                redraw.run();
            });
            if (children != null)
                for (int n = 0; n < children.length(); n++) {
                    final int index = n;
                    JSONObject child = children.optJSONObject(n);
                    if (child != null)
                        render(a, box, child, redraw, () -> {
                            children.remove(index);
                            redraw.run();
                        }, depth + 1);
                }
            if (depth < 6) {
                Button add = new Button(a);
                add.setAllCaps(false);
                add.setText(I18n.t("Ajouter une condition"));
                box.addView(add);
                add.setOnClickListener(v -> {
                    JSONObject leaf = new JSONObject();
                    try {
                        leaf.put("source", DashboardConfig.sourceJson(new DashboardLayout.Source("")))
                            .put("op", "eq")
                            .put("values", new JSONArray().put(1));
                        children.put(leaf);
                        redraw.run();
                    } catch (JSONException e) {
                        throw new IllegalArgumentException(e);
                    }
                });
                Button group = new Button(a);
                group.setAllCaps(false);
                group.setText(I18n.t("Ajouter un groupe ET / OU"));
                box.addView(group);
                group.setOnClickListener(v -> {
                    put(newChild(children), "all", new JSONArray());
                    redraw.run();
                });
            }
        } else {
            DashboardLayout.Source source = DashboardConfig.source(
                node.optJSONObject("source") == null ? new JSONObject() : node.optJSONObject("source"));
            Button choose = new Button(a);
            choose.setAllCaps(false);
            choose.setText(I18n.t("Signal : ") + DashboardEditor.sourceName(source));
            box.addView(choose);
            choose.setOnClickListener(v -> DashboardEditor.choosePortableSource(a, source, picked -> {
                try {
                    put(node, "source", DashboardConfig.sourceJson(picked));
                    redraw.run();
                } catch (JSONException e) {
                    throw new IllegalArgumentException(e);
                }
            }));
            String[] ops = {"eq", "in", "gt", "lt", "known"};
            Spinner op = new Spinner(a);
            op.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item,
                new String[] {
                    "Est égal à", "Est l’une des valeurs", "Est supérieur à", "Est inférieur à", "Est disponible"}));
            op.setSelection(DashboardEditor.index(ops, node.optString("op")));
            box.addView(op);
            op.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                public void onNothingSelected(android.widget.AdapterView<?> p) {}
                public void onItemSelected(android.widget.AdapterView<?> p, android.view.View v, int pos, long id) {
                    put(node, "op", ops[pos]);
                }
            });
            EditText values = new EditText(a);
            JSONArray existing = node.optJSONArray("values");
            StringBuilder text = new StringBuilder();
            if (existing != null)
                for (int n = 0; n < existing.length(); n++) {
                    if (n > 0)
                        text.append(" ; ");
                    text.append(existing.opt(n));
                }
            values.setText(text);
            values.setHint(I18n.t("Valeur(s), séparées par ;"));
            values.setContentDescription(I18n.t("Valeurs de comparaison"));
            box.addView(values);
            values.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                public void afterTextChanged(android.text.Editable e) {}
                public void onTextChanged(CharSequence s, int st, int b, int c) {
                    JSONArray numbers = new JSONArray();
                    try {
                        for (String part : s.toString().split(";"))
                            numbers.put(Double.parseDouble(part.trim().replace(',', '.')));
                        put(node, "values", numbers);
                        values.setError(null);
                    } catch (Exception e) {
                        put(node, "values", new JSONArray());
                        values.setError(I18n.t("Saisissez des nombres séparés par ;"));
                    }
                }
            });
        }
        if (remove != null) {
            Button delete = new Button(a);
            delete.setText(I18n.t("Retirer"));
            delete.setAllCaps(false);
            box.addView(delete);
            delete.setOnClickListener(v -> remove.run());
        }
    }
    private static JSONObject newChild(JSONArray children) {
        JSONObject child = new JSONObject();
        children.put(child);
        return child;
    }
    private OverlayConditionEditor() {}
}
