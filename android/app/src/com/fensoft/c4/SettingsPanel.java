package com.fensoft.c4;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/** Persistent navigation chrome. Only explicit navigation/refresh renders a route. */
final class SettingsPanel extends LinearLayout {
    interface Renderer { void render(String category,LinearLayout target); }
    static final class State {
        String category="overview";
        final Map<String,Integer> offsets=new HashMap<>();
        final Map<String,Bundle> drafts=new HashMap<>();
        final Map<String,String> focus=new HashMap<>();
        void restore(Bundle saved){
            if(saved==null)return;
            category=saved.getString("settings.category",category);
            for(SettingsRoutes.Route route:SettingsRoutes.all()){
                offsets.put(route.id,Math.max(0,saved.getInt("settings.offset."+route.id,0)));
                Bundle draft=saved.getBundle("settings.draft."+route.id);if(draft!=null)drafts.put(route.id,draft);
                String path=saved.getString("settings.focus."+route.id);if(path!=null)focus.put(route.id,path);
            }
            if("backup".equals(category)&&!saved.containsKey("settings.offset.backup_save"))offsets.put("backup_save",Math.max(0,saved.getInt("settings.offset.backup",0)));
            normalize();
        }
        void save(Bundle out){
            out.putString("settings.category",category);
            for(Map.Entry<String,Integer> e:offsets.entrySet())out.putInt("settings.offset."+e.getKey(),e.getValue());
            for(Map.Entry<String,Bundle> e:drafts.entrySet())out.putBundle("settings.draft."+e.getKey(),e.getValue());
            for(Map.Entry<String,String> e:focus.entrySet())out.putString("settings.focus."+e.getKey(),e.getValue());
        }
        void normalize(){category=SettingsRoutes.normalize(category);}
    }
    private final Activity activity;
    private final State state;
    private final Renderer renderer;
    private final ScrollView scroll;
    private final LinearLayout content,searchResults;
    private final EditText search;
    private final TextView title,back;
    private final Map<String,View> tabs=new HashMap<>();
    private LinearLayout currentPage;
    private String rendered;
    private int revision;
    private boolean restoring,searching;

