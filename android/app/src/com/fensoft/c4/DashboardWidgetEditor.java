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
    private static final int SIGNALS=0,VALUES=1,APPEARANCE=2,PLACEMENT=3,TRIGGER=4;
    private final Activity a;private final DashboardLayout.Item draft;private final DashboardEditor.Saved save;private final Runnable delete;
    private final DashboardThemes.Palette theme;private final Dialog dialog;private final Handler handler=new Handler();
    private final LinearLayout[] pages;private final ScrollView[] scrolls;private final TextView[] tabs;
    private final LinearLayout root,rangeGroup,textGroup,decimalGroup;private final TextView error,precisionHelp,rangeHelp;private final Preview preview;private final PlacementMap map;private boolean syncingRange;
    private final EditText title,unit,min,max,on,off,threshold,priority;private final Spinner renderer,decimals,width,height,column,row,dashboardPage;private final org.json.JSONArray dashboardPages;private final Switch enabled;
    private final CheckBox automaticUnit;
    private final boolean overlay;private Spinner bodyStyle,levelMode;private final Spinner trigger;private final EditText seconds;private EditText hysteresis;private final SeekBar overlaySize;
    private final LinearLayout durationGroup,triggerSourceGroup;private final TextView scaleCaption;private final ArrayList<TextView> anchors=new ArrayList<>();private boolean ready;
    private final ArrayList<View> swatches=new ArrayList<>();
    private final ArrayList<SourceFields> sourceFields=new ArrayList<>();
    private final ArrayList<TextView> sizePresets=new ArrayList<>();
    private final int[] colors={0,0xff38d9cf,0xff60a5fa,0xff4ade80,0xfffbbf24,0xfff87171,0xffc084fc,Color.WHITE};
    private final String[] colorNames={I18n.t("Accent du thème"),I18n.t("Turquoise"),I18n.t("Bleu"),I18n.t("Vert"),I18n.t("Ambre"),I18n.t("Rouge"),I18n.t("Violet"),I18n.t("Blanc")};
    private boolean observing;
    private final Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
        public void onActivityDestroyed(Activity owner){if(owner==a){stop();dialog.dismiss();}}
        public void onActivityCreated(Activity owner,android.os.Bundle state){}public void onActivityStarted(Activity owner){}public void onActivityResumed(Activity owner){}public void onActivityPaused(Activity owner){}public void onActivityStopped(Activity owner){}public void onActivitySaveInstanceState(Activity owner,android.os.Bundle state){}
    };
    private final Runnable live=new Runnable(){public void run(){if(a.isDestroyed()||a.isFinishing()){stop();dialog.dismiss();return;}if(!dialog.isShowing())return;refresh();handler.postDelayed(this,500);}};

    static void show(Activity a,DashboardLayout.Item original,boolean overlay,boolean fresh,DashboardEditor.Saved save,Runnable delete){new DashboardWidgetEditor(a,original,overlay,fresh,save,delete).open();}
    private DashboardWidgetEditor(Activity activity,DashboardLayout.Item original,boolean overlay,boolean fresh,DashboardEditor.Saved save,Runnable delete){
        a=activity;draft=original.copy();dashboardPages=DashboardPages.load(a);this.overlay=overlay;this.save=save;this.delete=delete;theme=ThemeUi.current(a);
        pages=new LinearLayout[overlay?5:4];scrolls=new ScrollView[pages.length];tabs=new TextView[pages.length];if(fresh)draft.autoPrecision=true;
        boolean wide=a.getResources().getDisplayMetrics().widthPixels>a.getResources().getDisplayMetrics().heightPixels;
        dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);dialog.setCanceledOnTouchOutside(false);
        root=vertical();root.setTag(overlay?"overlay-editor":"widget-editor");root.setPadding(dp(18),dp(12),dp(18),dp(8));
        LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);root.addView(heading,new LinearLayout.LayoutParams(-1,dp(58)));
        TextView icon=label("▦",26,theme.accent);icon.setGravity(Gravity.CENTER);icon.setBackground(surface(theme.raised,12));heading.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout headingText=vertical();headingText.setPadding(dp(12),0,dp(8),0);heading.addView(headingText,new LinearLayout.LayoutParams(0,-2,1));
        title=new EditText(a);title.setSingleLine(true);title.setText(draft.title);title.setTextSize(wide?20:17);title.setTextColor(theme.text);title.setContentDescription(overlay?I18n.t("Titre de l’overlay"):I18n.t("Titre du widget"));title.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);title.setBackground(surface(theme.raised,8));title.setPadding(dp(8),0,dp(8),0);headingText.addView(title,new LinearLayout.LayoutParams(-1,dp(36)));TextView subtitle=label(I18n.t(DashboardLayout.type(draft.type).name)+(overlay?I18n.t("  ·  Superposition"):I18n.t("  ·  Tableau de bord")),12,theme.muted);subtitle.setSingleLine(true);subtitle.setEllipsize(TextUtils.TruncateAt.END);headingText.addView(subtitle);
        enabled=new Switch(a);enabled.setText(wide?I18n.t("Activé  "):"");enabled.setTextColor(theme.text);enabled.setTextSize(14);enabled.setContentDescription(overlay?I18n.t("Overlay activé"):I18n.t("Widget activé"));enabled.setChecked(draft.enabled);heading.addView(enabled);
        LinearLayout body=new LinearLayout(a);
        body.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);body.setPadding(0,dp(10),0,dp(10));root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        preview=new Preview();LinearLayout.LayoutParams previewParams=wide?new LinearLayout.LayoutParams(0,-1,.32f):new LinearLayout.LayoutParams(-1,dp(200));if(wide)previewParams.setMargins(0,0,dp(18),0);else previewParams.setMargins(0,0,0,dp(10));body.addView(preview,previewParams);
        if(!wide)root.getViewTreeObserver().addOnGlobalLayoutListener(()->{Rect visible=new Rect();root.getWindowVisibleDisplayFrame(visible);int visibility=a.getResources().getDisplayMetrics().heightPixels-visible.bottom>dp(140)?View.GONE:View.VISIBLE;if(preview.getVisibility()!=visibility)preview.setVisibility(visibility);});
        LinearLayout settings=vertical();body.addView(settings,wide?new LinearLayout.LayoutParams(0,-1,.68f):new LinearLayout.LayoutParams(-1,0,1));
        HorizontalScrollView navigationScroll=new HorizontalScrollView(a);navigationScroll.setHorizontalScrollBarEnabled(false);navigationScroll.setFillViewport(true);settings.addView(navigationScroll,new LinearLayout.LayoutParams(-1,dp(48)));LinearLayout navigation=new LinearLayout(a);navigation.setPadding(dp(4),dp(4),dp(4),dp(4));navigation.setBackground(surface(theme.surface,12));navigationScroll.addView(navigation,new HorizontalScrollView.LayoutParams(-2,-1));
        FrameLayout content=new FrameLayout(a);settings.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        String[] names={I18n.t("Signaux"),I18n.t("Valeurs"),I18n.t("Apparence"),I18n.t("Disposition"),I18n.t("Déclenchement")};
        for(int n=0;n<pages.length;n++){
            final int tab=n;TextView button=label(names[n],14,theme.muted);button.setGravity(Gravity.CENTER);button.setMinWidth(dp(96));button.setPadding(dp(10),0,dp(10),0);button.setContentDescription(I18n.t("Onglet ")+names[n]);button.setFocusable(true);button.setOnClickListener(v->select(tab));tabs[n]=button;navigation.addView(button,new LinearLayout.LayoutParams(-2,-1,1));
            pages[n]=vertical();pages[n].setPadding(dp(2),dp(14),dp(2),dp(12));ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setClipToPadding(false);scroll.addView(pages[n]);scrolls[n]=scroll;content.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        }
        LinearLayout valueBasics=vertical();pages[VALUES].addView(valueBasics);
        boolean special=Arrays.asList("clock","date","duration","connection","radar","shortcut","vehicle_panel","portable_panel").contains(draft.renderer);
        if(!special){
            caption(pages[SIGNALS],I18n.t("MESURE À AFFICHER"));sourceEditor(pages[SIGNALS],I18n.t("Source de la valeur"),draft.source,"",s->{draft.source=s;preview.reset();refresh();});
            help(pages[SIGNALS],I18n.t("Choisissez un signal CAN/DBC dans vos favoris, les signaux récents ou tous les signaux."));
        }else if(PortablePanels.isPanel(draft.type)){
            caption(pages[SIGNALS],I18n.t("CHAMPS DU PANNEAU"));
            help(pages[SIGNALS],I18n.t("Choisissez librement la source et le libellé de chaque champ. Les champs sans source restent indisponibles. Chaque panneau conserve ses propres réglages."));
            if(draft.type.equals("portableOpenings"))bodyStyle=selectField(pages[SIGNALS],I18n.t("Carrosserie"),new String[]{"3 portes","5 portes"},draft.doors==3?0:1);
            for(String key:PortablePanels.keys(draft.type))source(pages[SIGNALS],I18n.t(PortablePanels.label(draft.type,key))+(PortablePanels.unit(draft.type,key).isEmpty()?"":" ("+PortablePanels.unit(draft.type,key)+")"),key);
        }else if(C4Widgets.isPanel(draft.type)){
            caption(pages[SIGNALS],I18n.t("MESURES DU VÉHICULE"));
            help(pages[SIGNALS],I18n.t("Les données restent indisponibles si le signal n’est pas reçu ou si une autre DBC est sélectionnée. Chaque mesure peut être réaffectée ci-dessous."));
            if(draft.type.equals("openings"))bodyStyle=selectField(pages[SIGNALS],I18n.t("Carrosserie"),new String[]{"3 portes","5 portes"},draft.doors==3?0:1);
            for(String key:C4Widgets.keys(draft.type))source(pages[SIGNALS],I18n.t(C4Widgets.label(draft.type,key))+(C4Widgets.unit(draft.type,key).isEmpty()?"":" ("+C4Widgets.unit(draft.type,key)+")"),key);
        }else if(draft.type.equals("radar")){
            caption(pages[SIGNALS],I18n.t("DÉCLENCHEMENT ET CAPTEURS"));
            source(pages[SIGNALS],I18n.t("Marche arrière"),"reverse");source(pages[SIGNALS],I18n.t("Affichage radar (optionnel)"),"parkingVisible");
            for(int n=0;n<DashboardEditor.SENSOR_KEYS.length;n++)source(pages[SIGNALS],I18n.t(DashboardEditor.SENSOR_NAMES[n]),DashboardEditor.SENSOR_KEYS[n]);
        }else help(pages[SIGNALS],draft.renderer.equals("shortcut")?I18n.t("Ce raccourci ouvre « ")+I18n.t(draft.source.key)+I18n.t(" ». Son action reste disponible hors du mode Disposition."):I18n.t("Les données de ce widget sont renseignées automatiquement."));
        automaticUnit=new CheckBox(a);automaticUnit.setText(I18n.t("Unité automatique (DBC)"));automaticUnit.setContentDescription(I18n.t("Unité automatique (DBC)"));automaticUnit.setTextColor(theme.text);automaticUnit.setChecked(draft.unit.trim().equalsIgnoreCase("auto"));automaticUnit.setVisibility(special?View.GONE:View.VISIBLE);valueBasics.addView(automaticUnit,new LinearLayout.LayoutParams(-1,dp(48)));
        unit=entry(valueBasics,I18n.t("Unité"),automaticUnit.isChecked()?"":draft.unit,false);unit.setHint(I18n.t("km/h, °C, %…"));((View)unit.getParent()).setVisibility(special||automaticUnit.isChecked()?View.GONE:View.VISIBLE);
        if(!special)help(valueBasics,I18n.t("Décochez pour saisir une unité personnalisée. Un champ vide masque l’unité."));
        if(DashboardLayout.level(draft)){
            levelMode=selectField(valueBasics,I18n.t("Affichage du niveau"),new String[]{I18n.t("Direct · valeur du signal"),"Pourcentage · plage DBC → 0–100 %"},draft.levelMode.equals("percent")?1:0);
            help(valueBasics,I18n.t("Direct conserve la valeur reçue. Pourcentage convertit la plage DBC : 16 sur 0–32 = 50 %. Les sources Android déjà en % ne sont pas reconverties. Ce choix concerne l’affichage."));
        }
        if(draft.type.equals("volume"))help(pages[SIGNALS],I18n.t("Affichage uniquement : le volume reste géré par le véhicule."));
        if(draft.type.equals("brightness")){help(pages[SIGNALS],I18n.t("Une source DBC peut régler la luminosité Android avec l’autorisation correspondante."));if(!android.provider.Settings.System.canWrite(a))DashboardEditor.action(a,pages[SIGNALS],I18n.t("Autoriser le réglage de luminosité"),()->a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,android.net.Uri.parse("package:"+a.getPackageName()))));}
        renderer=special?null:selectField(pages[APPEARANCE],I18n.t("Présentation"),DashboardEditor.RENDER_NAMES,DashboardEditor.index(DashboardEditor.RENDERERS,draft.renderer));
        caption(pages[APPEARANCE],I18n.t("COULEUR"));HorizontalScrollView palette=new HorizontalScrollView(a);palette.setHorizontalScrollBarEnabled(false);LinearLayout paletteRow=new LinearLayout(a);palette.addView(paletteRow);pages[APPEARANCE].addView(palette);
        for(int n=0;n<colors.length;n++){
            final int color=n;TextView swatch=label(n==0?I18n.t("A"):"",16,theme.background);swatch.setGravity(Gravity.CENTER);swatch.setContentDescription(I18n.t("Couleur : ")+colorNames[n]);swatch.setFocusable(true);swatch.setOnClickListener(v->{draft.color=colors[color];refresh();});swatches.add(swatch);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(36),dp(36));lp.setMargins(0,dp(5),dp(10),dp(8));paletteRow.addView(swatch,lp);
        }
        rangeGroup=vertical();pages[APPEARANCE].addView(rangeGroup);LinearLayout limits=pair(rangeGroup);min=entry(cell(limits),I18n.t("Minimum de la jauge"),DashboardEditor.num(draft.min),true);max=entry(cell(limits),I18n.t("Maximum de la jauge"),DashboardEditor.num(draft.max),true);rangeHelp=label("",13,theme.muted);rangeGroup.addView(rangeHelp);
        decimalGroup=vertical();valueBasics.addView(decimalGroup,0);String[] precisionNames=new String[DashboardLayout.MAX_PRECISION-DashboardLayout.MIN_PRECISION+2];precisionNames[0]=I18n.t("Auto (DBC)");for(int n=1;n<precisionNames.length;n++){int value=n-1+DashboardLayout.MIN_PRECISION;precisionNames[n]=value+I18n.t(" · pas de ")+I18n.number(Math.pow(10,-value),Math.max(0,value));}decimals=selectField(decimalGroup,I18n.t("Précision"),precisionNames,draft.autoPrecision?0:draft.decimals-DashboardLayout.MIN_PRECISION+1);precisionHelp=label("",13,theme.muted);decimalGroup.addView(precisionHelp);
        textGroup=vertical();pages[APPEARANCE].addView(textGroup);EditText thresholdField=overlay?null:entry(textGroup,I18n.t("Seuil d’alerte"),DashboardEditor.num(draft.threshold),true);LinearLayout texts=pair(textGroup);on=entry(cell(texts),I18n.t("Texte actif"),draft.onText,false);off=entry(cell(texts),I18n.t("Texte inactif"),draft.offText,false);if(overlay)help(textGroup,I18n.t("Le seuil se règle dans Déclenchement."));
        if(special)help(pages[APPEARANCE],I18n.t("La présentation de ce widget est dédiée à sa fonction."));
        if(overlay){
            width=height=column=row=dashboardPage=null;map=null;
            trigger=selectField(pages[TRIGGER],I18n.t("Déclencheur"),DashboardEditor.TRIGGER_NAMES,DashboardEditor.index(DashboardEditor.TRIGGERS,draft.trigger));
            seconds=entry(pages[TRIGGER],I18n.t("Durée sur changement (secondes)"),Integer.toString(draft.seconds),true);durationGroup=(LinearLayout)seconds.getParent();
            hysteresis=entry(pages[TRIGGER],I18n.t("Marge de réarmement"),DashboardEditor.num(draft.hysteresis),true);
            help(pages[TRIGGER],I18n.t("Pour une alerte sous un seuil : une marge de 2 évite le clignotement et masque l’alerte 2 unités au-dessus du seuil."));
            DashboardEditor.action(a,pages[TRIGGER],I18n.t("Conditions d’affichage…"),()->OverlayConditionEditor.show(a,draft.condition,condition->{draft.condition=condition;preview.reset();refresh();}));
            priority=entry(pages[TRIGGER],I18n.t("Priorité (0 à 100)"),Integer.toString(draft.priority),true);help(pages[TRIGGER],I18n.t("Une priorité plus élevée passe devant les autres overlays."));
            thresholdField=entry(pages[TRIGGER],I18n.t("Seuil d’alerte"),DashboardEditor.num(draft.threshold),true);
            caption(pages[PLACEMENT],I18n.t("ANCRAGE SUR L’ÉCRAN"));
            for(int y=0;y<3;y++){LinearLayout anchorRow=pair(pages[PLACEMENT]);for(int x=0;x<3;x++){
                final int index=y*3+x;TextView anchor=label(DashboardEditor.POSITION_NAMES[index],13,theme.muted);anchor.setGravity(Gravity.CENTER);anchor.setMaxLines(2);anchor.setPadding(dp(4),dp(4),dp(4),dp(4));anchor.setContentDescription(I18n.t("Position : ")+DashboardEditor.POSITION_NAMES[index]);anchor.setFocusable(true);anchor.setOnClickListener(v->{draft.position=DashboardEditor.POSITIONS[index];refresh();});anchors.add(anchor);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(40),1);lp.setMargins(0,0,dp(5),dp(5));anchorRow.addView(anchor,lp);
            }}
            scaleCaption=label("",13,theme.muted);scaleCaption.setPadding(0,dp(8),0,dp(3));pages[PLACEMENT].addView(scaleCaption);overlaySize=new SeekBar(a);overlaySize.setMax(150);overlaySize.setProgress(draft.size-50);overlaySize.setContentDescription(I18n.t("Taille de l’overlay"));pages[PLACEMENT].addView(overlaySize,new LinearLayout.LayoutParams(-1,dp(44)));
            triggerSourceGroup=vertical();pages[TRIGGER].addView(triggerSourceGroup);source(triggerSourceGroup,I18n.t("Source du déclencheur (optionnelle)"),"trigger");help(pages[TRIGGER],PortablePanels.isPanel(draft.type)?I18n.t("Sans source dédiée, le déclencheur Sur changement surveille les champs du panneau. Une source dédiée remplace cette surveillance. Les conversions se règlent dans Valeurs."):I18n.t("Sans source dédiée, la condition utilise la valeur du widget. Les conversions se règlent dans Valeurs."));
            help(pages[PLACEMENT],I18n.t("L’overlay pourra aussi être déplacé au doigt une fois affiché."));
            if(!android.provider.Settings.canDrawOverlays(a))DashboardEditor.action(a,pages[PLACEMENT],I18n.t("Autoriser les overlays Android"),()->a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+a.getPackageName()))));
        }else{
            trigger=null;seconds=null;priority=null;overlaySize=null;durationGroup=null;triggerSourceGroup=null;scaleCaption=null;
        presetSizes(pages[PLACEMENT]);
        caption(pages[PLACEMENT],I18n.t("TAILLE DU WIDGET"));LinearLayout size=pair(pages[PLACEMENT]);width=selectField(cell(size),"Largeur (cases)",DashboardEditor.numbers(8),draft.w-1);height=selectField(cell(size),"Hauteur (cases)",DashboardEditor.numbers(5),draft.h-1);
        String[] pageNames=new String[dashboardPages.length()];for(int n=0;n<pageNames.length;n++)pageNames[n]=DashboardPages.title(dashboardPages,n);dashboardPage=selectField(pages[PLACEMENT],I18n.t("Page du widget"),pageNames,DashboardPages.index(dashboardPages,draft.page),false);
        LinearLayout locationHeading=new LinearLayout(a);locationHeading.setGravity(Gravity.CENTER_VERTICAL);pages[PLACEMENT].addView(locationHeading,new LinearLayout.LayoutParams(-1,dp(38)));locationHeading.addView(label(I18n.t("EMPLACEMENT SUR LA GRILLE"),12,theme.muted),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout position=pair(pages[PLACEMENT]);position.setVisibility(View.GONE);column=selectField(cell(position),I18n.t("Colonne"),DashboardEditor.numbers(8),draft.x);row=selectField(cell(position),I18n.t("Ligne"),DashboardEditor.numbers(5),draft.y);
        TextView precise=label(I18n.t("Position précise"),13,theme.accent);precise.setPadding(dp(8),dp(8),0,dp(8));precise.setFocusable(true);precise.setOnClickListener(v->{boolean open=position.getVisibility()==View.VISIBLE;position.setVisibility(open?View.GONE:View.VISIBLE);precise.setSelected(!open);});locationHeading.addView(precise);
        map=new PlacementMap();map.setContentDescription(I18n.t("Emplacement du widget sur la grille 8 par 5"));pages[PLACEMENT].addView(map,new LinearLayout.LayoutParams(-1,dp(144)));help(pages[PLACEMENT],I18n.t("Touchez une case libre, ou déplacez le widget au doigt sur l’accueil."));
        }
        threshold=thresholdField;
        error=label("",14,0xfff87171);error.setPadding(dp(4),dp(6),dp(4),dp(6));error.setContentDescription(I18n.t("Erreur de configuration"));error.setVisibility(View.GONE);root.addView(error);
        LinearLayout footer=new LinearLayout(a);footer.setGravity(Gravity.CENTER_VERTICAL);root.addView(footer,new LinearLayout.LayoutParams(-1,dp(58)));
        if(!fresh){Button remove=button(wide?I18n.t("Supprimer"):"",false,()->new AlertDialog.Builder(a).setTitle(I18n.t("Supprimer « ")+original.title+" » ?").setMessage(overlay?I18n.t("L’overlay sera retiré de vos superpositions."):I18n.t("Le widget sera retiré de votre tableau de bord.")).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Confirmer la suppression"),(d,w)->{delete.run();dialog.dismiss();}).show());remove.setContentDescription(I18n.t("Supprimer"));remove.setTextColor(0xfff87171);if(!wide){int id=a.getResources().getIdentifier("lucide_trash","drawable",a.getPackageName());if(id!=0){android.graphics.drawable.Drawable iconDelete=a.getDrawable(id).mutate();iconDelete.setTint(0xfff87171);iconDelete.setBounds(0,0,dp(22),dp(22));remove.setCompoundDrawables(iconDelete,null,null,null);}remove.setPadding(dp(12),0,dp(12),0);remove.setMinWidth(dp(46));remove.setMinimumWidth(dp(46));}footer.addView(remove,new LinearLayout.LayoutParams(-2,dp(44)));}
        footer.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));Button cancel=button(I18n.t("Annuler"),false,()->dialog.dismiss());footer.addView(cancel,new LinearLayout.LayoutParams(-2,dp(44)));Button commit=button(I18n.t("Enregistrer"),true,this::commit);LinearLayout.LayoutParams saveParams=new LinearLayout.LayoutParams(-2,dp(44));saveParams.setMargins(dp(10),0,0,0);footer.addView(commit,saveParams);
        TextWatcher changed=new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){refresh();}public void afterTextChanged(Editable e){}};
        for(EditText field:new EditText[]{title,unit,min,max,threshold,on,off})field.addTextChangedListener(changed);
        AdapterView.OnItemSelectedListener selected=new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){refresh();}public void onNothingSelected(AdapterView<?> p){}};
        ready=true;for(Spinner field:new Spinner[]{renderer,decimals,width,height,column,row,dashboardPage,trigger,bodyStyle,levelMode})if(field!=null)field.setOnItemSelectedListener(selected);
        if(seconds!=null)seconds.addTextChangedListener(changed);if(priority!=null)priority.addTextChangedListener(changed);if(overlaySize!=null)overlaySize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int progress,boolean user){refresh();}public void onStartTrackingTouch(SeekBar bar){}public void onStopTrackingTouch(SeekBar bar){}});enabled.setOnCheckedChangeListener((v,checked)->refresh());automaticUnit.setOnCheckedChangeListener((v,checked)->refresh());dialog.setOnDismissListener(d->stop());root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){stop();}});dialog.setContentView(root);select(0);
    }
    private void open(){
        if(a.isDestroyed()||a.isFinishing())return;
        Window window=dialog.getWindow();window.setBackgroundDrawable(surface(theme.background,18));window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);dialog.show();UiNavigation.track(dialog);window.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        window.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-dp(24),dp(1060)),Math.min(a.getResources().getDisplayMetrics().heightPixels-dp(24),dp(680)));a.getApplication().registerActivityLifecycleCallbacks(lifecycle);observing=true;handler.post(live);
    }
    private void stop(){handler.removeCallbacksAndMessages(null);if(observing){observing=false;a.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);}}
    private void presetSizes(LinearLayout parent){
        caption(parent,I18n.t("TAILLES PRÉDÉFINIES"));String[] names={I18n.t("Compact"),I18n.t("Petit"),I18n.t("Carré"),I18n.t("Large"),I18n.t("Vertical"),I18n.t("Pleine page")};int[][] shapes={{1,1},{2,1},{2,2},{4,2},{2,3},{8,5}};
        for(int row=0;row<2;row++){LinearLayout line=pair(parent);for(int col=0;col<3;col++){int n=row*3+col,w=shapes[n][0],h=shapes[n][1];TextView button=label(names[n]+"\n"+w+" × "+h,14,theme.muted);button.setGravity(Gravity.CENTER);button.setPadding(dp(6),dp(4),dp(6),dp(4));button.setContentDescription(I18n.t("Taille prédéfinie : ")+names[n]+" "+w+" × "+h);button.setTag(shapes[n]);button.setFocusable(true);button.setOnClickListener(v->applySize(w,h));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(54),1);lp.setMargins(0,0,col==2?0:dp(6),dp(6));line.addView(button,lp);sizePresets.add(button);}}
    }
    private void applySize(int columns,int rows){width.setSelection(columns-1);height.setSelection(rows-1);}
    private void select(int tab){for(int n=0;n<pages.length;n++){scrolls[n].setVisibility(n==tab?View.VISIBLE:View.GONE);tabs[n].setSelected(n==tab);tabs[n].setTextColor(n==tab?theme.text:theme.muted);tabs[n].setTypeface(null,n==tab?Typeface.BOLD:Typeface.NORMAL);tabs[n].setBackground(n==tab?surface(theme.raised,8):null);}}
    private boolean range(){return Arrays.asList("dial","arc","segments","bar","vertical","history").contains(draft.renderer);}
    private boolean automaticRange(){return DashboardLayout.percentLevel(draft)||(overlay||DashboardLayout.level(draft))&&draft.source.key.equals("dbc");}
    private boolean needsThreshold(){return draft.renderer.equals("condition")||overlay&&(draft.trigger.equals("above")||draft.trigger.equals("below"));}
    private void read(boolean strict){
        if(levelMode!=null)draft.levelMode=levelMode.getSelectedItemPosition()==1?"percent":"direct";
        draft.title=title.getText().toString().trim();if(strict&&draft.title.isEmpty())throw new Invalid(title,0,overlay?I18n.t("Donnez un titre à l’overlay."):"Donnez un titre au widget.");
        draft.unit=automaticUnit.isChecked()?"auto":unit.getText().toString().trim();draft.enabled=enabled.isChecked();if(bodyStyle!=null)draft.doors=bodyStyle.getSelectedItemPosition()==0?3:5;if(renderer!=null)draft.renderer=DashboardEditor.RENDERERS[renderer.getSelectedItemPosition()];draft.autoPrecision=decimals.getSelectedItemPosition()==0;if(!draft.autoPrecision)draft.decimals=decimals.getSelectedItemPosition()-1+DashboardLayout.MIN_PRECISION;
        if(overlay){draft.trigger=DashboardEditor.TRIGGERS[trigger.getSelectedItemPosition()];draft.size=overlaySize.getProgress()+50;if(draft.trigger.equals("change")){double duration=number(seconds,draft.seconds,strict,TRIGGER);if(duration>=1&&duration<=120&&duration==Math.rint(duration))draft.seconds=(int)duration;else if(strict)throw new Invalid(seconds,TRIGGER,I18n.t("Choisissez une durée entière de 1 à 120 secondes."));}}
        if(overlay){double margin=number(hysteresis,draft.hysteresis,strict,TRIGGER);if(margin>=0)draft.hysteresis=margin;else if(strict)throw new Invalid(hysteresis,TRIGGER,I18n.t("La marge doit être positive ou nulle."));double value=number(priority,draft.priority,strict,TRIGGER);if(value>=0&&value<=100&&value==Math.rint(value))draft.priority=(int)value;else if(strict)throw new Invalid(priority,TRIGGER,I18n.t("Choisissez une priorité entière de 0 à 100."));}
        if(range()&&!automaticRange()){double lower=number(min,draft.min,strict,APPEARANCE),upper=number(max,draft.max,strict,APPEARANCE);if(upper>lower){draft.min=lower;draft.max=upper;}else if(strict)throw new Invalid(max,APPEARANCE,I18n.t("Le maximum doit être supérieur au minimum."));}
        if(needsThreshold())draft.threshold=number(threshold,draft.threshold,strict,overlay?TRIGGER:APPEARANCE);draft.onText=on.getText().toString();draft.offText=off.getText().toString();
        if(!overlay){draft.page=DashboardPages.id(dashboardPages,dashboardPage.getSelectedItemPosition());draft.w=width.getSelectedItemPosition()+1;draft.h=height.getSelectedItemPosition()+1;draft.x=column.getSelectedItemPosition();draft.y=row.getSelectedItemPosition();}
        for(SourceFields source:sourceFields)source.read(strict);
        if(range()&&automaticRange()){DashboardLayout.GaugeRange r=DashboardValues.gaugeRange(draft,true,VehicleDbc.getInstance(a).catalogue());if(r.valid){draft.min=r.min;draft.max=r.max;}}
    }
    private double number(EditText field,double fallback,boolean strict,int tab){try{return DashboardEditor.parse(field);}catch(IllegalArgumentException e){if(strict)throw new Invalid(field,tab,"Saisissez un nombre valide.");return fallback;}}
    private void refresh(){
        // Selection callbacks can be posted by Android while the form is being attached.
        if(!ready||syncingRange)return;read(false);rangeGroup.setVisibility(range()?View.VISIBLE:View.GONE);boolean texts=draft.renderer.equals("led")||draft.renderer.equals("condition");textGroup.setVisibility(texts?View.VISIBLE:View.GONE);((View)threshold.getParent()).setVisibility(needsThreshold()?View.VISIBLE:View.GONE);
        syncingRange=true;try{boolean auto=automaticRange(),wasAuto=!min.isEnabled();min.setEnabled(!auto);max.setEnabled(!auto);if(auto){DashboardLayout.GaugeRange r=DashboardValues.gaugeRange(draft,true,VehicleDbc.getInstance(a).catalogue());String low=r.valid?DashboardEditor.num(r.min):"—",high=r.valid?DashboardEditor.num(r.max):"—";if(!min.getText().toString().equals(low))min.setText(low);if(!max.getText().toString().equals(high))max.setText(high);rangeHelp.setText(r.valid?I18n.t("Bornes du signal DBC · conversion appliquée automatiquement."):I18n.t("Plage DBC indisponible pour ce signal."));}else {if(wasAuto){min.setText(DashboardEditor.num(draft.min));max.setText(DashboardEditor.num(draft.max));}rangeHelp.setText(overlay?I18n.t("Plage manuelle · aucune source DBC associée à cet overlay."):I18n.t("Plage manuelle du widget."));}}finally{syncingRange=false;}
        automaticUnit.setVisibility(renderer!=null&&!texts?View.VISIBLE:View.GONE);automaticUnit.setEnabled(!DashboardLayout.percentLevel(draft));((View)unit.getParent()).setVisibility(renderer!=null&&!texts&&!automaticUnit.isChecked()&&!DashboardLayout.percentLevel(draft)?View.VISIBLE:View.GONE);
        decimalGroup.setVisibility((renderer!=null||C4Widgets.isPanel(draft.type)||PortablePanels.isPanel(draft.type))&&!texts?View.VISIBLE:View.GONE);
        DashboardValues values=new DashboardValues(a);int digits=values.precision(draft);precisionHelp.setText(!draft.autoPrecision?I18n.t("Précision manuelle · arrondi d’affichage uniquement."):(C4Widgets.isPanel(draft.type)||PortablePanels.isPanel(draft.type))?I18n.t("Auto DBC · précision calculée pour chaque signal."):draft.source.key.equals("dbc")&&values.catalogue!=null&&draft.source.dbc.equals(values.fingerprint)?I18n.t("Auto DBC · ")+(digits==0?I18n.t("nombre entier"):digits+I18n.t(" décimale")+(digits==1?"":"s"))+I18n.t(", conversion comprise."):I18n.t("Auto DBC · choisissez un signal compatible pour calculer sa précision."));
        for(int n=0;n<swatches.size();n++){View swatch=swatches.get(n);boolean selected=draft.color==colors[n];GradientDrawable bg=surface(colors[n]==0?theme.accent:colors[n],18);bg.setStroke(dp(selected?3:1),selected?theme.text:ThemeUi.alpha(theme.muted,90));swatch.setBackground(bg);swatch.setSelected(selected);}
        for(TextView preset:sizePresets){int[] shape=(int[])preset.getTag();boolean selected=draft.w==shape[0]&&draft.h==shape[1];preset.setSelected(selected);preset.setTextColor(selected?theme.text:theme.muted);GradientDrawable bg=surface(theme.raised,8);bg.setStroke(dp(selected?2:1),selected?theme.accent:ThemeUi.alpha(theme.muted,40));preset.setBackground(bg);}
        if(overlay){((View)hysteresis.getParent()).setVisibility(draft.trigger.equals("above")||draft.trigger.equals("below")?View.VISIBLE:View.GONE);durationGroup.setVisibility(draft.trigger.equals("change")?View.VISIBLE:View.GONE);triggerSourceGroup.setVisibility(draft.trigger.equals("always")||draft.trigger.equals("reverse")?View.GONE:View.VISIBLE);scaleCaption.setText(I18n.t("Taille de l’overlay · ")+draft.size+" %");for(int n=0;n<anchors.size();n++){TextView anchor=anchors.get(n);boolean selected=DashboardEditor.POSITIONS[n].equals(draft.position);anchor.setSelected(selected);anchor.setTextColor(selected?theme.text:theme.muted);GradientDrawable bg=surface(theme.raised,7);bg.setStroke(dp(selected?2:1),selected?theme.accent:ThemeUi.alpha(theme.muted,45));anchor.setBackground(bg);}}
        for(SourceFields source:sourceFields)source.refreshValue(values);
        preview.refresh();if(map!=null)map.invalidate();
    }
    private void commit(){
        error.setVisibility(View.GONE);for(EditText field:new EditText[]{title,min,max,threshold,seconds,priority})if(field!=null)field.setError(null);
        for(SourceFields source:sourceFields)for(EditText field:new EditText[]{source.factor,source.offset,source.lower,source.upper})field.setError(null);
        try{read(true);if(save.save(draft)){dialog.dismiss();return;}select(PLACEMENT);error.setText(overlay?I18n.t("Impossible d’enregistrer l’overlay."):I18n.t("Emplacement indisponible : vérifiez la taille et la position du widget."));error.setVisibility(View.VISIBLE);}
        catch(Invalid e){select(e.tab);error.setText(e.getMessage());error.setVisibility(View.VISIBLE);e.field.setError(e.getMessage());e.field.requestFocus();if(e.field!=title)scrolls[e.tab].post(()->{Rect bounds=new Rect();e.field.getDrawingRect(bounds);((ViewGroup)scrolls[e.tab].getChildAt(0)).offsetDescendantRectToMyCoords(e.field,bounds);scrolls[e.tab].smoothScrollTo(0,Math.max(0,bounds.top-dp(12)));});}
    }
    private void source(LinearLayout parent,String name,String key){DashboardLayout.Source s=draft.inputs.get(key);if(s==null)s=new DashboardLayout.Source(PortablePanels.isPanel(draft.type)||C4Widgets.isPanel(draft.type)||key.equals("parkingVisible")||key.equals("trigger")?"":key);sourceEditor(parent,name,s,key,picked->{draft.inputs.put(key,picked);preview.reset();refresh();});}
    private void sourceEditor(LinearLayout parent,String name,DashboardLayout.Source initial,String key,DashboardEditor.SourceSelected selected){sourceFields.add(new SourceFields(parent,name,initial,key,selected));}
    /** Conversion belongs to the widget draft; choosing/clearing a source never opens another editor. */
    private final class SourceFields {
        final LinearLayout details;final Button choose,settings;final EditText factor,offset,lower,upper,alias,fieldUnit;final String heading,key;final int tab;
        DashboardLayout.Source value;boolean writing;
        SourceFields(LinearLayout parent,String name,DashboardLayout.Source initial,String input,DashboardEditor.SourceSelected selected){
            heading=name;key=input;tab=VALUES;value=initial.copy();
            choose=DashboardEditor.action(a,parent,name+" : "+DashboardEditor.sourceName(value),()->{});
            boolean portable=PortablePanels.isPanel(draft.type);
            alias=portable&&!key.equals("trigger")?entry(parent,I18n.t("Libellé · ")+name,value.label,false):null;
            fieldUnit=portable&&!key.equals("trigger")?entry(parent,I18n.t("Unité · ")+name,value.unit,false):null;
            if(alias!=null)alias.setHint(I18n.t("Libellé du champ (facultatif)"));if(fieldUnit!=null)fieldUnit.setHint(I18n.t("auto, km/h, °C… (vide : aucune)"));
            settings=DashboardEditor.action(a,pages[VALUES],key.isEmpty()?I18n.t("Conversion du signal"):name+I18n.t(" · Conversion"),()->{});settings.setContentDescription(key.isEmpty()?I18n.t("Conversion du signal"):I18n.t("Conversion · ")+name);settings.setVisibility(value.key.isEmpty()?View.GONE:View.VISIBLE);
            details=vertical();details.setPadding(dp(8),0,0,dp(8));pages[VALUES].addView(details);details.setVisibility(View.GONE);
            Button decoder=DashboardEditor.action(a,details,I18n.t("Signaux associés au décodage…"),()->{if(value.recipe.isEmpty()){Toast.makeText(a,I18n.t("Aucun décodage associé à ce signal."),Toast.LENGTH_SHORT).show();return;}DecoderSourceEditor.show(a,value,recipe->{value.recipe=recipe;selected.set(value);preview.reset();refresh();});});
            decoder.setVisibility(value.recipe.isEmpty()?View.GONE:View.VISIBLE);
            LinearLayout conversion=pair(details);factor=entry(cell(conversion),I18n.t("Facteur du signal"),DashboardEditor.num(value.factor),true);offset=entry(cell(conversion),I18n.t("Décalage du signal"),DashboardEditor.num(value.offset),true);
            LinearLayout limits=pair(details);lower=entry(cell(limits),I18n.t("Minimum du signal / capteur"),DashboardEditor.num(value.min),true);upper=entry(cell(limits),I18n.t("Maximum du signal / capteur"),DashboardEditor.num(value.max),true);
            DashboardEditor.SourceSelected receive=picked->{
                writing=true;value=picked.copy();if(alias!=null)value.label=alias.getText().toString().trim();if(fieldUnit!=null){String manualUnit=fieldUnit.getText().toString().trim();if(manualUnit.equalsIgnoreCase("auto"))fieldUnit.setText(value.unit);else value.unit=manualUnit;}factor.setText(DashboardEditor.num(value.factor));offset.setText(DashboardEditor.num(value.offset));lower.setText(DashboardEditor.num(value.min));upper.setText(DashboardEditor.num(value.max));writing=false;
                choose.setText(heading+" : "+DashboardEditor.sourceName(value));settings.setVisibility(value.key.isEmpty()?View.GONE:View.VISIBLE);details.setVisibility(View.GONE);settings.setSelected(false);if(value.key.equals("dbc")&&!key.equals("trigger")){draft.autoPrecision=true;decimals.setSelection(0);}selected.set(value);
            };
            choose.setOnClickListener(v->{if(portable)DashboardEditor.choosePortableSource(a,value.copy(),receive);else DashboardEditor.chooseSource(a,value.copy(),receive);});
            settings.setOnClickListener(v->{boolean open=details.getVisibility()!=View.VISIBLE;details.setVisibility(open?View.VISIBLE:View.GONE);settings.setSelected(open);});
            TextWatcher changed=new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(writing)return;read(false);selected.set(value);}public void afterTextChanged(Editable s){}};
            for(EditText field:new EditText[]{factor,offset,lower,upper})field.addTextChangedListener(changed);
            if(alias!=null)alias.addTextChangedListener(changed);if(fieldUnit!=null)fieldUnit.addTextChangedListener(changed);
        }
        void refreshValue(DashboardValues values){
            String shown="—",unit="";
            if(!value.key.isEmpty()){
                if(PortablePanels.isPanel(draft.type)&&!key.equals("trigger")){
                    PortablePanels.Panel panel=values.portable(draft);shown=panel.display(key);unit=panel.unit(key);
                }else{
                    boolean state=key.isEmpty()&&(draft.renderer.equals("led")||draft.renderer.equals("condition"));
                    double number=key.isEmpty()?(state?values.read(draft):values.displayValue(draft)):values.read(value);
                    if(DashboardLayout.finite(number)){
                        int precision=key.isEmpty()?values.precision(draft):draft.autoPrecision?values.precision(value,draft.decimals):draft.decimals;
                        shown=I18n.number(number,precision);
                        unit=key.isEmpty()?values.unit(draft):C4Widgets.isPanel(draft.type)&&!key.equals("trigger")?C4Widgets.unit(draft.type,key):values.catalogue!=null&&value.key.equals("dbc")&&value.dbc.equals(values.fingerprint)?values.catalogue.signalUnit(value.signal):"";
                        if(state){shown=(draft.renderer.equals("led")?number!=0:number>draft.threshold)?I18n.widgetStateText(draft,true):I18n.widgetStateText(draft,false);unit="";}
                    }else{
                        String text=values.readText(value);if(text!=null)shown=text;
                    }
                }
            }
            String suffix="\nValeur finale : "+shown+(unit.isEmpty()?"":" "+unit);
            String sourceLabel=heading+" : "+DashboardEditor.sourceName(value);
            choose.setContentDescription(sourceLabel);choose.setText(sourceLabel+suffix);
            settings.setText((key.isEmpty()?I18n.t("Conversion du signal"):heading+I18n.t(" · Conversion"))+suffix);
        }
        void read(boolean strict){
            if(alias!=null)value.label=alias.getText().toString().trim();if(fieldUnit!=null)value.unit=fieldUnit.getText().toString().trim();
            if(value.key.isEmpty()||key.equals("trigger")&&(draft.trigger.equals("always")||draft.trigger.equals("reverse")))return;
            try{double nextFactor=number(factor,value.factor,strict,tab),nextOffset=number(offset,value.offset,strict,tab),minValue=number(lower,value.min,strict,tab),maxValue=number(upper,value.max,strict,tab);
                if(maxValue<=minValue){if(strict)throw new Invalid(upper,tab,I18n.t("Le maximum du signal doit dépasser le minimum."));return;}
                value.factor=nextFactor;value.offset=nextOffset;value.min=minValue;value.max=maxValue;
            }catch(Invalid error){for(View ancestor=details;ancestor!=pages[tab];ancestor=(View)ancestor.getParent())ancestor.setVisibility(View.VISIBLE);settings.setSelected(true);throw error;}
        }
    }
    private static final class Invalid extends IllegalArgumentException {final EditText field;final int tab;Invalid(EditText field,int tab,String message){super(message);this.field=field;this.tab=tab;}}
    private final class Preview extends LinearLayout {
        final FrameLayout frame;final TextView heading,summary,source;DashboardTile tile;
        Preview(){super(a);setOrientation(VERTICAL);setPadding(dp(14),dp(14),dp(14),dp(14));setBackground(surface(theme.surface,14));heading=label(I18n.t("APERÇU EN DIRECT"),12,theme.muted);heading.setLetterSpacing(.10f);addView(heading);frame=new FrameLayout(a);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.setMargins(0,dp(12),0,dp(12));addView(frame,lp);summary=label("",14,theme.text);summary.setGravity(Gravity.CENTER);addView(summary);source=label("",12,theme.muted);source.setGravity(Gravity.CENTER);source.setMaxLines(2);source.setEllipsize(TextUtils.TruncateAt.END);source.setPadding(0,dp(6),0,0);addView(source);reset();frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->resize());}
        void reset(){frame.removeAllViews();tile=new DashboardTile(a,draft);tile.overlay(overlay);tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);frame.addView(tile,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));}
        void refresh(){tile.setContentDescription((overlay?I18n.t("Aperçu de l’overlay : "):I18n.t("Aperçu du widget : "))+draft.title);DashboardValues liveValues=new DashboardValues(a);boolean example=!liveValues.available(draft);tile.update(example?DashboardValues.example(liveValues,draft):liveValues);heading.setText(example?I18n.t("EXEMPLE VISUEL"):I18n.t("APERÇU EN DIRECT"));summary.setText(overlay?draft.size+" % · "+DashboardEditor.POSITION_NAMES[DashboardEditor.index(DashboardEditor.POSITIONS,draft.position)]:draft.w+" × "+draft.h+I18n.t(" cases"));source.setText(PortablePanels.isPanel(draft.type)?PortablePanels.keys(draft.type).length+I18n.t(" champs configurables"):C4Widgets.isPanel(draft.type)?C4Widgets.keys(draft.type).length+I18n.t(" mesures configurables"):draft.source.key.isEmpty()?(renderer==null?I18n.t("Données automatiques"):I18n.t("Choisissez une source dans Signaux")):DashboardEditor.sourceName(draft.source));resize();}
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
    private Spinner selectField(LinearLayout parent,String name,String[] values,int selected){return selectField(parent,name,values,selected,true);}
    private Spinner selectField(LinearLayout parent,String name,String[] values,int selected,boolean translate){LinearLayout field=vertical();field.setPadding(0,0,0,dp(12));parent.addView(field);TextView title=label(name,13,theme.muted);title.setPadding(0,0,0,dp(5));field.addView(title);Spinner spinner=new Spinner(a,Spinner.MODE_DIALOG);spinner.setPrompt(name);ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,translate?I18n.labels(values):values){private View style(View view){TextView t=(TextView)view;t.setTextColor(theme.text);t.setTextSize(15);t.setPadding(dp(12),dp(10),dp(12),dp(10));t.setBackgroundColor(theme.raised);return t;}public View getView(int p,View v,ViewGroup g){return style(super.getView(p,v,g));}public View getDropDownView(int p,View v,ViewGroup g){return style(super.getDropDownView(p,v,g));}};spinner.setAdapter(adapter);spinner.setSelection(Math.max(0,selected));spinner.setContentDescription(name);spinner.setBackground(surface(theme.raised,8));field.addView(spinner,new LinearLayout.LayoutParams(-1,dp(44)));return spinner;}
    private Button button(String text,boolean primary,Runnable action){Button b=new Button(a);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?theme.background:theme.text);b.setBackground(surface(primary?theme.accent:theme.raised,9));b.setPadding(dp(18),0,dp(18),0);b.setOnClickListener(v->action.run());return b;}
}
