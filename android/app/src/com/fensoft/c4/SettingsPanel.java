package com.fensoft.c4;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/** A stable settings shell. Refreshing a category never replaces either scroll container. */
final class SettingsPanel extends LinearLayout {
    interface Renderer {void render(String category,LinearLayout target);}
    private static final String[][] CATEGORIES={
        {"can","Liaison CAN","lucide_radio"},
        {"plugins","Plugin","lucide_layers"},
        {"vehicle","Véhicule et DBC","lucide_car_front"},
        {"favorites","Signaux favoris","lucide_star"},
        {"associations","Association","lucide_link"},
        {"appearance","Apparence","lucide_pencil"},
        {"overlays","Overlay","lucide_layers"},
        {"sources","Sources / intégrations","lucide_radio"},
        {"backup","Sauvegarde / restauration","lucide_history"},
        {"sync","Synchronisation · HA","lucide_refresh_cw"},
        {"permissions","Autorisations","lucide_shield_check"},
        {"applications","Applications","lucide_layout_grid"},
        {"voice","Vocal","lucide_settings"}
    };
    static final class State {
        String category="can";
        final Map<String,Integer> offsets=new HashMap<>();
        void restore(Bundle saved){if(saved==null)return;category=saved.getString("settings.category",category);for(String[] c:CATEGORIES)offsets.put(c[0],Math.max(0,saved.getInt("settings.offset."+c[0],0)));normalize();}
        void save(Bundle out){out.putString("settings.category",category);for(Map.Entry<String,Integer> entry:offsets.entrySet())out.putInt("settings.offset."+entry.getKey(),entry.getValue());}
        void normalize(){for(String[] c:CATEGORIES)if(c[0].equals(category))return;category="can";}
    }
    private final Activity activity;
    private final State state;
    private final Renderer renderer;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final Map<String,View> tabs=new HashMap<>();
    private String rendered;
    private int revision;
    private boolean restoring;

    SettingsPanel(Activity a,State s,Renderer r){
        super(a);activity=a;state=s;renderer=r;state.normalize();setOrientation(VERTICAL);setTag("settings-panel");
        TextView heading=SettingsUi.label(a,I18n.t("Réglages"),27,ThemeUi.current(a).text);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(20),dp(10),dp(20),dp(10));addView(heading,new LayoutParams(-1,-2));
        LinearLayout columns=new LinearLayout(a);columns.setPadding(dp(12),0,dp(12),dp(8));addView(columns,new LayoutParams(-1,0,1));
        ScrollView navigation=new ScrollView(a);navigation.setFillViewport(false);navigation.setVerticalScrollBarEnabled(false);navigation.setBackground(SettingsUi.surface(a,ThemeUi.current(a).surface,12));
        float widthDp=a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density;
        columns.addView(navigation,new LayoutParams(dp(Math.max(144,Math.min(196,widthDp*.23f))),-1));
        LinearLayout rail=new LinearLayout(a);rail.setOrientation(VERTICAL);rail.setPadding(dp(6),dp(6),dp(6),dp(6));navigation.addView(rail,new ScrollView.LayoutParams(-1,-2));
        for(String[] category:CATEGORIES){
            final String id=category[0];LinearLayout tab=new LinearLayout(a);tab.setGravity(Gravity.CENTER_VERTICAL);tab.setPadding(dp(10),0,dp(7),0);
            tab.setContentDescription(I18n.t("Catégorie : ")+I18n.t(category[1]));tab.setFocusable(true);tab.setOnClickListener(v->select(id));
            int icon=a.getResources().getIdentifier(category[2],"drawable",a.getPackageName());
            if(icon!=0){ImageView image=new ImageView(a);image.setImageResource(icon);image.setColorFilter(ThemeUi.current(a).accent);image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);LayoutParams ip=new LayoutParams(dp(20),dp(20));ip.setMargins(0,0,dp(10),0);tab.addView(image,ip);}
            TextView label=SettingsUi.label(a,I18n.t(category[1]),15,ThemeUi.current(a).text);label.setMaxLines(2);label.setGravity(Gravity.CENTER_VERTICAL);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(label,new LayoutParams(0,-1,1));
            LayoutParams tp=new LayoutParams(-1,dp(48));tp.setMargins(0,dp(2),0,dp(2));rail.addView(tab,tp);tabs.put(id,tab);
        }
        scroll=new ScrollView(a);scroll.setTag("settings-content-scroll");scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setPadding(dp(14),0,0,0);scroll.setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);scroll.setFocusable(true);
        columns.addView(scroll,new LayoutParams(0,-1,1));content=new LinearLayout(a);content.setOrientation(VERTICAL);content.setPadding(0,0,0,dp(8));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        scroll.setOnTouchListener((v,event)->{if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){revision++;restoring=false;}return false;});
        render(false);
    }
    private int dp(float value){return SettingsUi.dp(activity,value);}
    void remember(){if(rendered!=null&&!restoring&&scroll.isLaidOut())state.offsets.put(rendered,scroll.getScrollY());}
    void save(Bundle out){remember();state.save(out);}
    void refresh(){render(true);}
    private void select(String id){
        if(id.equals(state.category))return;
        remember();state.category=id;activity.getPreferences(Activity.MODE_PRIVATE).edit().putString("settings_category",id).apply();render(false);
    }
    private void render(boolean preserve){
        if(preserve)remember();final String category=state.category;final int version=++revision;
        final int offset=state.offsets.containsKey(category)?state.offsets.get(category):0;rendered=category;
        for(Map.Entry<String,View> entry:tabs.entrySet()){
            boolean selected=entry.getKey().equals(category);View tab=entry.getValue();tab.setSelected(selected);
            android.graphics.drawable.GradientDrawable bg=SettingsUi.surface(activity,selected?ThemeUi.current(activity).raised:Color.TRANSPARENT,8);if(selected)bg.setStroke(dp(1),ThemeUi.alpha(ThemeUi.current(activity).accent,130));
            tab.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ThemeUi.alpha(ThemeUi.current(activity).accent,48)),bg,SettingsUi.surface(activity,Color.WHITE,8)));
        }
        restoring=true;content.removeAllViews();renderer.render(category,content);
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener(){
            @Override public void onGlobalLayout(){scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);if(revision==version&&category.equals(state.category)&&!activity.isDestroyed()){scroll.scrollTo(0,offset);restoring=false;}}
        });
    }
}
