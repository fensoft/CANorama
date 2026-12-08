package com.fensoft.c4;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
/** Appearance-only dark screen, independent of vehicle interpretation. */
final class DarkScreen {
    static boolean dialogShowing;
    private final Context context;
    private final WindowManager windows;
    private LinearLayout overlay;
    private TextView clock;
    DarkScreen(Context context) {
        this.context = context.getApplicationContext();
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rt3_cockpit", 0);
    }
    private static String time() {
        return new java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date()) + "\nToucher pour revenir";
    }
    void toggle() {
        prefs(context).edit().putBoolean("dark", !ThemeUi.dark(context)).apply();
        update();
    }
    void update() {
        if (!ThemeUi.dark(context) || !Settings.canDrawOverlays(context)) {
            close();
            return;
        }
        if (overlay == null) {
            overlay = new LinearLayout(context);
            overlay.setGravity(Gravity.CENTER);
            overlay.setBackgroundColor(Color.BLACK);
            clock = new TextView(context);
            clock.setTextSize(26);
            clock.setTextColor(0xffd0d0d0);
            clock.setGravity(Gravity.CENTER);
            overlay.addView(clock);
            overlay.setOnClickListener(v -> {
                prefs(context).edit().putBoolean("dark", false).apply();
                close();
            });
            int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                                   : WindowManager.LayoutParams.TYPE_PHONE;
            try {
                windows.addView(overlay,
                    new WindowManager.LayoutParams(
                        -1, -1, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE));
            } catch (RuntimeException e) {
                overlay = null;
                android.util.Log.w("DarkScreen", "DARK externe indisponible", e);
                return;
            }
        }
        clock.setText(time());
    }
    void close() {
        if (overlay != null) {
            try {
                windows.removeView(overlay);
            } catch (RuntimeException ignored) {
            }
            overlay = null;
        }
    }
    static void show(Activity a) {
        prefs(a).edit().putBoolean("dark", true).apply();
        if (Settings.canDrawOverlays(a) || dialogShowing)
            return;
        dialogShowing = true;
        Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        TextView clock = new TextView(a);
        clock.setGravity(Gravity.CENTER);
        clock.setTextColor(0xffd0d0d0);
        clock.setTextSize(26);
        clock.setBackgroundColor(Color.BLACK);
        clock.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(clock);
        dialog.show();
        UiNavigation.track(dialog);
        Handler handler = new Handler();
        Runnable tick = new Runnable() {
            public void run() {
                if (!dialog.isShowing())
                    return;
                if (!ThemeUi.dark(a)) {
                    dialog.dismiss();
                    return;
                }
                clock.setText(time());
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(tick);
        dialog.setOnDismissListener(d -> {
            handler.removeCallbacksAndMessages(null);
            dialogShowing = false;
            prefs(a).edit().putBoolean("dark", false).apply();
        });
    }
}
