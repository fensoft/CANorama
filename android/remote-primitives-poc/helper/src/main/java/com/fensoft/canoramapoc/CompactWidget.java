package com.fensoft.canoramapoc;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.widget.RemoteViews;
import org.json.JSONObject;

/** Ordinary mobile widget: discoverable by compatible Android Auto widget hosts. */
public final class CompactWidget extends AppWidgetProvider {
    private static final String ACTION="com.fensoft.canoramapoc.WIDGET_ACTION";
    static int[] ids(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,CompactWidget.class)); }
    static RemoteViews views(Context c) {
        SecondaryI18n.init(c); Engine e=Engine.INSTANCE; Scene s=e.scene; boolean stale=e.stale();
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget_compact);
        JSONObject value=s.items.get("value"),hint=s.items.get("hint"),pause=s.items.get("pauseLabel");
        v.setTextViewText(R.id.widget_value,stale||value==null?"—":value.optString("text","—"));
        v.setTextViewText(R.id.widget_status,stale?SecondaryI18n.t("SIMULE · liaison absente/périmée"):SecondaryI18n.t("SIMULE · ")+(hint==null?SecondaryI18n.t("Connecté"):hint.optString("text")));
        v.setTextViewText(R.id.widget_pause,pause==null?SecondaryI18n.t("Pause"):pause.optString("text",SecondaryI18n.t("Pause")));
        v.setTextViewText(R.id.widget_reset,SecondaryI18n.t("Reset")); setAction(c,v,R.id.widget_pause,"pause"); setAction(c,v,R.id.widget_reset,"reset");
        v.setBoolean(R.id.widget_pause,"setEnabled",!stale); v.setBoolean(R.id.widget_reset,"setEnabled",!stale);
        return v;
    }
    private static void setAction(Context c,RemoteViews views,int viewId,String id) {
        Intent i=new Intent(c,CompactWidget.class).setAction(ACTION).putExtra("id",id);
        views.setOnClickPendingIntent(viewId,PendingIntent.getBroadcast(c,viewId,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
    }
    static void updateAll(Context c) {
        int[] ids=ids(c); if(ids.length!=0)AppWidgetManager.getInstance(c).updateAppWidget(ids,views(c));
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids) { updateAll(c); }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager manager,int id,Bundle options) { updateAll(c); }
    @Override public void onReceive(Context c,Intent intent) {
        super.onReceive(c,intent);
        if(ACTION.equals(intent.getAction()))Engine.INSTANCE.action(intent.getStringExtra("id"),"widget");
    }
}