    SettingsPanel(Activity a,State s,Renderer r){
        super(a);activity=a;state=s;renderer=r;state.normalize();setOrientation(VERTICAL);setTag("settings-panel");setFocusableInTouchMode(true);requestFocus();
        float widthDp=a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density;
        float railWidth=Math.max(144,Math.min(240,Math.min(196,widthDp*.23f)*Math.max(1f,Math.min(1.25f,a.getResources().getConfiguration().fontScale))));
        LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(12),0,dp(20),0);addView(top,new LayoutParams(-1,dp(56)));
        TextView heading=SettingsUi.label(a,I18n.t("Réglages"),22,ThemeUi.current(a).text);
        heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(8),0,dp(8),0);top.addView(heading,new LayoutParams(dp(railWidth),-2));
        search=new EditText(a);search.setTag("settings-search");search.setSingleLine(true);search.setTextSize(17);search.setTextColor(ThemeUi.current(a).text);search.setHintTextColor(ThemeUi.current(a).muted);
        search.setHint(I18n.t("Rechercher dans les réglages"));search.setContentDescription(I18n.t("Rechercher dans les réglages"));search.setMinHeight(dp(48));
        LayoutParams sp=new LayoutParams(0,-2,1);sp.leftMargin=dp(14);top.addView(search,sp);
        LinearLayout columns=new LinearLayout(a);columns.setPadding(dp(12),0,dp(12),dp(8));addView(columns,new LayoutParams(-1,0,1));
        ScrollView navigation=new ScrollView(a);navigation.setVerticalScrollBarEnabled(false);navigation.setBackground(SettingsUi.surface(a,ThemeUi.current(a).surface,12));
        columns.addView(navigation,new LayoutParams(dp(railWidth),-1));
        LinearLayout rail=new LinearLayout(a);rail.setTag("settings-rail");rail.setOrientation(VERTICAL);rail.setPadding(dp(6),dp(6),dp(6),dp(6));navigation.addView(rail,new ScrollView.LayoutParams(-1,-2));
        for(SettingsRoutes.Route route:SettingsRoutes.rail()){
            LinearLayout tab=new LinearLayout(a);tab.setTag("settings-nav-"+route.id);tab.setGravity(Gravity.CENTER_VERTICAL);tab.setPadding(dp(10),dp(8),dp(7),dp(8));tab.setMinimumHeight(dp(48));
            tab.setContentDescription(I18n.t("Catégorie : ")+I18n.t(route.title));tab.setFocusable(true);tab.setOnClickListener(v->navigate(route.id));
            int icon=a.getResources().getIdentifier(route.icon,"drawable",a.getPackageName());
            if(icon!=0){ImageView image=new ImageView(a);image.setImageResource(icon);image.setColorFilter(ThemeUi.current(a).accent);image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);LayoutParams ip=new LayoutParams(dp(20),dp(20));ip.setMargins(0,0,dp(10),0);tab.addView(image,ip);}
            TextView label=SettingsUi.label(a,I18n.t(route.title),16,ThemeUi.current(a).text);label.setGravity(Gravity.CENTER_VERTICAL);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(label,new LayoutParams(0,-2,1));
            LayoutParams tp=new LayoutParams(-1,-2);tp.setMargins(0,dp(1),0,dp(1));rail.addView(tab,tp);tabs.put(route.id,tab);
        }
        LinearLayout detail=new LinearLayout(a);detail.setOrientation(VERTICAL);detail.setPadding(dp(14),0,0,0);columns.addView(detail,new LayoutParams(0,-1,1));
        LinearLayout header=new LinearLayout(a);header.setGravity(Gravity.CENTER_VERTICAL);detail.addView(header,new LayoutParams(-1,-2));
        back=SettingsUi.label(a,I18n.t("Retour"),17,ThemeUi.current(a).accent);back.setTag("settings-route-back");back.setGravity(Gravity.CENTER);back.setPadding(dp(8),dp(8),dp(12),dp(8));back.setMinHeight(dp(48));back.setMinWidth(dp(64));back.setFocusable(true);back.setContentDescription(I18n.t("Retour"));back.setOnClickListener(v->activity.onBackPressed());header.addView(back,new LayoutParams(-2,-2));
        title=SettingsUi.label(a,"",23,ThemeUi.current(a).text);title.setTag("settings-route-title");title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(8),dp(8),0,dp(8));header.addView(title,new LayoutParams(0,-2,1));
        scroll=new ScrollView(a);scroll.setTag("settings-content-scroll");scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);scroll.setFocusable(true);detail.addView(scroll,new LayoutParams(-1,0,1));
        content=new LinearLayout(a);content.setOrientation(VERTICAL);content.setPadding(0,0,0,dp(8));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        searchResults=new LinearLayout(a);searchResults.setOrientation(VERTICAL);searchResults.setTag("settings-search-results");
        scroll.setOnTouchListener((v,event)->{if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){revision++;restoring=false;}return false;});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){updateSearch();}public void afterTextChanged(Editable s){}});
        render();
    }
    private int dp(float value){return SettingsUi.dp(activity,value);}
    void remember(){
        if(rendered==null)return;
        if(!restoring&&!searching&&scroll.isLaidOut())state.offsets.put(rendered,scroll.getScrollY());
        LinearLayout page=currentPage;if(page==null)return;
        Bundle draft=new Bundle();capture(page,"root",draft,rendered);state.drafts.put(rendered,draft);
    }
    void save(Bundle out){remember();state.save(out);}
    /** Explicit content change only; live statuses must update their existing views in place. */
    void refresh(){remember();render();}
    void navigate(String id){
        String route=SettingsRoutes.normalize(id);remember();
        boolean same=route.equals(state.category);state.category=route;
        activity.getPreferences(Activity.MODE_PRIVATE).edit().putString("settings_category",route).apply();
        search.setText("");search.clearFocus();
        if(!same)render();
    }
    boolean back(){
        if(searching){search.setText("");search.clearFocus();return true;}
        String parent=SettingsRoutes.parent(state.category);if(parent==null)return false;
        navigate(parent);return true;
    }
    private void render(){
        final String category=state.category;final int version=++revision;
        final int offset=state.offsets.containsKey(category)?state.offsets.get(category):0;rendered=category;
        title.setText(I18n.t(SettingsRoutes.get(category).title));back.setVisibility(SettingsRoutes.parent(category)==null?GONE:VISIBLE);
        String family=SettingsRoutes.family(category);
        for(Map.Entry<String,View> entry:tabs.entrySet()){
            boolean selected=entry.getKey().equals(family);View tab=entry.getValue();tab.setSelected(selected);
            android.graphics.drawable.GradientDrawable bg=SettingsUi.surface(activity,selected?ThemeUi.current(activity).raised:Color.TRANSPARENT,8);if(selected)bg.setStroke(dp(1),ThemeUi.alpha(ThemeUi.current(activity).accent,130));
            tab.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ThemeUi.alpha(ThemeUi.current(activity).accent,48)),bg,SettingsUi.surface(activity,Color.WHITE,8)));
        }
        restoring=true;
        content.removeAllViews();
        LinearLayout page=new LinearLayout(activity);page.setOrientation(VERTICAL);renderer.render(category,page);currentPage=page;restoreDraft(page,"root",state.drafts.get(category));
        content.addView(page,new LayoutParams(-1,-2));content.addView(searchResults,new LayoutParams(-1,-2));
        final LinearLayout currentPage=page;
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener(){
            @Override public void onGlobalLayout(){
                scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                if(revision==version&&category.equals(state.category)&&!activity.isDestroyed()){
                    if(!searching){restoreFocus(currentPage,"root",state.focus.get(category));scroll.scrollTo(0,offset);}restoring=false;
                }
            }
        });
        updateSearch();
    }
    private void updateSearch(){
        boolean active=search.getText().toString().trim().length()>0;
        if(active&&!searching)remember();
        boolean wasSearching=searching;searching=active;
        LinearLayout page=currentPage;if(page!=null)page.setVisibility(active?GONE:VISIBLE);
        searchResults.setVisibility(active?VISIBLE:GONE);searchResults.removeAllViews();
        if(!active){if(wasSearching){final int offset=state.offsets.containsKey(state.category)?state.offsets.get(state.category):0;scroll.post(()->{if(!searching)scroll.scrollTo(0,offset);});}return;}
        for(SettingsRoutes.Route route:SettingsRoutes.search(search.getText().toString(),I18n::t)){
            String path=route.parent==null?"":I18n.t(SettingsRoutes.get(route.parent).title);
            TextView result=SettingsUi.label(activity,I18n.t(route.title)+(path.isEmpty()?"":"\n"+path),18,ThemeUi.current(activity).text);result.setTag("settings-search-"+route.id);result.setMinHeight(dp(48));result.setGravity(Gravity.CENTER_VERTICAL);result.setPadding(dp(12),dp(10),dp(12),dp(10));result.setFocusable(true);result.setOnClickListener(v->navigate(route.id));searchResults.addView(result,new LayoutParams(-1,-2));
        }
        if(searchResults.getChildCount()==0)searchResults.addView(SettingsUi.label(activity,I18n.t("Aucun résultat"),18,ThemeUi.current(activity).text));
        scroll.scrollTo(0,0);
    }
    private void capture(View view,String path,Bundle draft,String route){
        String key=draftKey(view,path);
        if(view.isFocused())state.focus.put(route,key);
        if(view instanceof EditText){
            EditText field=(EditText)view;draft.putString(key,field.getText().toString());
            draft.putInt(key+".start",field.getSelectionStart());draft.putInt(key+".end",field.getSelectionEnd());
        }
        if(view instanceof Spinner&&hasStableKey(view))draft.putInt(key+".selection",((Spinner)view).getSelectedItemPosition());
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)capture(group.getChildAt(i),path+"/"+i,draft,route);}
    }
    private void restoreDraft(View view,String path,Bundle draft){
        if(draft==null)return;
        String key=draftKey(view,path);
        if(view instanceof EditText&&draft.containsKey(key)){
            EditText field=(EditText)view;String value=draft.getString(key,"");if(!value.equals(field.getText().toString()))field.setText(value);
            int start=draft.getInt(key+".start",value.length()),end=draft.getInt(key+".end",start);field.setSelection(Math.max(0,Math.min(start,value.length())),Math.max(0,Math.min(end,value.length())));
        }
        if(view instanceof Spinner&&hasStableKey(view)&&draft.containsKey(key+".selection")){
            Spinner spinner=(Spinner)view;int selection=draft.getInt(key+".selection",0);
            if(selection>=0&&selection<spinner.getCount()&&selection!=spinner.getSelectedItemPosition())spinner.setSelection(selection);
        }
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)restoreDraft(group.getChildAt(i),path+"/"+i,draft);}
    }
    private void restoreFocus(View view,String path,String focused){
        if(draftKey(view,path).equals(focused)){view.requestFocus();return;}
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)restoreFocus(group.getChildAt(i),path+"/"+i,focused);}
    }
    private static boolean hasStableKey(View view){return view.getId()!=View.NO_ID||view.getTag() instanceof String;}
    private static String draftKey(View view,String path){if(view.getId()!=View.NO_ID)return "id:"+view.getId();if(view.getTag() instanceof String)return "tag:"+view.getTag();return path;}
}
