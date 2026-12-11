package com.fensoft.c4;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Opt-in ADB restoration; privilege is provisioned externally, never acquired by the app. */
final class AdbStartup {
    enum Result { DISABLED, NO_PERMISSION, ENABLED, FAILED }
    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("adb_startup",Context.MODE_PRIVATE);
    }
    static boolean isEnabled(Context context) { return preferences(context).getBoolean("enabled",false); }
    private static boolean canEnable(Context context) {
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)==PackageManager.PERMISSION_GRANTED;
    }
    static Result applyIfEnabled(Context context) {
        return isEnabled(context)?enableAdb(context):Result.DISABLED;
    }
    static Result setEnabled(Context context,boolean enabled) {
        Result result=enabled?enableAdb(context):Result.DISABLED;
        if(result==Result.ENABLED||result==Result.DISABLED) {
            if(!preferences(context).edit().putBoolean("enabled",enabled).commit())return Result.FAILED;
        }
        return result;
    }
    private static Result enableAdb(Context context) {
        if(!canEnable(context)) {
            Log.w("C4","ADB startup requires WRITE_SECURE_SETTINGS");return Result.NO_PERMISSION;
        }
        try {
            if(!Settings.Global.putInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,1))return Result.FAILED;
            return Settings.Global.getInt(context.getContentResolver(),Settings.Global.ADB_ENABLED,0)==1?Result.ENABLED:Result.FAILED;
        }catch(RuntimeException failure) {
            Log.e("C4","Unable to enable ADB at startup",failure);return Result.FAILED;
        }
    }
    static void settings(Activity context,LinearLayout card) {
        Switch toggle=new Switch(context);
        toggle.setText(I18n.t("ADB on au démarrage"));toggle.setContentDescription(I18n.t("ADB on au démarrage"));
        toggle.setTextColor(ThemeUi.current(context).text);toggle.setTextSize(16);
        toggle.setPadding(SettingsUi.dp(context,12),SettingsUi.dp(context,12),SettingsUi.dp(context,12),SettingsUi.dp(context,12));
        toggle.setChecked(isEnabled(context));card.addView(toggle,new LinearLayout.LayoutParams(-1,-2));
        TextView status=SettingsUi.label(context,"",14,ThemeUi.current(context).muted);card.addView(status);
        Runnable refresh=()->status.setText(canEnable(context)
            ?I18n.t("Réactive le débogage ADB au démarrage du poste et de CANorama. Conserve le port réseau configuré. Décocher ne coupe pas une connexion en cours.")
            :I18n.t("Configuration initiale nécessaire : autorisation système à accorder une fois par ADB. L’application seule ne peut pas obtenir les droits root."));
        refresh.run();
        toggle.setOnCheckedChangeListener((button,checked)->{
            Result result=setEnabled(context,checked);
            boolean saved=isEnabled(context);
            // Avoid re-entering the listener when a denied enable is rolled back.
            if(button.isChecked()!=saved)button.setChecked(saved);
            refresh.run();
            if(result==Result.NO_PERMISSION)Toast.makeText(context,I18n.t("Autorisation système ADB manquante : configuration initiale requise."),Toast.LENGTH_LONG).show();
            else if(result==Result.FAILED)Toast.makeText(context,I18n.t("Impossible d’enregistrer ou d’activer ADB."),Toast.LENGTH_LONG).show();
        });
    }
}
