package com.fensoft.c4;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Optional real Android observations. No data or permission is invented. */
public final class CockpitAndroidEvents {
    private static CockpitAndroidEvents instance;
    private final Context context;
    private final SharedPreferences preferences;
    final CockpitNotificationData notifications = new CockpitNotificationData();
    private String voiceState = "", voiceIntent = "", voiceResult = "";
    private long voiceTime;
    private CockpitAndroidEvents(Context value) {
        context = value.getApplicationContext();
        preferences = context.getSharedPreferences("cockpit_android_events", Context.MODE_PRIVATE);
    }
    public static synchronized CockpitAndroidEvents get(Context context) {
        if (instance == null)
            instance = new CockpitAndroidEvents(context);
        return instance;
    }
    public static synchronized void close() {
        if (instance != null)
            instance.notifications.clear();
        instance = null;
    }
    boolean enabled() {
        return preferences.getBoolean("enabled", false);
    }
    private boolean hasAccess() {
        String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null)
            return false;
        ComponentName wanted = new ComponentName(context, CockpitNotificationListener.class);
        for (String item : enabled.split(":")) {
            if (wanted.equals(ComponentName.unflattenFromString(item)))
                return true;
        }
        return false;
    }
    public synchronized Map<String, String> snapshot(long elapsedRealtime) {
        Map<String, String> out = new HashMap<String, String>();
        if (enabled() && hasAccess()) {
            CockpitNotificationListener.refreshActive();
            String nav = preferences.getString("navigation_package", "");
            out.putAll(notifications.snapshot(elapsedRealtime, allowedNavigationPackage(nav) ? nav : ""));
            addMediaSession(out);
        } else
            notifications.clear();
        if (!voiceState.isEmpty() && elapsedRealtime >= voiceTime && elapsedRealtime - voiceTime <= 15000) {
            out.put("voice.state", voiceState);
            if (!voiceIntent.isEmpty())
                out.put("voice.intent", voiceIntent);
            if (!voiceResult.isEmpty())
                out.put("voice.result", voiceResult);
        }
        return out;
    }
    private void addMediaSession(Map<String, String> out) {
        MediaSessionManager manager = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (manager == null)
            return;
        try {
            List<MediaController> controllers =
                manager.getActiveSessions(new ComponentName(context, CockpitNotificationListener.class));
            MediaController chosen = null;
            for (MediaController candidate : controllers) {
                MediaMetadata metadata = candidate.getMetadata();
                if (metadata == null || metadata.getText(MediaMetadata.METADATA_KEY_TITLE) == null)
                    continue;
                if (chosen == null)
                    chosen = candidate;
                PlaybackState state = candidate.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    chosen = candidate;
                    break;
                }
            }
            if (chosen == null)
                return;
            MediaMetadata metadata = chosen.getMetadata();
            if (metadata == null)
                return;
            String title = string(metadata.getText(MediaMetadata.METADATA_KEY_TITLE));
            if (title.isEmpty())
                return;
            out.put("media.title", title);
            out.put("media.artist", string(metadata.getText(MediaMetadata.METADATA_KEY_ARTIST)));
            out.put("media.album", string(metadata.getText(MediaMetadata.METADATA_KEY_ALBUM)));
            PlaybackState state = chosen.getPlaybackState();
            if (state != null) {
                String label = state.getState() == PlaybackState.STATE_PLAYING ? "Lecture"
                    : state.getState() == PlaybackState.STATE_PAUSED           ? "Pause"
                    : state.getState() == PlaybackState.STATE_STOPPED          ? "Arrêt"
                    : state.getState() == PlaybackState.STATE_BUFFERING        ? "Chargement"
                                                                               : null;
                if (label != null)
                    out.put("media.state", label);
            }
            out.put("media.source", chosen.getPackageName() + " (MediaSession)");
            // Deliberately excludes playback position and notification refresh timestamps.
            out.put("media.id", chosen.getPackageName() + "|" + title);
        } catch (SecurityException ignored) {
            // Notification access can be revoked while a snapshot is being collected.
        } catch (RuntimeException ignored) {
            // Broken third-party sessions must not affect vehicle data display.
        }
    }
    static String string(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }
    static boolean allowedNavigationPackage(String value) {
        return "com.google.android.apps.maps".equals(value) || "com.waze".equals(value) || "net.osmand".equals(value)
            || "net.osmand.plus".equals(value) || "com.here.app.maps".equals(value);
    }
    synchronized void voice(String state, String result) {
        voiceState = state;
        voiceResult = result == null ? "" : result;
        voiceIntent = "recognized".equals(state) ? CockpitNotificationData.voiceIntent(voiceResult) : "";
        voiceTime = SystemClock.elapsedRealtime();
    }
    /** Explicit gesture entry point; also callable from an existing physical-action handler. */
    public static void startVoice(Context context) {
        Intent intent = new Intent(context, CockpitVoiceActivity.class);
        if (!(context instanceof Activity))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
    public static void addSettings(final Activity activity, LinearLayout parent, final Runnable refresh) {
        final CockpitAndroidEvents events = get(activity);
        TextView description = new TextView(activity);
        description.setText("Sources Android optionnelles : notifications / média / appels / navigation. "
            + "Aucune donnée sans accès explicite ; navigation = texte de notification, pas guidage structuré.");
        parent.addView(description);
        CheckBox toggle = new CheckBox(activity);
        toggle.setText("Activer les observations Android");
        toggle.setChecked(events.enabled());
        toggle.setOnCheckedChangeListener((button, checked) -> {
            events.preferences.edit().putBoolean("enabled", checked).apply();
            if (!checked)
                events.notifications.clear();
            if (refresh != null)
                refresh.run();
        });
        parent.addView(toggle);
        Button access = new Button(activity);
        access.setText("Autoriser l'accès aux notifications (Android)");
        access.setOnClickListener(v -> {
            try {
                activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            } catch (RuntimeException unavailable) {
                android.widget.Toast
                    .makeText(activity, "Réglage Android indisponible", android.widget.Toast.LENGTH_LONG)
                    .show();
            }
        });
        parent.addView(access);
        TextView label = new TextView(activity);
        label.setText("Fournisseur navigation (facultatif, application installée requise)");
        parent.addView(label);
        final String[] packages = {
            "", "com.google.android.apps.maps", "com.waze", "net.osmand", "net.osmand.plus", "com.here.app.maps"};
        String[] names = {"Aucun", "Google Maps", "Waze", "OsmAnd", "OsmAnd+", "HERE WeGo"};
        Spinner spinner = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(activity, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        String selected = events.preferences.getString("navigation_package", "");
        for (int i = 0; i < packages.length; i++)
            if (packages[i].equals(selected))
                spinner.setSelection(i);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View view, int position, long id) {
                events.preferences.edit().putString("navigation_package", packages[position]).apply();
                if (refresh != null)
                    refresh.run();
            }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        parent.addView(spinner);
        Button voice = new Button(activity);
        voice.setText("Reconnaissance vocale ponctuelle");
        voice.setOnClickListener(v -> startVoice(activity));
        parent.addView(voice);
        TextView voiceHelp = new TextView(activity);
        voiceHelp.setText("Appui explicite seulement ; reconnaissance fournie par Android, éventuellement distante "
                          + "selon le fournisseur. "
            + "Mode nuit, retour, ordinateur de bord : intentions reconnues seulement, aucune commande exécutée.");
        parent.addView(voiceHelp);
    }
}
