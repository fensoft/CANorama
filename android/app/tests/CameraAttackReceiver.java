package com.fensoft.c4.cameraattacker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Separate UID and certificate: setPackage alone must not authorize this sender. */
public final class CameraAttackReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent request) {
        String action = request.getStringExtra("action");
        if (!"com.fensoft.c4.CLOSE_CAMERA".equals(action)
                && !"com.fensoft.c4.DARK_CHANGED".equals(action)) return;
        context.sendBroadcast(new Intent(action).setPackage("com.fensoft.c4").putExtra("dark", "DARK 2"));
        setResult(738, action, null);
    }
}
