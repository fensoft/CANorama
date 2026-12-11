package com.fensoft.c4;
import android.app.*;
import android.widget.*;
import org.json.*;
import java.util.*;

/** Editing the signal dependencies of a display conversion, on the owner's detached draft. */
final class DecoderSourceEditor {
    interface Saved {
        void save(String recipe);
    }
    static void show(Activity a, DashboardLayout.Source source, Saved saved) {
        try {
            JSONObject recipe = new JSONObject(source.recipe);
            List<JSONObject> inputs = new ArrayList<>();
            collect(recipe, inputs, 0);
            LinearLayout form = DashboardEditor.form(a);
            DashboardEditor.label(a, form,
                I18n.t("Ces signaux sont utilisés ensemble pour décoder ce champ. Les changements ne sont conservés qu’en ")
                + I18n.t("enregistrant le widget."));
            if (inputs.isEmpty())
                DashboardEditor.label(a, form, I18n.t("Ce décodage n’utilise que le signal principal."));
            for (JSONObject input : inputs) {
                Button button = DashboardEditor.action(a, form, input.optString("signal"), () -> {});
                button.setOnClickListener(v -> {
                    DashboardLayout.Source current = source.copy();
                    current.recipe = "";
                    current.signal = input.optString("signal");
                    current.label = "";
                    DashboardEditor.chooseSource(a, current, picked -> {
                        if (!picked.key.equals("dbc") || !picked.dbc.equals(source.dbc)
                            || !picked.bus.equals(source.bus)) {
                            Toast
                                .makeText(a,
                                    I18n.t("Choisissez un signal de la même DBC et du même bus que le champ principal."),
                                    Toast.LENGTH_LONG)
                                .show();
                            return;
                        }
                        try {
                            input.put("signal", picked.signal).put("min", picked.min).put("max", picked.max);
                            button.setText(DashboardEditor.sourceName(picked));
                        } catch (JSONException e) {
                            throw new IllegalArgumentException(e);
                        }
                    });
                });
            }
            AlertDialog dialog = new AlertDialog.Builder(a)
                                     .setTitle(I18n.t("Signaux associés au décodage"))
                                     .setView(DashboardEditor.scroll(a, form))
                                     .setNegativeButton(I18n.t("Annuler"), null)
                                     .setNeutralButton(I18n.t("Retirer le décodage"), (d, w) -> saved.save(""))
                                     .setPositiveButton(I18n.t("Enregistrer"), null)
                                     .create();
            dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
                try {
                    VehicleModelSources.validate(recipe.toString());
                    saved.save(recipe.toString());
                    dialog.dismiss();
                } catch (IllegalArgumentException e) {
                    Toast.makeText(a, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }));
            dialog.show();
            UiNavigation.track(dialog);
        } catch (JSONException e) {
            Toast.makeText(a, I18n.t("Décodage indisponible"), Toast.LENGTH_LONG).show();
        }
    }
    private static void collect(Object value, List<JSONObject> inputs, int depth) throws JSONException {
        if (depth > 24)
            return;
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            if (object.optString("op").equals("input")) {
                inputs.add(object);
                return;
            }
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) collect(object.get(keys.next()), inputs, depth + 1);
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int n = 0; n < array.length(); n++) collect(array.get(n), inputs, depth + 1);
        }
    }
    private DecoderSourceEditor() {}
}
