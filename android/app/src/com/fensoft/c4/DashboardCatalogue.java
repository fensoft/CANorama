package com.fensoft.c4;

import android.app.*;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Visual model chooser; isolated illustrative previews never save or create operational windows. */
final class DashboardCatalogue {
    static void show(Activity a,boolean overlay,DashboardEditor.Chosen selected){
        DashboardThemes.Palette t=ThemeUi.current(a);Dialog dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root=column(a);root.setPadding(dp(a,20),dp(a,14),dp(a,20),dp(a,12));root.setContentDescription(overlay?I18n.t("Catalogue d’overlays"):I18n.t("Catalogue de widgets"));
        TextView heading=text(a,overlay?I18n.t("Ajouter un overlay"):I18n.t("Ajouter un widget"),24,t.text);heading.setTypeface(null,Typeface.BOLD);root.addView(heading);
        TextView hint=text(a,overlay?I18n.t("Une superposition, un signal, vos réglages."):I18n.t("Choisissez votre instrument, puis personnalisez-le."),14,t.muted);hint.setPadding(0,dp(a,5),0,dp(a,12));root.addView(hint);
        EditText search=new EditText(a);search.setSingleLine(true);search.setTextSize(16);search.setTextColor(t.text);search.setHintTextColor(t.muted);search.setHint(I18n.t("Rechercher un modèle…"));search.setContentDescription(I18n.t("Rechercher un modèle"));search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);search.setBackground(SettingsUi.surface(a,t.raised,9));search.setPadding(dp(a,14),0,dp(a,14),0);root.addView(search,new LinearLayout.LayoutParams(-1,dp(a,44)));
        TextView count=text(a,"",12,t.muted);count.setPadding(0,dp(a,8),0,dp(a,2));root.addView(count);
        ScrollView scroll=new ScrollView(a);LinearLayout cards=column(a);cards.setPadding(0,dp(a,6),0,dp(a,8));scroll.addView(cards);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=new LinearLayout(a);footer.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);root.addView(footer,new LinearLayout.LayoutParams(-1,dp(a,52)));Button cancel=new Button(a);cancel.setText(I18n.t("Annuler"));cancel.setAllCaps(false);cancel.setTextColor(t.text);cancel.setBackground(SettingsUi.surface(a,t.raised,9));cancel.setOnClickListener(v->dialog.dismiss());footer.addView(cancel,new LinearLayout.LayoutParams(dp(a,124),dp(a,42)));
        List<DashboardLayout.Type> all=new ArrayList<>();if(overlay)for(String id:DashboardLayout.OVERLAYS)all.add(DashboardLayout.type(id));else Collections.addAll(all,DashboardLayout.TYPES);
        int widthDp=(int)(a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density);boolean landscape=a.getResources().getDisplayMetrics().widthPixels>a.getResources().getDisplayMetrics().heightPixels;int columns=overlay?1:landscape?(widthDp>=720?3:2):1;
        DashboardValues values=new DashboardValues(a);
        Runnable filter=()->{
            cards.removeAllViews();String query=normalize(search.getText().toString()),group="";LinearLayout row=null;int used=0,total=0;
            for(DashboardLayout.Type type:all){if(!normalize(I18n.t(type.name)+" "+I18n.t(type.group)).contains(query))continue;String category=overlay&&Arrays.asList("radar","volume","brightness").contains(type.id)?I18n.t("Les essentiels"):type.group;
                if(!group.equals(category)){if(row!=null)pad(a,row,used,columns);group=category;TextView caption=text(a,I18n.t(group),13,t.muted);caption.setPadding(dp(a,4),dp(a,14),0,dp(a,7));cards.addView(caption);row=null;used=0;}
                if(row==null||used==columns){row=new LinearLayout(a);cards.addView(row,new LinearLayout.LayoutParams(-1,-2));used=0;}
                LinearLayout card=new LinearLayout(a);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(a,10),dp(a,overlay?8:12),dp(a,10),dp(a,overlay?8:12));android.graphics.drawable.GradientDrawable background=SettingsUi.surface(a,t.surface,12);background.setStroke(dp(a,1),ThemeUi.alpha(t.muted,50));card.setBackground(background);card.setMinimumHeight(dp(a,overlay?76:100));card.setContentDescription(I18n.t(type.name));card.setFocusable(true);card.setOnClickListener(v->{dialog.dismiss();selected.select(DashboardLayout.create(type.id));});
                DashboardLayout.Item example=DashboardLayout.create(type.id);example.title="";DashboardTile preview=new DashboardTile(a,example);preview.overlay(overlay);preview.thumbnail(true);preview.setFocusable(false);preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);preview.update(DashboardValues.example(values,example));card.addView(preview,new LinearLayout.LayoutParams(dp(a,overlay?54:70),dp(a,overlay?54:70)));
                LinearLayout labels=column(a);labels.setPadding(dp(a,10),0,0,0);card.addView(labels,new LinearLayout.LayoutParams(0,-2,1));TextView name=text(a,I18n.t(type.name),15,t.text);name.setTypeface(null,Typeface.BOLD);name.setMaxLines(overlay?1:2);name.setEllipsize(TextUtils.TruncateAt.END);labels.addView(name);TextView description=text(a,description(type,overlay),12,t.muted);description.setPadding(0,dp(a,5),0,0);description.setMaxLines(overlay?1:2);description.setEllipsize(TextUtils.TruncateAt.END);labels.addView(description);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(a,4),dp(a,4),dp(a,4),dp(a,4));row.addView(card,lp);used++;total++;
            }
            if(row!=null)pad(a,row,used,columns);count.setText(total+I18n.t(" modèle")+(total==1?"":"s")+I18n.t(" · exemples visuels"));if(total==0){TextView empty=text(a,I18n.t("Aucun modèle correspondant"),16,t.muted);empty.setPadding(0,dp(a,24),0,0);cards.addView(empty);}
        };
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){filter.run();}public void afterTextChanged(Editable e){}});filter.run();dialog.setContentView(root);
        Application.ActivityLifecycleCallbacks owner=new Application.ActivityLifecycleCallbacks(){public void onActivityDestroyed(Activity activity){if(activity==a)dialog.dismiss();}public void onActivityCreated(Activity activity,Bundle b){}public void onActivityStarted(Activity activity){}public void onActivityResumed(Activity activity){}public void onActivityPaused(Activity activity){}public void onActivityStopped(Activity activity){}public void onActivitySaveInstanceState(Activity activity,Bundle b){}};
        dialog.setOnDismissListener(d->a.getApplication().unregisterActivityLifecycleCallbacks(owner));if(a.isDestroyed()||a.isFinishing())return;dialog.getWindow().setBackgroundDrawable(SettingsUi.surface(a,t.background,18));dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);dialog.show();UiNavigation.track(dialog);a.getApplication().registerActivityLifecycleCallbacks(owner);dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-dp(a,24),dp(a,1060)),Math.min(a.getResources().getDisplayMetrics().heightPixels-dp(a,24),dp(a,680)));
    }
    private static String description(DashboardLayout.Type type,boolean overlay){if(overlay){if(type.id.equals("radar"))return I18n.t("Six capteurs · marche arrière");if(type.id.equals("volume")||type.id.equals("brightness"))return I18n.t("Bandeau · au changement");return I18n.t(DashboardEditor.TRIGGER_NAMES[DashboardEditor.index(DashboardEditor.TRIGGERS,DashboardLayout.create(type.id).trigger)]);}return type.w+" × "+type.h+I18n.t(" cases · ")+I18n.t(type.group);}
    private static String normalize(String s){return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.FRANCE);}
    private static void pad(Activity a,LinearLayout row,int used,int columns){for(int n=used;n<columns;n++)row.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));}
    private static int dp(Activity a,float value){return SettingsUi.dp(a,value);}
    private static LinearLayout column(Activity a){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private static TextView text(Activity a,String value,int size,int color){return SettingsUi.label(a,value,size,color);}
    private DashboardCatalogue(){}
}
