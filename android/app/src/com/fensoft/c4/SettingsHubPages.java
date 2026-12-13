package com.fensoft.c4;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Read-only hub projections. Only explicit row actions navigate or open Android. */
final class SettingsHubPages {
    interface Navigation { void open(String route); }
    static final class Snapshot {
        String vehicle="",connection="",homeAssistant="",versions="",permissions="";
    }
    static void family(Activity a,LinearLayout parent,String route,Navigation navigation){
        for(SettingsRoutes.Route child:SettingsRoutes.children(route))
            row(a,parent,child.id,I18n.t(child.title),"",()->navigation.open(child.id));
    }
    static void overview(Activity a,LinearLayout parent,Snapshot snapshot,Navigation navigation){
        row(a,parent,"overview-vehicle",I18n.t("Véhicule et DBC"),snapshot.vehicle,()->navigation.open("vehicle"));
        row(a,parent,"overview-connection",I18n.t("Liaison CAN"),snapshot.connection,()->navigation.open("can"));
        row(a,parent,"overview-ha",I18n.t("Home Assistant"),snapshot.homeAssistant,()->navigation.open("sync"));
        row(a,parent,"overview-updates",I18n.t("Mises à jour"),snapshot.versions,()->navigation.open("updates"));
        row(a,parent,"overview-permissions",I18n.t("Autorisations"),snapshot.permissions,()->navigation.open("permissions"));
    }
    static void refresh(View root,Snapshot snapshot){
        value(root,"overview-vehicle",snapshot.vehicle);value(root,"overview-connection",snapshot.connection);
        value(root,"overview-ha",snapshot.homeAssistant);value(root,"overview-updates",snapshot.versions);
        value(root,"overview-permissions",snapshot.permissions);
    }
    static void refreshUpdates(View root,String android,String esp){value(root,"update-summary-android",android);value(root,"update-summary-esp",esp);}
    static void row(Activity a,LinearLayout parent,String id,String title,String subtitle,Runnable action){
        LinearLayout row=new LinearLayout(a);row.setTag("settings-route-"+id);row.setGravity(Gravity.CENTER_VERTICAL);
        boolean brief=id.startsWith("overview-");
        row.setMinimumHeight(SettingsUi.dp(a,brief?56:64));row.setPadding(SettingsUi.dp(a,14),SettingsUi.dp(a,brief?6:10),SettingsUi.dp(a,14),SettingsUi.dp(a,brief?6:10));
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ThemeUi.alpha(ThemeUi.current(a).accent,48)),SettingsUi.surface(a,ThemeUi.current(a).surface,8),null));
        LinearLayout text=new LinearLayout(a);text.setOrientation(LinearLayout.VERTICAL);
        TextView label=SettingsUi.label(a,title,brief?17:18,ThemeUi.current(a).text);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);text.addView(label,new LinearLayout.LayoutParams(-1,-2));
        if(!subtitle.isEmpty()||id.startsWith("overview-")||id.startsWith("update-summary-")){
            TextView detail=SettingsUi.label(a,subtitle,14,ThemeUi.current(a).muted);detail.setTag("settings-value-"+id);detail.setMinLines(brief?1:2);detail.setMaxLines(brief?1:2);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(detail,new LinearLayout.LayoutParams(-1,-2));
        }
        row.addView(text,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=SettingsUi.label(a,"›",26,ThemeUi.current(a).accent);arrow.setPadding(SettingsUi.dp(a,10),0,0,0);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(arrow);
        row.setFocusable(true);row.setClickable(true);row.setContentDescription(title+(subtitle.isEmpty()?"":" · "+subtitle));row.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=SettingsUi.dp(a,brief?4:6);parent.addView(row,lp);
    }
    private static void value(View root,String id,String text){View found=root.findViewWithTag("settings-value-"+id);if(found instanceof TextView){TextView v=(TextView)found;if(!v.getText().toString().equals(text)){v.setText(text);View row=root.findViewWithTag("settings-route-"+id);if(row instanceof LinearLayout){View labels=((LinearLayout)row).getChildAt(0);if(labels instanceof LinearLayout&&((LinearLayout)labels).getChildAt(0) instanceof TextView)row.setContentDescription(((TextView)((LinearLayout)labels).getChildAt(0)).getText()+" · "+text);}}}}
    static String version(Activity a){try{PackageInfo p=a.getPackageManager().getPackageInfo(a.getPackageName(),0);return p.versionName;}catch(PackageManager.NameNotFoundException e){return "—";}}
    static String permissionSummary(Activity a){
        int missing=0;if(a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)missing++;
        if(!Settings.canDrawOverlays(a))missing++;if(!Settings.System.canWrite(a))missing++;
        String listeners=Settings.Secure.getString(a.getContentResolver(),"enabled_notification_listeners");
        if(listeners==null||!listeners.contains(a.getPackageName()+"/"))missing++;
        return missing==0?I18n.t("Autorisations disponibles"):String.format(I18n.locale(),I18n.t("%d accès optionnel(s) à configurer"),missing);
    }
    static void about(Activity a,LinearLayout parent){
        String version=version(a);String code="";try{code=" · "+a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionCode;}catch(PackageManager.NameNotFoundException ignored){}SettingsUi.status(a,parent,"CANorama "+version+code);
        boolean debug=(a.getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0;
        SettingsUi.status(a,parent,debug?I18n.t("Version de développement"):I18n.t("Version de production"));
        SettingsUi.action(a,parent,I18n.t("Projet GitHub"),()->link(a,"https://github.com/fensoft/CANorama"));
        SettingsUi.action(a,parent,I18n.t("Notes de version"),()->link(a,"https://github.com/fensoft/CANorama/releases/tag/v"+version));
        SettingsUi.action(a,parent,I18n.t("Confidentialité"),()->link(a,"https://github.com/fensoft/CANorama/blob/main/android/app/PRIVACY.md"));
    }
    private static void link(Activity a,String url){try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(RuntimeException e){Toast.makeText(a,I18n.t("Aucune application pour ouvrir ce lien"),Toast.LENGTH_LONG).show();}}
    private SettingsHubPages(){}
}
