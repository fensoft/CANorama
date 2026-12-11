package com.fensoft.c4;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Bundle;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/** Native preview for the QF 7862 AUX input. */
public class CvbsActivity extends Activity {
    private static final String SWITCH = "/sys/class/tp9950_class/tp9950_class_dev/auxvideo_backcvbs_switch";
    private TextureView preview;
    private TextView status;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private Surface surface;
    private boolean active;
    private int generation;
    private boolean switchingFailed;
    private String darkState;
    private final android.content.BroadcastReceiver darkReceiver = new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context c,android.content.Intent intent){if("com.fensoft.c4.CLOSE_CAMERA".equals(intent.getAction()) || (darkState!=null && !darkState.equals(intent.getStringExtra("dark")))){startActivity(new android.content.Intent(CvbsActivity.this,MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();}}
    };
    private static final String MODE = "/sys/class/tp9950_class/tp9950_class_dev/is_cam_mode";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        darkState=getIntent().getStringExtra("dark");
        android.content.IntentFilter darkFilter=new android.content.IntentFilter("com.fensoft.c4.DARK_CHANGED"); darkFilter.addAction("com.fensoft.c4.CLOSE_CAMERA"); registerReceiver(darkReceiver,darkFilter,"com.fensoft.c4.permission.INTERNAL_CAMERA",null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894 | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        preview = new TextureView(this);
        applyImageSettings();
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(20);
        status.setGravity(Gravity.CENTER);
        status.setText(I18n.t("Ouverture de l’entrée vidéo…"));
        root.addView(status, new FrameLayout.LayoutParams(-1, -1));
        final android.view.GestureDetector gestures = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent event) { return true; }
            @Override public boolean onDoubleTap(android.view.MotionEvent event) { finish(); return true; }
            @Override public void onLongPress(android.view.MotionEvent event) { showImageSettings(); }
        });
        root.setOnTouchListener((v, event) -> gestures.onTouchEvent(event));
        setContentView(root);
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { applyImageSettings(); startPreview(); }
            public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { applyImageSettings(); }
            public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { closePreview(); return true; }
            public void onSurfaceTextureUpdated(SurfaceTexture t) { }
        });
    }
    @Override protected void onResume() {
        super.onResume(); active = true;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        } else if (preview.isAvailable()) startPreview();
    }
    @Override protected void onDestroy(){ unregisterReceiver(darkReceiver); if(darkState!=null && darkState.equals(SimulationService.cameraDarkState))SimulationService.cameraDarkState=null; super.onDestroy(); }
    @Override protected void onPause() { active = false; closePreview(); super.onPause(); }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 1 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startPreview();
        else status.setText(I18n.t("Autorisation caméra nécessaire pour afficher l’entrée vidéo."));
    }
    private void startPreview() {
        if (!active || !preview.isAvailable() || camera != null || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        final int request = ++generation;
        switchingFailed = false;
        File switchFile = new File(SWITCH);
        if (switchFile.exists()) {
            try (FileOutputStream out = new FileOutputStream(switchFile)) { out.write('1'); }
            catch (Exception e) { switchingFailed = true; }
        }
        String format = readAuxMode();
        int mode = modeNumber(format);
        if (mode > 0 && new File(MODE).exists()) {
            try (FileOutputStream out = new FileOutputStream(MODE)) { out.write(Integer.toString(mode).getBytes("US-ASCII")); }
            catch (Exception e) { switchingFailed = true; }
        }
        try {
            CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (!Arrays.asList(manager.getCameraIdList()).contains("1")) {
                status.setText(I18n.t("Entrée vidéo indisponible sur cet appareil.")); return;
            }
            StreamConfigurationMap map = manager.getCameraCharacteristics("1").get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) { status.setText(I18n.t("Format vidéo indisponible.")); return; }
            int targetWidth = format.equals("PAL") || format.equals("NTSC") ? 720 : (format.contains("1080") ? 1920 : 1280);
            int targetHeight = format.equals("PAL") || format.equals("NTSC") ? 480 : (format.contains("1080") ? 1080 : 720);
            Size size = sizes[0];
            long best = -1;
            for (Size candidate : sizes) {
                int w = candidate.getWidth(), h = candidate.getHeight();
                long area = (long) w * h;
                if (w <= targetWidth && h <= targetHeight && (long) h * targetWidth == (long) w * targetHeight && area > best) { size = candidate; best = area; }
            }
            android.util.Log.i("CvbsActivity", "AUX format=" + format + " preview=" + size);
            preview.getSurfaceTexture().setDefaultBufferSize(size.getWidth(), size.getHeight());
            manager.openCamera("1", new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice opened) {
                    if (!active || request != generation || !preview.isAvailable()) { opened.close(); return; }
                    camera = opened;
                    try {
                        surface = new Surface(preview.getSurfaceTexture());
                        CaptureRequest.Builder capture = opened.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        capture.addTarget(surface);
                        opened.createCaptureSession(Arrays.asList(surface), new CameraCaptureSession.StateCallback() {
                            public void onConfigured(CameraCaptureSession configured) {
                                if (!active || request != generation || camera != opened) { configured.close(); return; }
                                session = configured;
                                try {
                                    configured.setRepeatingRequest(capture.build(), null, null);
                                    if (switchingFailed) status.setText(I18n.t("Vidéo ouverte · sélection AUX non autorisée par le système"));
                                    else status.setVisibility(View.GONE);
                                } catch (CameraAccessException | IllegalStateException e) { status.setText(I18n.t("Impossible de démarrer la vidéo.")); }
                            }
                            public void onConfigureFailed(CameraCaptureSession failed) { if (request == generation) status.setText(I18n.t("Configuration vidéo impossible.")); failed.close(); }
                        }, null);
                    } catch (CameraAccessException | IllegalStateException e) { status.setText(I18n.t("Impossible de préparer la vidéo.")); closePreview(); }
                }
                public void onDisconnected(CameraDevice device) { device.close(); if (request == generation) { camera = null; status.setVisibility(View.VISIBLE); status.setText(I18n.t("Entrée vidéo déconnectée.")); } }
                public void onError(CameraDevice device, int error) { device.close(); if (request == generation) { camera = null; status.setVisibility(View.VISIBLE); status.setText(I18n.t("Entrée vidéo inaccessible (erreur ") + error + ")."); } }
            }, null);
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) { status.setText(I18n.t("Entrée vidéo inaccessible : ") + e.getMessage()); }
    }
    private void applyImageSettings() {
        android.content.SharedPreferences prefs = getSharedPreferences("cvbs_image", MODE_PRIVATE);
        preview.setScaleX(-prefs.getInt("width", 100) / 100f);
        preview.setScaleY(prefs.getInt("height", 100) / 100f);
        preview.setTranslationX(preview.getWidth() * prefs.getInt("x", 0) / 100f);
        preview.setTranslationY(preview.getHeight() * prefs.getInt("y", 0) / 100f);
    }
    private void showImageSettings() {
        android.content.SharedPreferences prefs = getSharedPreferences("cvbs_image", MODE_PRIVATE);
        android.widget.LinearLayout controls = new android.widget.LinearLayout(this);
        controls.setOrientation(android.widget.LinearLayout.VERTICAL);
        controls.setPadding(30, 8, 30, 0);
        addImageControl(controls, prefs, I18n.t("Position horizontale"), "x", -50, 50, 0);
        addImageControl(controls, prefs, I18n.t("Position verticale"), "y", -50, 50, 0);
        addImageControl(controls, prefs, I18n.t("Largeur"), "width", 50, 200, 100);
        addImageControl(controls, prefs, I18n.t("Hauteur"), "height", 50, 200, 100);
        new android.app.AlertDialog.Builder(this).setTitle(I18n.t("Ajuster l’image"))
            .setView(controls)
            .setNeutralButton(I18n.t("Réinitialiser"), (dialog, which) -> {
                prefs.edit().clear().apply(); applyImageSettings();
            })
            .setPositiveButton(I18n.t("Terminé"), null).show();
    }
    private void addImageControl(android.widget.LinearLayout parent, android.content.SharedPreferences prefs,
                                 String label, String key, int min, int max, int defaultValue) {
        TextView title = new TextView(this);
        parent.addView(title);
        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(max - min);
        int current = Math.max(min, Math.min(max, prefs.getInt(key, defaultValue)));
        bar.setProgress(current - min);
        title.setText(label + " : " + current + " %");
        parent.addView(bar);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar seek, int progress, boolean fromUser) {
                int value = progress + min;
                title.setText(label + " : " + value + " %");
                prefs.edit().putInt(key, value).apply();
                applyImageSettings();
            }
            public void onStartTrackingTouch(android.widget.SeekBar seek) { }
            public void onStopTrackingTouch(android.widget.SeekBar seek) { }
        });
    }
    private String readAuxMode() {
        try {
            Process process = new ProcessBuilder("getprop", "persist.sys.aux_mode").redirectErrorStream(true).start();
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()))) {
                String value = reader.readLine();
                return value == null || value.trim().isEmpty() ? "AHD_720P25" : value.trim();
            }
        } catch (Exception e) { return "AHD_720P25"; }
    }
    private int modeNumber(String format) {
        String[] formats = {"NTSC", "PAL", "AHD_720P25", "AHD_720P30", "TVI_720P25", "TVI_720P30", "AHD_1080P25", "AHD_1080P30", "TVI_1080P25", "TVI_1080P30", "720P50", "720P60"};
        for (int i = 0; i < formats.length; i++) if (formats[i].equals(format)) return i + 1;
        return 0;
    }
    private void closePreview() {
        generation++;
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (surface != null) { surface.release(); surface = null; }
    }
}
