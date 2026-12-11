package com.fensoft.canoramapoc;

import android.app.*;
import android.content.*;
import android.os.*;

public final class RuntimeService extends Service {
    private final Handler widgetTimer=new Handler(Looper.getMainLooper());
    private final Runnable widgetTick=new Runnable(){public void run(){CompactWidget.updateAll(RuntimeService.this);widgetTimer.postDelayed(this,1000);}};
    private android.content.SharedPreferences languagePreferences;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener languageListener=(p,key)->{if("language".equals(key)){showNotification();CompactWidget.updateAll(this);}};
    @Override public void onCreate() {
        super.onCreate(); SecondaryI18n.init(this);
        languagePreferences=getSharedPreferences("secondary_i18n",0);languagePreferences.registerOnSharedPreferenceChangeListener(languageListener);
        showNotification();
        widgetTimer.post(widgetTick);
    }
    private void showNotification(){
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(new NotificationChannel("poc","CANorama POC",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"poc"):new Notification.Builder(this);
        startForeground(1,b.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle(SecondaryI18n.t("CANorama POC actif")).setContentText(SecondaryI18n.t("Primitives graphiques / données simulées")).setContentIntent(open).build());
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);Engine.INSTANCE.refreshLanguage();showNotification();CompactWidget.updateAll(this);}
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if(intent!=null) {
            String mode=intent.getStringExtra("mode");
            if("demo".equals(mode)) Engine.INSTANCE.demo();
            if("server".equals(mode)) Engine.INSTANCE.serve();
            if("client".equals(mode)) Engine.INSTANCE.connect(intent.getStringExtra("host"));
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() { languagePreferences.unregisterOnSharedPreferenceChangeListener(languageListener); widgetTimer.removeCallbacks(widgetTick); Engine.INSTANCE.stop(); CompactWidget.updateAll(this); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
