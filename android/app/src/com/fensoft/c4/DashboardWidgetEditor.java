package com.fensoft.c4;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Shared preview-first widget/overlay editor. Only Save hands the draft to its owner. */
final class DashboardWidgetEditor {
    private final Activity a;private final DashboardLayout.Item draft;private final DashboardEditor.Saved save;private final Runnable delete;
    private final DashboardThemes.Palette theme;private final Dialog dialog;private final Handler handler=new Handler();
    private final LinearLayout[] pages=new LinearLayout[3];private final ScrollView[] scrolls=new ScrollView[3];private final TextView[] tabs=new TextView[3];
    private final LinearLayout root,rangeGroup,textGroup,decimalGroup;private final TextView error;private final Preview preview;private final PlacementMap map;
    private final EditText title,unit,min,max,on,off,threshold;private final Spinner renderer,decimals,width,height,column,row,dashboardPage;private final org.json.JSONArray dashboardPages;private final Switch enabled;
    private final boolean overlay;private final Spinner trigger;private final EditText seconds;private final SeekBar overlaySize;
    private final LinearLayout durationGroup,triggerSourceGroup;private final TextView scaleCaption;private final ArrayList<TextView> anchors=new ArrayList<>();private boolean ready;
    private final ArrayList<View> swatches=new ArrayList<>();
    private final int[] colors={0,0xff38d9cf,0xff60a5fa,0xff4ade80,0xfffbbf24,0xfff87171,0xffc084fc,Color.WHITE};
    private final String[] colorNames={"Accent du thème","Turquoise","Bleu","Vert","Ambre","Rouge","Violet","Blanc"};
    private boolean observing;
    private final Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
        public void onActivityDestroyed(Activity owner){if(owner==a){stop();dialog.dismiss();}}
        public void onActivityCreated(Activity owner,android.os.Bundle state){}public void onActivityStarted(Activity owner){}public void onActivityResumed(Activity owner){}public void onActivityPaused(Activity owner){}public void onActivityStopped(Activity owner){}public void onActivitySaveInstanceState(Activity owner,android.os.Bundle state){}
    };
    private final Runnable live=new Runnable(){public void run(){if(a.isDestroyed()||a.isFinishing()){stop();dialog.dismiss();return;}if(!dialog.isShowing())return;refresh();handler.postDelayed(this,500);}};

    static void show(Activity a,DashboardLayout.Item original,boolean overlay,boolean fresh,DashboardEditor.Saved save,Runnable delete){new DashboardWidgetEditor(a,original,overlay,fresh,save,delete).open();}
    private DashboardWidgetEditor(Activity activity,DashboardLayout.Item original,boolean overlay,boolean fresh,DashboardEditor.Saved save,Runnable delete){
        a=activity;draft=original.copy();dashboardPages=DashboardPages.load(a);this.overlay=overlay;this.save=save;this.delete=delete;theme=ThemeUi.current(a);
        boolean wide=a.getResources().getDisplayMetrics().widthPixels>a.getResources().getDisplayMetrics().heightPixels;
        dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);dialog.setCanceledOnTouchOutside(false);
        root=vertical();root.setTag(overlay?"overlay-editor":"widget-editor");root.setPadding(dp(18),dp(12),dp(18),dp(8));
        LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);root.addView(heading,new LinearLayout.LayoutParams(-1,dp(58)));
        TextView icon=label("▦",26,theme.accent);icon.setGravity(Gravity.CENTER);icon.setBackground(surface(theme.raised,12));heading.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout headingText=vertical();headingText.setPadding(dp(12),0,dp(8),0);heading.addView(headingText,new LinearLayout.LayoutParams(0,-2,1));
        TextView name=label(overlay?(fresh?"Nouvel overlay":"Configurer l’overlay"):(fresh?"Nouveau widget":"Configurer le widget"),wide?22:18,theme.text);name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);name.setTypeface(null,Typeface.BOLD);headingText.addView(name);TextView subtitle=label(DashboardLayout.type(draft.type).name+(overlay?"  ·  Superposition":"  ·  Tableau de bord"),13,theme.muted);subtitle.setSingleLine(true);subtitle.setEllipsize(TextUtils.TruncateAt.END);headingText.addView(subtitle);
        enabled=new Switch(a);enabled.setText(wide?"Activé  ":"");enabled.setTextColor(theme.text);enabled.setTextSize(14);enabled.setContentDescription(overlay?"Overlay activé":"Widget activé");enabled.setChecked(draft.enabled);heading.addView(enabled);
        LinearLayout body=new LinearLayout(a);
        body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);body.setPadding(0,dp(10),0,dp(10));root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        preview=new Preview();LinearLayout.LayoutParams previewParams=wide?new LinearLayout.LayoutParams(0,-1,.32f):new LinearLayout.LayoutParams(-1,dp(200));if(wide)previewParams.setMargins(0,0,dp(18),0);else previewParams.setMargins(0,0,0,dp(10));body.addView(preview,previewParams);
        if(!wide)root.getViewTreeObserver().addOnGlobalLayoutListener(()->{Rect visible=new Rect();root.getWindowVisibleDisplayFrame(visible);int visibility=a.getResources().getDisplayMetrics().heightPixels-visible.bottom>dp(140)?View.GONE:View.VISIBLE;if(preview.getVisibility()!=visibility)preview.setVisibility(visibility);});
        LinearLayout settings=vertical();body.addView(settings,wide?new LinearLayout.LayoutParams(0,-1,.68f):new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout navigation=new LinearLayout(a);navigation.setPadding(dp(4),dp(4),dp(4),dp(4));navigation.setBackground(surface(theme.surface,12));settings.addView(navigation,new LinearLayout.LayoutParams(-1,dp(46)));
        FrameLayout content=new FrameLayout(a);settings.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        String[] names={"Données","Apparence",overlay?"Affichage":"Disposition"};
        for(int n=0;n<3;n++){
            final int tab=n;TextView button=label(names[n],15,theme.muted);button.setGravity(Gravity.CENTER);button.setContentDescription("Onglet "+names[n]);button.setFocusable(true);button.setOnClickListener(v->select(tab));tabs[n]=button;navigation.addView(button,new LinearLayout.LayoutParams(0,-1,1));
            pages[n]=vertical();pages[n].setPadding(dp(2),dp(14),dp(2),dp(12));ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setClipToPadding(false);scroll.addView(pages[n]);scrolls[n]=scroll;content.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        }
        title=entry(pages[0],overlay?"Titre de l’overlay":"Titre du widget",draft.title,false);
        boolean special=Arrays.asList("clock","date","duration","connection","radar","shortcut").contains(draft.renderer);
        if(!special){
            caption(pages[0],"MESURE À AFFICHER");DashboardEditor.sourceButton(a,pages[0],"Source de la valeur",draft.source,s->{draft.source=s;preview.reset();refresh();});
            help(pages[0],"Choisissez un signal CAN/DBC ou une mesure interne.");
        }else if(draft.type.equals("radar")){
            caption(pages[0],"DÉCLENCHEMENT ET CAPTEURS");
            source(pages[0],"Marche arrière","reverse");source(pages[0],"Affichage radar (optionnel)","parkingVisible");
            for(int n=0;n<DashboardEditor.SENSOR_KEYS.length;n++)source(pages[0],DashboardEditor.SENSOR_NAMES[n],DashboardEditor.SENSOR_KEYS[n]);
        }else help(pages[0],draft.renderer.equals("shortcut")?"Ce raccourci ouvre « "+draft.source.key+" ». Son action reste disponible hors du mode Disposition.":"Les données de ce widget sont renseignées automatiquement.");
        unit=entry(pages[0],"Unité",draft.unit,false);unit.setHint("auto, km/h, °C, %…");((View)unit.getParent()).setVisibility(special?View.GONE:View.VISIBLE);
        if(!special)help(pages[0],"auto utilise l’unité du signal DBC (ou de la mesure interne). Saisissez une unité pour la remplacer, ou videz le champ pour la masquer.");
        if(draft.type.equals("volume"))help(pages[0],"Affichage uniquement : le volume reste géré par le véhicule.");
        if(draft.type.equals("brightness")){help(pages[0],"Une source DBC peut régler la luminosité Android avec l’autorisation correspondante.");if(!android.provider.Settings.System.canWrite(a))DashboardEditor.action(a,pages[0],"Autoriser le réglage de luminosité",()->a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,android.net.Uri.parse("package:"+a.getPackageName()))));}
        renderer=special?null:selectField(pages[1],"Présentation",DashboardEditor.RENDER_NAMES,DashboardEditor.index(DashboardEditor.RENDERERS,draft.renderer));
        caption(pages[1],"COULEUR");HorizontalScrollView palette=new HorizontalScrollView(a);palette.setHorizontalScrollBarEnabled(false);LinearLayout paletteRow=new LinearLayout(a);palette.addView(paletteRow);pages[1].addView(palette);
        for(int n=0;n<colors.length;n++){
            final int color=n;TextView swatch=label(n==0?"A":"",16,theme.background);swatch.setGravity(Gravity.CENTER);swatch.setContentDescription("Couleur : "+colorNames[n]);swatch.setFocusable(true);swatch.setOnClickListener(v->{draft.color=colors[color];refresh();});swatches.add(swatch);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(36),dp(36));lp.setMargins(0,dp(5),dp(10),dp(8));paletteRow.addView(swatch,lp);
        }
        rangeGroup=vertical();pages[1].addView(rangeGroup);LinearLayout limits=pair(rangeGroup);min=entry(cell(limits),"Minimum de la jauge",DashboardEditor.num(draft.min),true);max=entry(cell(limits),"Maximum de la jauge",DashboardEditor.num(draft.max),true);
        decimalGroup=vertical();pages[1].addView(decimalGroup);decimals=selectField(decimalGroup,"Décimales",new String[]{"0","1","2","3"},draft.decimals);
        textGroup=vertical();pages[1].addView(textGroup);EditText thresholdField=overlay?null:entry(textGroup,"Seuil d’alerte",DashboardEditor.num(draft.threshold),true);LinearLayout texts=pair(textGroup);on=entry(cell(texts),"Texte actif",draft.onText,false);off=entry(cell(texts),"Texte inactif",draft.offText,false);if(overlay)help(textGroup,"Le seuil du texte conditionnel se règle dans Affichage.");
        if(special)help(pages[1],"La présentation de ce widget est dédiée à sa fonction.");
        if(overlay){
            width=height=column=row=dashboardPage=null;map=null;
            trigger=selectField(pages[2],"Déclencheur",DashboardEditor.TRIGGER_NAMES,DashboardEditor.index(DashboardEditor.TRIGGERS,draft.trigger));
            seconds=entry(pages[2],"Durée sur changement (secondes)",Integer.toString(draft.seconds),true);durationGroup=(LinearLayout)seconds.getParent();
            thresholdField=entry(pages[2],"Seuil d’alerte",DashboardEditor.num(draft.threshold),true);
            caption(pages[2],"ANCRAGE SUR L’ÉCRAN");
            for(int y=0;y<3;y++){LinearLayout anchorRow=pair(pages[2]);for(int x=0;x<3;x++){
                final int index=y*3+x;TextView anchor=label(DashboardEditor.POSITION_NAMES[index],13,theme.muted);anchor.setGravity(Gravity.CENTER);anchor.setMaxLines(2);anchor.setPadding(dp(4),dp(4),dp(4),dp(4));anchor.setContentDescription("Position : "+DashboardEditor.POSITION_NAMES[index]);anchor.setFocusable(true);anchor.setOnClickListener(v->{draft.position=DashboardEditor.POSITIONS[index];refresh();});anchors.add(anchor);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(40),1);lp.setMargins(0,0,dp(5),dp(5));anchorRow.addView(anchor,lp);
            }}
            scaleCaption=label("",13,theme.muted);scaleCaption.setPadding(0,dp(8),0,dp(3));pages[2].addView(scaleCaption);overlaySize=new SeekBar(a);overlaySize.setMax(150);overlaySize.setProgress(draft.size-50);overlaySize.setContentDescription("Taille de l’overlay");pages[2].addView(overlaySize,new LinearLayout.LayoutParams(-1,dp(44)));
            triggerSourceGroup=vertical();pages[2].addView(triggerSourceGroup);LinearLayout advanced=vertical();advanced.setVisibility(View.GONE);TextView advancedButton=label("Source avancée du déclencheur",13,theme.accent);advancedButton.setPadding(0,dp(8),0,dp(8));advancedButton.setFocusable(true);advancedButton.setOnClickListener(v->advanced.setVisibility(advanced.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));triggerSourceGroup.addView(advancedButton);triggerSourceGroup.addView(advanced);source(advanced,"Source du déclencheur (optionnelle)","trigger");
            help(pages[2],"L’overlay pourra aussi être déplacé au doigt une fois affiché.");
            if(!android.provider.Settings.canDrawOverlays(a))DashboardEditor.action(a,pages[2],"Autoriser les overlays Android",()->a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+a.getPackageName()))));
        }else{
            trigger=null;seconds=null;overlaySize=null;durationGroup=null;triggerSourceGroup=null;scaleCaption=null;
        String[] pageNames=new String[dashboardPages.length()];for(int n=0;n<pageNames.length;n++)pageNames[n]=DashboardPages.title(dashboardPages,n);dashboardPage=selectField(pages[2],"Page du widget",pageNames,DashboardPages.index(dashboardPages,draft.page));
        caption(pages[2],"TAILLE DU WIDGET");LinearLayout size=pair(pages[2]);width=selectField(cell(size),"Largeur (cases)",DashboardEditor.numbers(8),draft.w-1);height=selectField(cell(size),"Hauteur (cases)",DashboardEditor.numbers(5),draft.h-1);
        LinearLayout locationHeading=new LinearLayout(a);locationHeading.setGravity(Gravity.CENTER_VERTICAL);pages[2].addView(locationHeading,new LinearLayout.LayoutParams(-1,dp(38)));locationHeading.addView(label("EMPLACEMENT SUR LA GRILLE",12,theme.muted),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout position=pair(pages[2]);position.setVisibility(View.GONE);column=selectField(cell(position),"Colonne",DashboardEditor.numbers(8),draft.x);row=selectField(cell(position),"Ligne",DashboardEditor.numbers(5),draft.y);
        TextView precise=label("Position précise",13,theme.accent);precise.setPadding(dp(8),dp(8),0,dp(8));precise.setFocusable(true);precise.setOnClickListener(v->{boolean open=position.getVisibility()==View.VISIBLE;position.setVisibility(open?View.GONE:View.VISIBLE);precise.setSelected(!open);});locationHeading.addView(precise);
        map=new PlacementMap();map.setContentDescription("Emplacement du widget sur la grille 8 par 5");pages[2].addView(map,new LinearLayout.LayoutParams(-1,dp(144)));help(pages[2],"Touchez une case libre, ou déplacez le widget au doigt sur l’accueil.");
        }
        threshold=thresholdField;
        error=label("",14,0xfff87171);error.setPadding(dp(4),dp(6),dp(4),dp(6));error.setContentDescription("Erreur de configuration");error.setVisibility(View.GONE);root.addView(error);
        LinearLayout footer=new LinearLayout(a);footer.setGravity(Gravity.CENTER_VERTICAL);root.addView(footer,new LinearLayout.LayoutParams(-1,dp(58)));
        if(!fresh){Button remove=button(wide?"Supprimer":"",false,()->new AlertDialog.Builder(a).setTitle("Supprimer « "+original.title+" » ?").setMessage(overlay?"L’overlay sera retiré de vos superpositions.":"Le widget sera retiré de votre tableau de bord.").setNegativeButton("Annuler",null).setPositiveButton("Confirmer la suppression",(d,w)->{delete.run();dialog.dismiss();}).show());remove.setContentDescription("Supprimer");remove.setTextColor(0xfff87171);if(!wide){int id=a.getResources().getIdentifier("lucide_trash","drawable",a.getPackageName());if(id!=0){android.graphics.drawable.Drawable iconDelete=a.getDrawable(id).mutate();iconDelete.setTint(0xfff87171);iconDelete.setBounds(0,0,dp(22),dp(22));remove.setCompoundDrawables(iconDelete,null,null,null);}remove.setPadding(dp(12),0,dp(12),0);remove.setMinWidth(dp(46));remove.setMinimumWidth(dp(46));}footer.addView(remove,new LinearLayout.LayoutParams(-2,dp(44)));}
        footer.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));Button cancel=button("Annuler",false,()->dialog.dismiss());footer.addView(cancel,new LinearLayout.LayoutParams(-2,dp(44)));Button commit=button("Enregistrer",true,this::commit);LinearLayout.LayoutParams saveParams=new LinearLayout.LayoutParams(-2,dp(44));saveParams.setMargins(dp(10),0,0,0);footer.addView(commit,saveParams);
        TextWatcher changed=new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){refresh();}public void afterTextChanged(Editable e){}};
        for(EditText field:new EditText[]{title,unit,min,max,threshold,on,off})field.addTextChangedListener(changed);
        AdapterView.OnItemSelectedListener selected=new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){refresh();}public void onNothingSelected(AdapterView<?> p){}};
        ready=true;for(Spinner field:new Spinner[]{renderer,decimals,width,height,column,row,dashboardPage,trigger})if(field!=null)field.setOnItemSelectedListener(selected);
        if(seconds!=null)seconds.addTextChangedListener(changed);if(overlaySize!=null)overlaySize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int progress,boolean user){refresh();}public void onStartTrackingTouch(SeekBar bar){}public void onStopTrackingTouch(SeekBar bar){}});enabled.setOnCheckedChangeListener((v,checked)->refresh());dialog.setOnDismissListener(d->stop());root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){stop();}});dialog.setContentView(root);select(0);
    }
    private void open(){
        if(a.isDestroyed()||a.isFinishing())return;
        Window window=dialog.getWindow();window.setBackgroundDrawable(surface(theme.background,18));window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);dialog.show();window.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        window.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-dp(24),dp(1060)),Math.min(a.getResources().getDisplayMetrics().heightPixels-dp(24),dp(680)));a.getApplication().registerActivityLifecycleCallbacks(lifecycle);observing=true;handler.post(live);
    }
    private void stop(){handler.removeCallbacksAndMessages(null);if(observing){observing=false;a.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);}}
    private void select(int tab){for(int n=0;n<3;n++){scrolls[n].setVisibility(n==tab?View.VISIBLE:View.GONE);tabs[n].setSelected(n==tab);tabs[n].setTextColor(n==tab?theme.text:theme.muted);tabs[n].setTypeface(null,n==tab?Typeface.BOLD:Typeface.NORMAL);tabs[n].setBackground(n==tab?surface(theme.raised,8):null);}}
    private boolean range(){return Arrays.asList("dial","arc","segments","bar","vertical","history").contains(draft.renderer);}
    private boolean needsThreshold(){return draft.renderer.equals("condition")||overlay&&(draft.trigger.equals("above")||draft.trigger.equals("below"));}
    private void read(boolean strict){
        draft.title=title.getText().toString().trim();if(strict&&draft.title.isEmpty())throw new Invalid(title,0,overlay?"Donnez un titre à l’overlay.":"Donnez un titre au widget.");
        draft.unit=unit.getText().toString().trim();draft.enabled=enabled.isChecked();if(renderer!=null)draft.renderer=DashboardEditor.RENDERERS[renderer.getSelectedItemPosition()];draft.decimals=decimals.getSelectedItemPosition();
        if(overlay){draft.trigger=DashboardEditor.TRIGGERS[trigger.getSelectedItemPosition()];draft.size=overlaySize.getProgress()+50;if(draft.trigger.equals("change")){double duration=number(seconds,draft.seconds,strict,2);if(duration>=1&&duration<=120&&duration==Math.rint(duration))draft.seconds=(int)duration;else if(strict)throw new Invalid(seconds,2,"Choisissez une durée entière de 1 à 120 secondes.");}}
        if(range()){double lower=number(min,draft.min,strict,1),upper=number(max,draft.max,strict,1);if(upper>lower){draft.min=lower;draft.max=upper;}else if(strict)throw new Invalid(max,1,"Le maximum doit être supérieur au minimum.");}
        if(needsThreshold())draft.threshold=number(threshold,draft.threshold,strict,overlay?2:1);draft.onText=on.getText().toString();draft.offText=off.getText().toString();
        if(!overlay){draft.page=DashboardPages.id(dashboardPages,dashboardPage.getSelectedItemPosition());draft.w=width.getSelectedItemPosition()+1;draft.h=height.getSelectedItemPosition()+1;draft.x=column.getSelectedItemPosition();draft.y=row.getSelectedItemPosition();}
    }
    private double number(EditText field,double fallback,boolean strict,int tab){try{return DashboardEditor.parse(field);}catch(IllegalArgumentException e){if(strict)throw new Invalid(field,tab,"Saisissez un nombre valide.");return fallback;}}
    private void refresh(){
        // Selection callbacks can be posted by Android while the form is being attached.
        if(!ready)return;read(false);rangeGroup.setVisibility(range()?View.VISIBLE:View.GONE);boolean texts=draft.renderer.equals("led")||draft.renderer.equals("condition");textGroup.setVisibility(texts?View.VISIBLE:View.GONE);((View)threshold.getParent()).setVisibility(needsThreshold()?View.VISIBLE:View.GONE);
        ((View)unit.getParent()).setVisibility(renderer!=null&&!texts?View.VISIBLE:View.GONE);
        decimalGroup.setVisibility(renderer!=null&&!texts?View.VISIBLE:View.GONE);
        for(int n=0;n<swatches.size();n++){View swatch=swatches.get(n);boolean selected=draft.color==colors[n];GradientDrawable bg=surface(colors[n]==0?theme.accent:colors[n],18);bg.setStroke(dp(selected?3:1),selected?theme.text:ThemeUi.alpha(theme.muted,90));swatch.setBackground(bg);swatch.setSelected(selected);}
        if(overlay){durationGroup.setVisibility(draft.trigger.equals("change")?View.VISIBLE:View.GONE);triggerSourceGroup.setVisibility(draft.trigger.equals("always")||draft.trigger.equals("reverse")?View.GONE:View.VISIBLE);scaleCaption.setText("Taille de l’overlay · "+draft.size+" %");for(int n=0;n<anchors.size();n++){TextView anchor=anchors.get(n);boolean selected=DashboardEditor.POSITIONS[n].equals(draft.position);anchor.setSelected(selected);anchor.setTextColor(selected?theme.text:theme.muted);GradientDrawable bg=surface(theme.raised,7);bg.setStroke(dp(selected?2:1),selected?theme.accent:ThemeUi.alpha(theme.muted,45));anchor.setBackground(bg);}}
        preview.refresh();if(map!=null)map.invalidate();
    }
    private void commit(){
        error.setVisibility(View.GONE);for(EditText field:new EditText[]{title,min,max,threshold,seconds})if(field!=null)field.setError(null);
        try{read(true);if(save.save(draft)){dialog.dismiss();return;}select(2);error.setText(overlay?"Impossible d’enregistrer l’overlay.":"Emplacement indisponible : vérifiez la taille et la position du widget.");error.setVisibility(View.VISIBLE);}
        catch(Invalid e){select(e.tab);error.setText(e.getMessage());error.setVisibility(View.VISIBLE);e.field.setError(e.getMessage());e.field.requestFocus();scrolls[e.tab].post(()->scrolls[e.tab].smoothScrollTo(0,((View)e.field.getParent()).getTop()));}
    }
    private void source(LinearLayout parent,String name,String key){DashboardLayout.Source s=draft.inputs.get(key);if(s==null)s=new DashboardLayout.Source(key.equals("parkingVisible")||key.equals("trigger")?"":key);DashboardEditor.sourceButton(a,parent,name,s,picked->{draft.inputs.put(key,picked);preview.reset();refresh();});}
    private static final class Invalid extends IllegalArgumentException {final EditText field;final int tab;Invalid(EditText field,int tab,String message){super(message);this.field=field;this.tab=tab;}}
    private final class Preview extends LinearLayout {
        final FrameLayout frame;final TextView summary,source;DashboardTile tile;
        Preview(){super(a);setOrientation(VERTICAL);setPadding(dp(14),dp(14),dp(14),dp(14));setBackground(surface(theme.surface,14));TextView heading=label("APERÇU EN DIRECT",12,theme.muted);heading.setLetterSpacing(.10f);addView(heading);frame=new FrameLayout(a);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.setMargins(0,dp(12),0,dp(12));addView(frame,lp);summary=label("",14,theme.text);summary.setGravity(Gravity.CENTER);addView(summary);source=label("",12,theme.muted);source.setGravity(Gravity.CENTER);source.setMaxLines(2);source.setEllipsize(TextUtils.TruncateAt.END);source.setPadding(0,dp(6),0,0);addView(source);reset();frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->resize());}
        void reset(){frame.removeAllViews();tile=new DashboardTile(a,draft);tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);frame.addView(tile,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));}
        void refresh(){tile.setContentDescription((overlay?"Aperçu de l’overlay : ":"Aperçu du widget : ")+draft.title);tile.update(new DashboardValues(a));summary.setText(overlay?draft.size+" % · "+DashboardEditor.POSITION_NAMES[DashboardEditor.index(DashboardEditor.POSITIONS,draft.position)]:draft.w+" × "+draft.h+" cases");source.setText(draft.source.key.isEmpty()?(renderer==null?"Données automatiques":"Choisissez une source dans Données"):DashboardEditor.sourceName(draft.source));resize();}
        void resize(){if(frame.getWidth()<1||frame.getHeight()<1)return;View grid=a.getWindow().getDecorView().findViewWithTag("dashboard-grid");float cellRatio=grid!=null&&grid.getHeight()>0?(grid.getWidth()/8f)/(grid.getHeight()/5f):1.25f,ratio=draft.w*cellRatio/draft.h;if(overlay){int nativeWidth=Math.min(a.getResources().getDisplayMetrics().widthPixels,Math.round(dp(draft.type.equals("radar")?220:280)*draft.size/100f)),nativeHeight=Math.min(a.getResources().getDisplayMetrics().heightPixels,Math.max(dp(60),draft.type.equals("radar")?Math.round(nativeWidth*1.5f):Math.round(nativeWidth*draft.h/(float)draft.w)));ratio=nativeWidth/(float)Math.max(1,nativeHeight);}int w=Math.max(1,Math.min(frame.getWidth(),Math.round(frame.getHeight()*ratio))),h=Math.max(1,Math.min(frame.getHeight(),Math.round(w/ratio)));if(overlay){float scale=.5f+draft.size/400f;w=Math.max(1,Math.round(w*scale));h=Math.max(1,Math.round(h*scale));}android.view.ViewGroup.LayoutParams lp=tile.getLayoutParams();if(lp.width!=w||lp.height!=h){lp.width=w;lp.height=h;tile.setLayoutParams(lp);}}
    }
    private final class PlacementMap extends View {
        final Paint paint=new Paint(3);final java.util.List<DashboardLayout.Item> occupied;
        PlacementMap(){super(a);occupied=DashboardConfig.load(a,false);setFocusable(true);setClickable(true);}
        @Override protected void onDraw(Canvas c){float cw=getWidth()/8f,ch=getHeight()/5f;paint.setStyle(Paint.Style.FILL);for(int y=0;y<5;y++)for(int x=0;x<8;x++){paint.setColor(theme.raised);c.drawRoundRect(x*cw+2,y*ch+2,(x+1)*cw-2,(y+1)*ch-2,4,4,paint);}for(DashboardLayout.Item i:occupied)if(i.page.equals(draft.page)&&!i.id.equals(draft.id)){paint.setColor(ThemeUi.alpha(theme.muted,85));c.drawRoundRect(i.x*cw+2,i.y*ch+2,(i.x+i.w)*cw-2,(i.y+i.h)*ch-2,4,4,paint);}paint.setColor(ThemeUi.alpha(DashboardLayout.fits(occupied,draft.id,draft.page,draft.x,draft.y,draft.w,draft.h)?theme.accent:0xfff87171,150));c.drawRoundRect(draft.x*cw+2,draft.y*ch+2,(draft.x+draft.w)*cw-2,(draft.y+draft.h)*ch-2,4,4,paint);}
        @Override public boolean onTouchEvent(MotionEvent event){if(event.getActionMasked()==MotionEvent.ACTION_UP){column.setSelection(Math.max(0,Math.min(7,(int)(event.getX()*8/Math.max(1,getWidth())))));row.setSelection(Math.max(0,Math.min(4,(int)(event.getY()*5/Math.max(1,getHeight())))));performClick();return true;}return true;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
    private int dp(float value){return SettingsUi.dp(a,value);}
    private GradientDrawable surface(int color,int radius){return SettingsUi.surface(a,color,radius);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView label(String value,int size,int color){return SettingsUi.label(a,value,size,color);}
    private void caption(LinearLayout parent,String value){TextView t=label(value,12,theme.muted);t.setPadding(0,dp(10),0,dp(8));parent.addView(t);}
    private void help(LinearLayout parent,String value){TextView t=label(value,13,theme.muted);t.setPadding(0,dp(8),0,dp(12));t.setLineSpacing(dp(2),1);parent.addView(t);}
    private LinearLayout pair(LinearLayout parent){LinearLayout row=new LinearLayout(a);parent.addView(row,new LinearLayout.LayoutParams(-1,-2));return row;}
    private LinearLayout cell(LinearLayout row){LinearLayout c=vertical();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,0,dp(10),0);row.addView(c,lp);return c;}
    private EditText entry(LinearLayout parent,String name,String value,boolean numeric){LinearLayout field=vertical();field.setPadding(0,0,0,dp(12));parent.addView(field);TextView title=label(name,13,theme.muted);title.setPadding(0,0,0,dp(5));field.addView(title);EditText input=new EditText(a);input.setSingleLine(true);input.setTextSize(16);input.setTextColor(theme.text);input.setHintTextColor(theme.muted);input.setContentDescription(name);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);if(numeric)input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);input.setBackground(surface(theme.raised,8));input.setPadding(dp(12),dp(8),dp(12),dp(8));input.setText(value);field.addView(input,new LinearLayout.LayoutParams(-1,dp(44)));return input;}
    private Spinner selectField(LinearLayout parent,String name,String[] values,int selected){LinearLayout field=vertical();field.setPadding(0,0,0,dp(12));parent.addView(field);TextView title=label(name,13,theme.muted);title.setPadding(0,0,0,dp(5));field.addView(title);Spinner spinner=new Spinner(a,Spinner.MODE_DIALOG);spinner.setPrompt(name);ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,values){private View style(View view){TextView t=(TextView)view;t.setTextColor(theme.text);t.setTextSize(15);t.setPadding(dp(12),dp(10),dp(12),dp(10));t.setBackgroundColor(theme.raised);return t;}public View getView(int p,View v,ViewGroup g){return style(super.getView(p,v,g));}public View getDropDownView(int p,View v,ViewGroup g){return style(super.getDropDownView(p,v,g));}};spinner.setAdapter(adapter);spinner.setSelection(Math.max(0,selected));spinner.setContentDescription(name);spinner.setBackground(surface(theme.raised,8));field.addView(spinner,new LinearLayout.LayoutParams(-1,dp(44)));return spinner;}
    private Button button(String text,boolean primary,Runnable action){Button b=new Button(a);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?theme.background:theme.text);b.setBackground(surface(primary?theme.accent:theme.raised,9));b.setPadding(dp(18),0,dp(18),0);b.setOnClickListener(v->action.run());return b;}
}
