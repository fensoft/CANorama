package com.fensoft.c4;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import java.util.ArrayList;

/** One explicitly requested recognition session; never a background microphone. */
public final class CockpitVoiceActivity extends Activity {
    private static final int RECOGNIZE = 731;
    private boolean awaiting;
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        awaiting = state != null && state.getBoolean("awaiting");
        if (awaiting)
            return;
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, I18n.locale(this).toLanguageTag());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, VoiceUi.t(this,"Intention cockpit (aucune commande automatique)"));
        try {
            awaiting = true;
            CockpitAndroidEvents.get(this).voice("listening", "");
            startActivityForResult(intent, RECOGNIZE);
        } catch (ActivityNotFoundException unavailable) {
            CockpitAndroidEvents.get(this).voice("unavailable", VoiceUi.t(this,"Reconnaissance vocale indisponible"));
            finish();
        } catch (SecurityException denied) {
            CockpitAndroidEvents.get(this).voice("unavailable", VoiceUi.t(this,"Reconnaissance vocale non autorisée"));
            finish();
        }
    }
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("awaiting", awaiting);
        super.onSaveInstanceState(state);
    }
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != RECOGNIZE)
            return;
        awaiting = false;
        String result = "";
        if (resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty() && results.get(0) != null)
                result = results.get(0).trim();
        }
        CockpitAndroidEvents.get(this).voice(result.isEmpty() ? "cancelled" : "recognized", result);
        finish();
    }
}
