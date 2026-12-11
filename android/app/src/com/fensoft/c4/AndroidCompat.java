package com.fensoft.c4;

import android.app.Notification;
import android.content.ClipData;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.WindowManager;

/** Version-gated fallbacks required by Android 6/7 autoradios (minSdk 23). */
final class AndroidCompat {
    @SuppressWarnings("deprecation") // TYPE_PHONE is required before API 26.
    static int overlayType(){
        return Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
    }

    @SuppressWarnings("deprecation") // startDragAndDrop was introduced in API 24.
    static boolean startDrag(View view,ClipData clip,View.DragShadowBuilder shadow,Object state){
        return Build.VERSION.SDK_INT>=24?view.startDragAndDrop(clip,shadow,state,0):view.startDrag(clip,shadow,state,0);
    }

    @SuppressWarnings("deprecation") // Notification channels were introduced in API 26.
    static Notification.Builder notification(Context context,String channel){
        return Build.VERSION.SDK_INT>=26?new Notification.Builder(context,channel):new Notification.Builder(context);
    }

    private AndroidCompat(){}
}
