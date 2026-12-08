package com.fensoft.c4;

import android.app.Notification;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** System-bound only; access must be enabled manually in Android settings. */
public final class CockpitNotificationListener extends NotificationListenerService {
    private static volatile CockpitNotificationListener connected;
    public void onListenerConnected() {
        connected = this;
        refreshActive();
    }
    public void onListenerDisconnected() {
        connected = null;
        CockpitAndroidEvents.get(this).notifications.clear();
    }
    public void onDestroy() {
        if (connected == this)
            connected = null;
        CockpitAndroidEvents.get(this).notifications.clear();
        super.onDestroy();
    }
    public void onNotificationPosted(StatusBarNotification sbn) {
        accept(sbn);
    }
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null)
            CockpitAndroidEvents.get(this).notifications.remove(sbn.getKey());
    }
    static void refreshActive() {
        CockpitNotificationListener service = connected;
        if (service == null)
            return;
        CockpitAndroidEvents events = CockpitAndroidEvents.get(service);
        if (!events.enabled()) {
            events.notifications.clear();
            return;
        }
        try {
            StatusBarNotification[] all = service.getActiveNotifications();
            // Full replacement also handles missed removal callbacks after process suspension.
            events.notifications.clear();
            if (all != null)
                for (StatusBarNotification item : all) service.accept(item);
        } catch (RuntimeException unavailable) {
            events.notifications.clear();
        }
    }
    private void accept(StatusBarNotification sbn) {
        CockpitAndroidEvents events = CockpitAndroidEvents.get(this);
        if (!events.enabled() || sbn == null)
            return;
        Notification notification = sbn.getNotification();
        if (notification == null || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0)
            return;
        String category = notification.category;
        if (!Notification.CATEGORY_TRANSPORT.equals(category) && !Notification.CATEGORY_CALL.equals(category)
            && !Notification.CATEGORY_NAVIGATION.equals(category)) {
            events.notifications.remove(sbn.getKey());
            return;
        }
        Bundle extras = notification.extras;
        String title = "", text = "";
        if (extras != null) {
            title = CockpitAndroidEvents.string(extras.getCharSequence(Notification.EXTRA_TITLE));
            text = CockpitAndroidEvents.string(extras.getCharSequence(Notification.EXTRA_TEXT));
        }
        events.notifications.put(
            sbn.getKey(), sbn.getPackageName(), category, title, text, SystemClock.elapsedRealtime());
    }
}
