package com.fensoft.c4.cameratest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Exercises the production receiver, across two independently signed APKs. */
public final class CameraSecurityInstrumentation extends Instrumentation {
    private static final String TARGET = "com.fensoft.c4";
    private static final String HELPER = "com.fensoft.c4.cameraattacker";
    private static final String PERMISSION = "com.fensoft.c4.permission.INTERNAL_CAMERA";
    private Activity camera;

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    private void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private boolean closed() {
        AtomicBoolean result = new AtomicBoolean();
        runOnMainSync(() -> result.set(camera.isFinishing() || camera.isDestroyed()));
        return result.get();
    }

    private void openCamera() {
        camera = startActivitySync(new Intent().setClassName(TARGET, TARGET + ".CvbsActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("dark", "DARK 1"));
        waitForIdleSync();
        check(!closed(), "Camera must initially remain open");
    }

    private void external(String action) throws Exception {
        CountDownLatch sent = new CountDownLatch(1);
        AtomicBoolean acknowledged = new AtomicBoolean();
        getTargetContext().sendOrderedBroadcast(new Intent("camera.security.ATTACK")
                .setComponent(new ComponentName(HELPER, HELPER + ".CameraAttackReceiver"))
                .putExtra("action", action), null, new BroadcastReceiver() {
                    @Override public void onReceive(Context context, Intent intent) {
                        acknowledged.set(getResultCode() == 738 && action.equals(getResultData()));
                        sent.countDown();
                    }
                }, new Handler(Looper.getMainLooper()), 0, null, null);
        check(sent.await(5, TimeUnit.SECONDS), "External APK did not answer");
        check(acknowledged.get(), "External APK did not emit requested broadcast");
        // Broadcast delivery is asynchronous; leave a bounded observation window.
        for (int i = 0; i < 15; i++) { SystemClock.sleep(100); waitForIdleSync(); }
        check(!closed(), "External " + action + " closed the real camera activity");
    }

    private void internal(String action) {
        getTargetContext().sendBroadcast(new Intent(action).setPackage(TARGET).putExtra("dark", "DARK 2"));
        for (int i = 0; i < 30 && !closed(); i++) { SystemClock.sleep(100); waitForIdleSync(); }
        check(closed(), "Internal " + action + " did not close the real camera activity");
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        StringBuilder report = new StringBuilder();
        int failures = 0;
        // Block the receiver's navigation to MainActivity. Android may still
        // restore the configured HOME app independently of this instrumentation.
        ActivityMonitor navigation = addMonitor(TARGET + ".MainActivity", null, true);
        try {
            PackageManager packages = getTargetContext().getPackageManager();
            check(packages.checkSignatures(TARGET, HELPER) != PackageManager.SIGNATURE_MATCH,
                    "External fixture must have a different signing certificate");
            check(packages.checkPermission(PERMISSION, HELPER) == PackageManager.PERMISSION_DENIED,
                    "External fixture must not hold internal camera permission");
            for (String action : new String[]{TARGET + ".CLOSE_CAMERA", TARGET + ".DARK_CHANGED"}) {
                for (boolean trusted : new boolean[]{false, true}) {
                    String name = (trusted ? "internal accepted " : "external refused ") + action;
                    try {
                        openCamera();
                        if (trusted) internal(action); else external(action);
                        report.append("PASS ").append(name).append('\n');
                    } catch (Throwable failure) {
                        failures++;
                        report.append("FAIL ").append(name).append(": ").append(failure).append('\n');
                    } finally {
                        if (camera != null) { runOnMainSync(() -> camera.finish()); waitForIdleSync(); camera = null; }
                    }
                }
            }
        } catch (Throwable failure) {
            failures++;
            report.append("FAIL fixture: ").append(failure).append('\n');
        } finally { removeMonitor(navigation); }
        report.append("Camera security: 4 cases, ").append(failures).append(" failures\n");
        result.putString("stream", report.toString());
        finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
