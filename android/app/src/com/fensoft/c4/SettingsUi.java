package com.fensoft.c4;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared styling for all configuration actions, including service-owned settings. */
final class SettingsUi {
    static final String STATUS_TAG="settings-status";
    static DashboardThemes.Palette theme(Activity a){return ThemeUi.current(a);}
    static int dp(Activity a,float value){return Math.round(value*a.getResources().getDisplayMetrics().density);}
    static GradientDrawable surface(Activity a,int color,int radius){
        GradientDrawable bg=new GradientDrawable();bg.setColor(theme(a)==DashboardThemes.LEGACY||Color.alpha(color)==0?color:ThemeUi.alpha(color,255));bg.setCornerRadius(dp(a,radius));return bg;
    }
    static TextView label(Activity a,String value,int size,int color){
        TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("kern");return t;
    }
    static TextView status(Activity a,LinearLayout parent,String value){
        TextView t=label(a,I18n.message(value),16,theme(a).muted);t.setTag(STATUS_TAG);t.setLineSpacing(dp(a,3),1f);t.setPadding(0,0,0,dp(a,10));parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    static View action(Activity a,LinearLayout parent,String value,Runnable callback,boolean enabled){
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(a,16),dp(a,13),dp(a,14),dp(a,13));row.setMinimumHeight(dp(a,56));
        GradientDrawable bg=surface(a,theme(a).raised,10);bg.setStroke(dp(a,1),ThemeUi.alpha(theme(a).muted,65));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ThemeUi.alpha(theme(a).accent,48)),bg,surface(a,Color.WHITE,10)));
        TextView text=label(a,value,18,theme(a).text);text.setLineSpacing(dp(a,2),1f);text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=label(a,"›",26,theme(a).accent);arrow.setPadding(dp(a,12),0,0,0);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(arrow,new LinearLayout.LayoutParams(-2,-2));
        row.setContentDescription(value);row.setEnabled(enabled);row.setFocusable(enabled);row.setClickable(enabled);row.setAlpha(enabled?1f:0.42f);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");}});
        row.setOnClickListener(v->{if(row.isEnabled())callback.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(a,4),0,dp(a,4));parent.addView(row,lp);return row;
    }
    static View action(Activity a,LinearLayout parent,String value,Runnable callback){return action(a,parent,value,callback,true);}
    private SettingsUi(){}
}
