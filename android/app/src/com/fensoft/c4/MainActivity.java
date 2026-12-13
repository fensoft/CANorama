package com.fensoft.c4;

import android.app.Activity;
import android.os.Bundle;
import android.app.AlertDialog;
import android.os.Handler;
import android.graphics.Color;
import android.view.View;
import android.widget.*;



import org.json.JSONObject;
import java.io.*;
import java.net.*;

import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity implements VehicleDbc.Listener {
    @Override public void onDbcChanged(){
        DashboardConfig.migrateDisplays(this);
        if("CAN logger".equals(page)&&live!=null&&canDbcInfo!=null){
            // Background DBC/status updates must not replace the active search editor.
            canDbcInfo.setText(vehicleDbc.summary());refreshCaptureStatus();renderCanLog();
        }else if("Réglages".equals(page)&&settingsPanel!=null){refreshSettingsHub();}
        else showScreen();
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LegacyDashboardMigration.initialize(this);
        AdbStartup.applyIfEnabled(this);
        YLogSettings.applyAtStartup(this,saved!=null);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); applyFullscreen();
        android.content.Intent service = new android.content.Intent(this, SimulationService.class);
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
        vehicleStore=new VehicleStore(this);
        loadData();
        settingsState.category=getPreferences(MODE_PRIVATE).getString("settings_category","overview");
        settingsState.restore(saved);canSettingsState.restore(saved);
        layoutEditing=saved!=null&&saved.getBoolean("dashboard.editing",false);
        if(saved!=null){canSearch=saved.getString("can.search","");canLatest=saved.getBoolean("can.latest",false);if("CAN logger".equals(saved.getString("settings.screen")))page="CAN logger";}
        if(saved!=null&&"Réglages".equals(saved.getString("settings.screen")))page="Réglages";
        vehicleDbc=VehicleDbc.getInstance(this);
        dashboardBackup=new DashboardBackupUi(this,new DashboardBackupUi.Host(){public boolean editing(){return layoutEditing;}public void enableEditing(){setLayoutEditing(true);}public void refreshed(){showScreen();}});
        String voicePage=getIntent().getStringExtra(VoiceActions.PAGE_EXTRA);getIntent().removeExtra(VoiceActions.PAGE_EXTRA);if(VoiceActions.pageAllowed(voicePage))page=voicePage;
        updater=new AppUpdater(this);
        showScreen();
        vehicleDbc.restore(this,()->showScreen());
        handler.post(tick);
        registerReceiver(navigationActions,new android.content.IntentFilter("com.fensoft.c4.UI_NAVIGATION"),"com.fensoft.c4.permission.INTERNAL_CAMERA",null);
        handler.post(()->updater.check(false));
        if(!getPreferences(MODE_PRIVATE).getBoolean("home_prompt_shown",false)){getPreferences(MODE_PRIVATE).edit().putBoolean("home_prompt_shown",true).apply();new AlertDialog.Builder(this).setTitle(I18n.t("Écran d’accueil par défaut")).setMessage(I18n.t("Utiliser CANorama comme écran d’accueil de l’autoradio ? Android vous proposera de choisir l’application par défaut.")).setNegativeButton(I18n.t("Plus tard"),null).setPositiveButton(I18n.t("Choisir"),(dialog,which)->openHomeSettings()).show();}
    }
    private void openHomeSettings(){try{if(android.os.Build.VERSION.SDK_INT>=29){android.app.role.RoleManager roles=(android.app.role.RoleManager)getSystemService(ROLE_SERVICE);if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)){if(roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)){Toast.makeText(this,I18n.t("CANorama est déjà l’écran d’accueil"),Toast.LENGTH_SHORT).show();return;}startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME),1001);return;}}startActivity(new android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS));}catch(RuntimeException e){Toast.makeText(this,I18n.t("Ouvrez les paramètres Android pour choisir l’écran d’accueil"),Toast.LENGTH_LONG).show();}}
    private void applyFullscreen(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus)applyFullscreen();}
    private final Handler handler = new Handler();
    private String page = "Trajet", bus = "Confort";
    private boolean capture = false, paused = false;
    private static volatile boolean savingCapture;
    private static volatile boolean mutatingCaptures;
    private TextView captureStatus,canDbcInfo;
    private View syncRetry;
    private String pausedLog = "";
    private String canSearch="";
    private boolean canLatest;
    private List<String> pausedCanLog=Collections.emptyList(),pausedCanLatest=Collections.emptyList();
    private long tripStart = 0, lastTick = System.currentTimeMillis(), tripRecordId = 0;
    private VehicleStore vehicleStore; private VehicleDbc vehicleDbc; private boolean tripDataComplete=true;
    private double distance = 0, litres = 0;
    private final ArrayList<String> frames = new ArrayList<>(), markers = new ArrayList<>(), definitions = new ArrayList<>(), mappings = new ArrayList<>(), trips = new ArrayList<>();
    private LinearLayout body;
    private LinearLayout screenRoot;
    private View shortcutView;
    private String renderedShortcuts="";
    private boolean layoutEditing;
    // Kept on the activity: the first click may rebuild the shortcut bar.
    private long lastDashboardClick;
    private SettingsPanel settingsPanel;
    private final SettingsPanel.State settingsState=new SettingsPanel.State();
    private final CanSettingsState canSettingsState=new CanSettingsState();
    private TextView trash;
    private final ArrayList<String> shortcuts=new ArrayList<>();
    private final Set<String> expandedAssociations=new HashSet<>();
    private final ArrayList<Runnable> associationValueRefreshes=new ArrayList<>();
    private TextView live,tripDuration,tripDistance,tripClimate;
    private GaugeView speedGauge,rpmGauge,tempGauge,consumptionGauge;
    private DashboardGrid dashboardGrid;
    private DashboardBackupUi dashboardBackup;
    private final android.content.BroadcastReceiver navigationActions=new android.content.BroadcastReceiver(){public void onReceive(android.content.Context c,android.content.Intent i){if(i.getStringExtra("action")!=null&&i.getStringExtra("action").startsWith("Focus ")){UiNavigation.focus(MainActivity.this,i.getStringExtra("action"));return;}if("Accueil Android".equals(i.getStringExtra("action"))){while(UiNavigation.closeTop()){}page="Trajet";showScreen();}else if(!UiNavigation.closeTop()&&!backCanSettings()){page="Trajet";showScreen();}}};
    private final ArrayList<Sample> history=new ArrayList<>();
    private String lastButton = "", output = "ouverte";
    private AppUpdater updater;
    private boolean refreshLearningOnResume;
    private SignalLearningScreen learningScreen;
    private final Runnable tick = new Runnable() { public void run() {
        long now=System.currentTimeMillis(); double seconds=Math.min((now-lastTick)/1000.0,5); lastTick=now;
        JSONObject s=snapshot();
        tripStart=s.optLong("tripStarted",0);distance=s.optDouble("tripDistance",0);litres=s.optDouble("tripLitres",0);
        history.add(new Sample(now,s.optDouble("speed",Double.NaN),s.optDouble("rpm",Double.NaN),s.optDouble("temp",Double.NaN),s.has("averageFuel")?s.optDouble("averageFuel",Double.NaN):s.has("speed")&&s.has("fuel")&&tripStart>0&&distance>0?litres/distance*100:Double.NaN));while(!history.isEmpty()&&history.get(0).time<now-300000)history.remove(0);
        String button=s.optString("button");
        if(!button.equals(lastButton)) { output="ouverte"; if(!button.isEmpty()) for(String m:mappings) if(m.toLowerCase(Locale.ROOT).startsWith(button.toLowerCase(Locale.ROOT)+" →")) { output=m; break; } lastButton=button; }
        if("Réglages".equals(page)&&"associations".equals(settingsState.category))for(Runnable refresh:associationValueRefreshes)refresh.run();
        refreshLive(s,now); handler.postDelayed(this,1000);
        if(ThemeUi.dark(MainActivity.this)&&!android.provider.Settings.canDrawOverlays(MainActivity.this)&&!DarkScreen.dialogShowing)DarkScreen.show(MainActivity.this);
    }};
    private JSONObject snapshot() { return SimulationService.snapshot(); }
    private void loadData() {
        android.content.SharedPreferences p=getPreferences(MODE_PRIVATE);
        readList(p,"shortcuts",shortcuts);for(int i=shortcuts.size()-1;i>=0;i--)try{if(Arrays.asList("DBC","Mesures","Association","Apprentissage").contains(new JSONObject(shortcuts.get(i)).optString("page")))shortcuts.remove(i);}catch(Exception ignored){}if(!p.getBoolean("internal_shortcuts_added",false)){for(int i=internalPages.length-1;i>=0;i--)shortcuts.add(0,internalItem(internalPages[i]));p.edit().putBoolean("internal_shortcuts_added",true).apply();}if(!p.getBoolean("history_shortcut_added",false)){shortcuts.add(internalItem("Historique"));p.edit().putBoolean("history_shortcut_added",true).apply();}readList(p,"definitions",definitions);readList(p,"mappings",mappings);readList(p,"trips",trips);if(!p.getBoolean("cvbs_shortcut_added",false)){shortcuts.add(internalItem("CVBS"));p.edit().putBoolean("cvbs_shortcut_added",true).apply();}persist();
    }
    private void readList(android.content.SharedPreferences p,String key,ArrayList<String> target){try{org.json.JSONArray a=new org.json.JSONArray(p.getString(key,"[]"));for(int i=0;i<a.length();i++){String entry=a.getString(i);if(key.equals("shortcuts"))try{JSONObject item=new JSONObject(entry);if(item.optString("page").equals("Apprentissage")||item.optString("page").equals("Association")){item.put("page","Association");item.put("label","Association");entry=item.toString();}}catch(Exception ignored){}target.add(entry);}}catch(Exception ignored){}}
    private void persist(){getPreferences(MODE_PRIVATE).edit().putString("shortcuts",new org.json.JSONArray(shortcuts).toString()).putString("definitions",new org.json.JSONArray(definitions).toString()).putString("mappings",new org.json.JSONArray(mappings).toString()).putString("trips",new org.json.JSONArray(trips).toString()).apply();}
    private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextColor(theme().text);t.setTextSize(size * 1.5f);t.setPadding(12,10,12,10);return t;}
    private LinearLayout metricColumn(LinearLayout row){LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);row.addView(column,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));return column;}
    private TextView metric(LinearLayout parent,String name){LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(16,8,16,8);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(surfaceColor(theme().surface));bg.setCornerRadius(15);card.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(5,5,5,5);parent.addView(card,lp);TextView label=text(name,12);label.setTextColor(theme().muted);card.addView(label);TextView value=text("—",26);value.setTypeface(null,android.graphics.Typeface.BOLD);card.addView(value);return value;}
    private static class Sample {final long time;final double[] values;Sample(long time,double speed,double rpm,double temp,double consumption){this.time=time;values=new double[]{speed,rpm,temp,consumption};}}
    private GaugeView addGauge(LinearLayout row,String title,String unit,int metric){GaugeView gauge=new GaugeView(title,unit,metric);int tileSize=Math.max(180,(int)(((getResources().getDisplayMetrics().widthPixels-80)/4)*0.85f));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,tileSize,1);p.setMargins(6,5,6,5);row.addView(gauge,p);return gauge;}
    private static String twoSignificantDigits(double value){
        if(Double.isNaN(value)||Double.isInfinite(value))return "—";
        java.math.BigDecimal rounded=java.math.BigDecimal.valueOf(value).round(new java.math.MathContext(2,java.math.RoundingMode.HALF_UP)).stripTrailingZeros();
        return rounded.toPlainString().replace('.', I18n.decimalSeparator());
    }
    private class GaugeView extends View {
        final String title,unit;final int metric;final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        GaugeView(String title,String unit,int metric){super(MainActivity.this);this.title=title;this.unit=unit;this.metric=metric;setBackground(rounded(theme().surface,16));setContentDescription(title);}
        protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();long now=System.currentTimeMillis();double max=0,current=Double.NaN;for(Sample sample:history){if(sample.time>=now-300000&&!Double.isNaN(sample.values[metric]))max=Math.max(max,sample.values[metric]);}if(!history.isEmpty())current=history.get(history.size()-1).values[metric];DashboardWidgets.Style widgetStyle=WidgetUi.current(MainActivity.this);if(widgetStyle!=DashboardWidgets.HISTORY){WidgetUi.draw(c,p,theme(),widgetStyle,w,h,title,unit,current,metric);return;}double ceiling=max<=0?1:Math.ceil(max/(Math.pow(10,Math.floor(Math.log10(max)))/2))*(Math.pow(10,Math.floor(Math.log10(max)))/2);float left=14,right=w-14,top=124,bottom=h-14;
            p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(ThemeUi.alpha(theme().muted,55));c.drawRect(left,top,right,bottom,p);c.drawLine(left,(top+bottom)/2,right,(top+bottom)/2,p);p.setStrokeWidth(3);p.setColor(theme().accent);android.graphics.Path line=new android.graphics.Path();boolean active=false;for(Sample sample:history){if(sample.time<now-300000||Double.isNaN(sample.values[metric])){active=false;continue;}float x=left+(right-left)*(sample.time-(now-300000))/300000f;float y=bottom-(float)(Math.max(0,sample.values[metric])/ceiling)*(bottom-top);if(!active){line.moveTo(x,y);active=true;}else line.lineTo(x,y);}c.drawPath(line,p);
            p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(theme().muted);p.setTextSize(24);c.drawText(title,20,29,p);
            p.setColor(theme().text);p.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));p.setTextSize(54);String value=Double.isNaN(current)?"—":metric==0?java.math.BigDecimal.valueOf(current).round(new java.math.MathContext(3,java.math.RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString().replace('.', I18n.decimalSeparator()):metric==3?String.format(I18n.locale(),"%.1f",current):twoSignificantDigits(current);if(p.measureText(value)>w*0.52f)p.setTextSize(54*(w*0.52f)/p.measureText(value));c.drawText(value,20,90,p);float valueWidth=p.measureText(value);p.setTextSize(24);p.setColor(theme().muted);if(p.measureText(unit)>w-46-valueWidth)p.setTextSize(Math.max(12,24*(w-46-valueWidth)/p.measureText(unit)));c.drawText(unit,26+valueWidth,90,p);p.setTextSize(14);p.setColor(theme().muted);c.drawText(I18n.t("MAX ")+twoSignificantDigits(ceiling),26+valueWidth,61,p);p.setTypeface(android.graphics.Typeface.DEFAULT);
            float barLeft=20,barRight=w-20,barY=103;p.setColor(theme().raised);c.drawRoundRect(barLeft,barY,barRight,barY+8,4,4,p);if(!Double.isNaN(current)){p.setColor(theme().accent);c.drawRoundRect(barLeft,barY,barLeft+(barRight-barLeft)*(float)DashboardThemes.fraction(current,ceiling),barY+8,4,4,p);}
        }
    }
    private TextView summaryCard(LinearLayout row,String label){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(14,7,14,7);card.setBackground(rounded(theme().surface,12));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(5,2,5,7);row.addView(card,params);
        TextView caption=new TextView(this);caption.setText(label);caption.setTextSize(15);caption.setTextColor(theme().muted);caption.setSingleLine(true);card.addView(caption);
        TextView value=new TextView(this);value.setTextSize(24);value.setTextColor(theme().text);value.setTypeface(null,android.graphics.Typeface.BOLD);value.setSingleLine(true);value.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(value);return value;
    }
    private void title(String value){TextView t=text(I18n.t(value),22);t.setTextColor(theme().accent);body.addView(t);}
    private Button button(String label, Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(b.getTextSize() / getResources().getDisplayMetrics().scaledDensity * 1.5f);if(b.getBackground()!=null)b.getBackground().mutate().setAlpha(210);b.setTextColor(theme().text);b.setBackground(rounded(theme().raised,10));b.setOnClickListener(v->action.run());return b;}
    private void action(String label,Runnable action){body.addView(button(label,action));}
    private String renderedLanguage="";
    private void showScreen(){
        String language=I18n.language(this);if(!language.equals(renderedLanguage)){if(settingsPanel!=null)settingsPanel.remember();settingsPanel=null;renderedLanguage=language;}
        associationValueRefreshes.clear();
        if("Association".equals(page)||"Apprentissage".equals(page)){page="Réglages";settingsState.category="associations";}
        if("Mesures".equals(page))page="Trajet";
        dashboardGrid=null;
        if("Réglages".equals(page)&&settingsPanel!=null&&settingsPanel.getParent()!=null){
            screenRoot.setBackground(ThemeUi.background(this,selectedBackground()));
            refreshShortcutBar();
            settingsPanel.refresh();refreshLive(snapshot(),System.currentTimeMillis());return;
        }
        if(settingsPanel!=null)settingsPanel.remember();
        settingsPanel=null;
        if(!page.equals("Apprendre"))closeSignalLearning();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackground(ThemeUi.background(this,selectedBackground()));
        screenRoot=root;

        trash=text(I18n.t("🗑  Déposer ici pour supprimer"),17);trash.setGravity(android.view.Gravity.CENTER);trash.setTextColor(Color.WHITE);trash.setBackground(rounded(Color.rgb(132,49,54),12));trash.setVisibility(View.GONE);root.addView(trash,new LinearLayout.LayoutParams(-1,58));trash.setOnDragListener((v,event)->{switch(event.getAction()){case android.view.DragEvent.ACTION_DRAG_STARTED:return event.getLocalState() instanceof String;case android.view.DragEvent.ACTION_DROP:String item=(String)event.getLocalState();boolean removed=shortcuts.remove(item);if(removed)persist();return removed;case android.view.DragEvent.ACTION_DRAG_ENDED:trash.setVisibility(View.GONE);showScreen();return true;default:return true;}});
        ScrollView scroll=new ScrollView(this);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(16,8,16,12);if(page.equals("Apprendre")||page.equals("Réglages")||page.equals("Trajet")){if(page.equals("Réglages")||page.equals("Trajet"))body.setPadding(0,0,0,0);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));}else{scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));}root.addView(bindShortcutBar());setContentView(root);
        live=null;
        switch(page){
            case "Trajet":
                dashboardGrid=new DashboardGrid(this,target->{if("CVBS".equals(target))startActivity(new android.content.Intent(this,CvbsActivity.class));else{page=target;showScreen();}});dashboardGrid.editing(layoutEditing);body.addView(dashboardGrid,new LinearLayout.LayoutParams(-1,0,1));body.addView(dashboardGrid.pageBar(),new LinearLayout.LayoutParams(-1,-2));break;
            case "Entretien": buildObdDiagnostics();break;
            case "Historique": buildTripHistory();break;
            case "CAN logger": buildCanLogger();break;
            case "Apprendre": if(learningScreen!=null)learningScreen.attach(body);break;

            case "CVBS": title("Entrée CVBS");action(I18n.t("Afficher la vidéo"),()->startActivity(new android.content.Intent(this,CvbsActivity.class)));break;
            case "Réglages": buildSettings();break;
        }
        refreshLive(snapshot(),System.currentTimeMillis());
    }
    private void buildObdDiagnostics(){
        TextView heading=new TextView(this);heading.setText(I18n.t("État moteur · signal associé"));heading.setTextSize(24);heading.setTextColor(theme().accent);heading.setPadding(12,10,12,16);body.addView(heading);
        live=new TextView(this);live.setTextSize(19);live.setTextColor(theme().text);live.setLineSpacing(8,1.1f);live.setPadding(20,18,20,18);
        android.graphics.drawable.GradientDrawable panel=rounded(theme().surface,12);panel.setColor(surfaceColor(theme().surface));live.setBackground(panel);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.setMargins(12,0,12,8);body.addView(live,params);
    }
    private String shortcutSignature(){return shortcuts.toString()+"|disposition="+layoutEditing+"|language="+I18n.language(this);}
    private View bindShortcutBar(){shortcutView=shortcutBar();renderedShortcuts=shortcutSignature();return shortcutView;}
    private void refreshShortcutBar(){
        if(shortcutView==null||renderedShortcuts.equals(shortcutSignature()))return;
        View previous=shortcutView;int index=screenRoot.indexOfChild(previous);if(index<0)return;
        int offset=previous instanceof HorizontalScrollView?((HorizontalScrollView)previous).getScrollX():0;
        android.view.ViewGroup.LayoutParams params=previous.getLayoutParams();
        View replacement=bindShortcutBar();screenRoot.removeView(previous);screenRoot.addView(replacement,index,params);
        replacement.post(()->{if(shortcutView==replacement&&replacement instanceof HorizontalScrollView)((HorizontalScrollView)replacement).scrollTo(layoutEditing?0:offset,0);});
    }
    private void setLayoutEditing(boolean enabled){
        if(layoutEditing==enabled)return;layoutEditing=enabled;
        if(dashboardGrid!=null)dashboardGrid.editing(enabled);
        refreshShortcutBar();
        if("Réglages".equals(page)&&settingsPanel!=null)settingsPanel.refresh();
    }
    private void chooseHomeAddition(){
        if(!layoutEditing)return;
        new AlertDialog.Builder(this).setTitle(I18n.t("Ajouter à l’accueil")).setItems(new String[]{I18n.t("Ajouter une icône"),I18n.t("Ajouter un widget"),I18n.t("Ajouter une page")},(dialog,index)->{
            if(index==0){chooseShortcut();return;}
            if(!"Trajet".equals(page)){page="Trajet";showScreen();}
            if(dashboardGrid!=null){if(index==2)dashboardGrid.addPage();else dashboardGrid.add();}
        }).setNegativeButton(I18n.t("Annuler"),null).show();
    }
    private LinearLayout settingsCard(LinearLayout parent,String heading,String description) {
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        int pad=SettingsUi.dp(this,18);card.setPadding(pad,pad,pad,pad);card.setBackground(SettingsUi.surface(this,surfaceColor(theme().surface),12));
        parent.addView(card,new LinearLayout.LayoutParams(-1,-2));
        if(!heading.isEmpty()){TextView title=SettingsUi.label(this,heading,24,theme().accent);title.setTypeface(null,android.graphics.Typeface.BOLD);card.addView(title);}
        if(!description.isEmpty()){TextView detail=SettingsUi.label(this,description,15,theme().muted);detail.setPadding(0,SettingsUi.dp(this,7),0,SettingsUi.dp(this,14));detail.setLineSpacing(SettingsUi.dp(this,2),1f);card.addView(detail);}return card;
    }
    private void settingsAction(LinearLayout card,String label,Runnable task){SettingsUi.action(this,card,label,task);}
    private void buildSettings(){
        settingsPanel=new SettingsPanel(this,settingsState,this::renderSettingsCategory);
        body.addView(settingsPanel,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void renderSettingsCategory(String category,LinearLayout parent){
        parent.setTag("settings-leaf-"+category);live=null;syncRetry=null;associationValueRefreshes.clear();
        if("overview".equals(category)){SettingsHubPages.overview(this,parent,settingsOverview(),this::openSettingsRoute);return;}
        if(category.endsWith("_group")){SettingsHubPages.family(this,parent,category,this::openSettingsRoute);return;}
        switch(category){
            case "plugins":EspPluginsSettings.render(this,parent);break;
            case "can":case "esp_firmware":case "esp_info":case "diagnostics":{
                if(SimulationService.canBridge!=null)SimulationService.canBridge.settingsPage(this,parent,canSettingsState,category,this::openSettingsRoute);
                else{TextView waiting=SettingsUi.status(this,parent,I18n.t("Démarrage du service CAN…"));waiting.setTag("settings-can-starting");}
                if("diagnostics".equals(category)){
                    SettingsUi.action(this,parent,I18n.t("Diagnostic vocal · transcription seule"),()->startActivity(new android.content.Intent(this,CockpitVoiceActivity.class)));
                    SettingsUi.status(this,parent,I18n.t("Diagnostic uniquement : aucune commande exécutée."));
                    SettingsUi.status(this,parent,I18n.t("Maintenance YLog"));YLogSettings.settings(this,parent);
                }
                break;
            }
            case "updates":{
                String version=SettingsHubPages.version(this);
                SettingsHubPages.row(this,parent,"update-summary-android",I18n.t("Mise à jour Android"),"CANorama "+version+(updater==null?"":" · "+updater.settingsSummary()),()->openSettingsRoute("android_updates"));
                String esp=SimulationService.canBridge==null?I18n.t("ESP non connecté"):SimulationService.canBridge.settingsFirmwareVersion();
                SettingsHubPages.row(this,parent,"update-summary-esp",I18n.t("Firmware ESP"),esp,()->openSettingsRoute("esp_firmware"));
                SettingsUi.status(this,parent,I18n.t("Android demande une confirmation pour installer l’application. Le firmware ESP suit la version cible choisie ; les versions de développement restent protégées."));break;
            }
            case "android_updates":if(updater!=null)updater.settings(parent);break;
            case "vehicle":{
                vehicleDbc.settings(this,parent,()->showScreen());live=(TextView)parent.findViewWithTag(SettingsUi.STATUS_TAG);break;
            }
            case "favorites":FavoriteSignalsUi.render(this,vehicleDbc,parent,this::startCanLearning,()->showScreen());break;
            case "associations":buildAssociations(parent);break;
            case "appearance":{
                I18n.settings(this,parent,()->refreshTheme());
                settingsAction(parent,I18n.t("Choisir un thème · ")+I18n.t(theme().name),()->ThemeUi.choose(this,()->refreshTheme()));
                settingsAction(parent,I18n.t("Changer le fond · ")+I18n.t(DashboardBackgrounds.NAMES[selectedBackground()]),()->chooseBackground());
                settingsAction(parent,I18n.t("DARK Android · écran sombre"),()->DarkScreen.show(this));break;
            }
            case "dashboard":{
                CheckBox disposition=new CheckBox(this);disposition.setText(I18n.t("Mode Disposition"));disposition.setContentDescription(I18n.t("Mode Disposition"));disposition.setTextColor(theme().text);disposition.setChecked(layoutEditing);parent.addView(disposition);disposition.setOnCheckedChangeListener((control,enabled)->setLayoutEditing(enabled));
                DashboardEditor.label(this,parent,I18n.t("Un appui long sur la barre de menu active ou désactive ce mode. Le bouton + permet alors d’ajouter une icône ou un widget."));
                settingsAction(parent,I18n.t("Configurer les widgets de l’accueil"),()->{setLayoutEditing(true);page="Trajet";showScreen();});
                settingsAction(parent,I18n.t("Gérer les pages du dashboard"),()->{setLayoutEditing(true);page="Trajet";showScreen();dashboardGrid.managePages();});break;
            }
            case "overlays":DashboardEditor.overlaySettings(this,parent,()->showScreen());break;
            case "sources":{
                CockpitAndroidEvents.addSettings(this,parent,null,false);
                settingsAction(parent,I18n.t("Gérer les autorisations Android"),()->openSettingsRoute("permissions"));break;
            }
            case "backup_save":dashboardBackup.saveSettings(parent);break;
            case "backup_restore":dashboardBackup.restoreSettings(parent);break;
            case "exports":{
                SettingsUi.status(this,parent,I18n.t("Fichiers de référence et captures CAN, indépendants du tableau de bord."));
                vehicleDbc.exportSettings(this,parent);
                settingsAction(parent,I18n.t("Exporter les captures CAN en CSV"),this::exportCanCsv);
                TextView archives=SettingsUi.status(this,parent,"");archives.setTag("settings-export-count");archives.setLines(1);
                View zip=SettingsUi.action(this,parent,I18n.t("Exporter les captures autonomes ESP en ZIP"),()->{
                    startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(android.content.Intent.EXTRA_TITLE,"captures-can-gzip.zip"),703);
                },CanBridge.capturedArchiveCount(this)>0);zip.setTag("settings-export-esp");refreshExportStatus(parent);break;
            }
            case "sync":{
                settingsAction(parent,I18n.t("Configurer la connexion Home Assistant"),()->configureSync());
                settingsAction(parent,I18n.t("Adresses favorites · Home Assistant"),()->startActivity(new android.content.Intent(this,FavoriteAddressesActivity.class)));
                live=SettingsUi.status(this,parent,"");
                live.setLines(6);live.setEllipsize(android.text.TextUtils.TruncateAt.END);
                settingsAction(parent,I18n.t("État de la synchronisation"),()->openSettingsRoute("sync_status"));
                LinearLayout retrySlot=new LinearLayout(this);retrySlot.setMinimumHeight(SettingsUi.dp(this,64));parent.addView(retrySlot);
                syncRetry=SettingsUi.action(this,retrySlot,I18n.t("Réessayer"),()->{requestCaptureSync();syncRetry.setVisibility(View.INVISIBLE);});
                settingsAction(parent,I18n.t("Envois CAN en attente"),this::showSyncAdvanced);refreshSyncSettings();break;
            }
            case "sync_status":{
                TextView text=SettingsUi.status(this,parent,syncStatusText());text.setTextIsSelectable(true);
                settingsAction(parent,I18n.t("Actualiser"),()->showScreen());break;
            }
            case "permissions":{
                CockpitAndroidEvents.addPermissionSettings(this,parent);
                settingsAction(parent,I18n.t("Choisir l’écran d’accueil par défaut"),()->openHomeSettings());
                settingsAction(parent,I18n.t("Microphone vocal · ")+(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED?I18n.t("autorisé"):I18n.t("à autoriser")),()->startActivity(new android.content.Intent(this,VoicePermissionActivity.class)));
                settingsAction(parent,I18n.t("Luminosité · ")+(android.provider.Settings.System.canWrite(this)?I18n.t("autorisée"):I18n.t("autorisation requise")),()->{if(!android.provider.Settings.System.canWrite(this))startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));else Toast.makeText(this,I18n.t("Réglage autorisé"),Toast.LENGTH_SHORT).show();});
                settingsAction(parent,I18n.t("Superposition · ")+(android.provider.Settings.canDrawOverlays(this)?I18n.t("autorisée"):I18n.t("autorisation requise")),()->{if(!android.provider.Settings.canDrawOverlays(this))startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName())));else Toast.makeText(this,I18n.t("Superposition autorisée"),Toast.LENGTH_SHORT).show();});break;
            }
            case "voice":VoiceSettings.renderCatalogue(this,parent,()->showScreen(),()->openSettingsRoute("voice_preferences"));break;
            case "voice_preferences":VoiceSettings.renderPreferences(this,parent,()->showScreen());break;
            case "applications":{
                AdbStartup.settings(this,parent);
                settingsAction(parent,I18n.t("Gérer Zlink"),()->{try{getPackageManager().getApplicationInfo("com.zjinnova.zlink",0);startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:com.zjinnova.zlink")));}catch(android.content.pm.PackageManager.NameNotFoundException e){Toast.makeText(this,I18n.t("Zlink introuvable"),Toast.LENGTH_LONG).show();}catch(RuntimeException e){Toast.makeText(this,I18n.t("Impossible d’ouvrir les réglages de Zlink"),Toast.LENGTH_LONG).show();}});break;
            }
            case "about":SettingsHubPages.about(this,parent);break;
            default:SettingsHubPages.family(this,parent,"overview",this::openSettingsRoute);break;
        }
    }
    private void openSettingsRoute(String route){if(settingsPanel!=null)settingsPanel.navigate(route);}
    private SettingsHubPages.Snapshot settingsOverview(){
        SettingsHubPages.Snapshot model=new SettingsHubPages.Snapshot();
        model.vehicle=vehicleDbc==null?I18n.t("En attente"):vehicleDbc.summary().replace('\n',' ');
        CanBridge bridge=SimulationService.canBridge;model.connection=bridge==null?I18n.t("CAN : arrêté"):bridge.settingsConnectionStatus();
        String address=getSharedPreferences("sync",MODE_PRIVATE).getString("url","");
        model.homeAssistant=address.isEmpty()?I18n.t("Non configuré"):I18n.message(SimulationService.captureSyncStatus);
        model.versions="CANorama "+SettingsHubPages.version(this)+" · CAN Gateway "+(bridge==null?"—":bridge.settingsFirmwareVersion())+(updater==null?"":" · "+updater.settingsSummary());
        model.permissions=SettingsHubPages.permissionSummary(this);return model;
    }
    private void refreshSettingsHub(){
        if(settingsPanel==null)return;
        CanBridge bridge=SimulationService.canBridge;
        if(bridge!=null&&settingsPanel.findViewWithTag("settings-can-starting")!=null){settingsPanel.refresh();return;}
        if(bridge!=null)bridge.refreshSettings(settingsPanel);
        if(updater!=null)updater.refreshSettings(settingsPanel);
        SettingsHubPages.refresh(settingsPanel,settingsOverview());
        SettingsHubPages.refreshUpdates(settingsPanel,"CANorama "+SettingsHubPages.version(this)+(updater==null?"":" · "+updater.settingsSummary()),bridge==null?I18n.t("ESP non connecté"):bridge.settingsFirmwareVersion()+" · "+bridge.settingsFirmwareStatus());
        if("vehicle".equals(settingsState.category)&&live!=null){String text=vehicleDbc.summary();if(!live.getText().toString().equals(text))live.setText(text);}
        if("sync".equals(settingsState.category)&&live!=null)refreshSyncSettings();
        if("exports".equals(settingsState.category))refreshExportStatus(settingsPanel);
    }
    private void refreshExportStatus(View root){int count=CanBridge.capturedArchiveCount(this);View value=root.findViewWithTag("settings-export-count");if(value instanceof TextView){String text=String.format(I18n.locale(),I18n.t("%d archive(s) ESP disponible(s) hors connexion"),count);if(!((TextView)value).getText().toString().equals(text))((TextView)value).setText(text);}View button=root.findViewWithTag("settings-export-esp");if(button!=null){button.setEnabled(count>0);button.setFocusable(count>0);button.setAlpha(count>0?1f:0.42f);}}

    private DashboardThemes.Palette theme(){return ThemeUi.current(this);}
    private void refreshTheme(){
        if(settingsPanel!=null)settingsPanel.remember();
        settingsPanel=null;
        showScreen();
    }
    private int selectedBackground(){return DashboardBackgrounds.index(getPreferences(MODE_PRIVATE).getString(DashboardBackgrounds.PREFERENCE,"midnight"));}
    private void chooseBackground(){
        int selected=selectedBackground();
        ScrollView scroll=new ScrollView(this);
        LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(12,8,12,8);scroll.addView(grid);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(I18n.t("Choisir un arrière-plan")).setView(scroll).setNegativeButton(I18n.t("Annuler"),null).create();
        float density=getResources().getDisplayMetrics().density;
        int previewHeight=(int)(90*density);
        int columns=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE?3:2;
        for(int rowIndex=0;rowIndex<(DashboardBackgrounds.IDS.length+columns-1)/columns;rowIndex++){
            LinearLayout row=new LinearLayout(this);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int col=0;col<columns;col++){
                final int choice=rowIndex*columns+col;
                if(choice>=DashboardBackgrounds.IDS.length){row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));continue;}
                LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(4,4,4,4);
                android.graphics.drawable.GradientDrawable border=rounded(theme().surface,10);
                border.setStroke((int)(2*density),choice==selected?theme().accent:theme().raised);tile.setBackground(border);
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(5,5,5,5);row.addView(tile,params);
                View preview=new View(this);preview.setBackground(DashboardBackgrounds.drawable(this,choice));tile.addView(preview,new LinearLayout.LayoutParams(-1,previewHeight));
                TextView label=new TextView(this);label.setText((choice==selected?"✓ ":"")+I18n.t(DashboardBackgrounds.NAMES[choice]));label.setTextColor(theme().text);label.setTextSize(17);label.setPadding(8,8,8,8);tile.addView(label);
                tile.setContentDescription(I18n.t(DashboardBackgrounds.NAMES[choice])+(choice==selected?I18n.t(", sélectionné"):""));tile.setFocusable(true);tile.setSelected(choice==selected);
                tile.setOnClickListener(v->{getPreferences(MODE_PRIVATE).edit().putString(DashboardBackgrounds.PREFERENCE,DashboardBackgrounds.IDS[choice]).putBoolean(DashboardThemes.WALLPAPER_OVERRIDE,true).apply();dialog.dismiss();showScreen();});
            }
        }
        dialog.show();
        dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-32,(int)(740*density)),-2);
    }
    private void historyCell(LinearLayout row,String value,float weight,boolean header) {TextView cell=new TextView(this);cell.setText(value);cell.setTextSize(header?15:19);cell.setTextColor(header?theme().muted:theme().text);cell.setPadding(12,14,12,14);if(header)cell.setTypeface(null,android.graphics.Typeface.BOLD);row.addView(cell,new LinearLayout.LayoutParams(0,-2,weight));}
    private void buildTripHistory(){
        title("Historique des trajets");ArrayList<JSONObject> trips=vehicleStore.tripHistory();if(trips.isEmpty()){body.addView(text(I18n.t("Aucun trajet enregistré"),18));return;}
        LinearLayout table=new LinearLayout(this);table.setOrientation(LinearLayout.VERTICAL);table.setBackground(rounded(theme().surface,16));table.setPadding(8,8,8,8);body.addView(table);
        LinearLayout header=new LinearLayout(this);historyCell(header,I18n.t("DATE"),2,true);historyCell(header,I18n.t("DURÉE"),1,true);historyCell(header,I18n.t("DISTANCE"),1.2f,true);historyCell(header,I18n.t("CONSO."),1.5f,true);historyCell(header,I18n.t("ENVOI"),1,true);table.addView(header);
        boolean partial=false;int index=0;for(JSONObject trip:trips){LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setBackground(rounded(index++%2==0?theme().raised:theme().surface,10));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.setMargins(0,2,0,2);table.addView(row,rp);
            String date=new java.text.SimpleDateFormat("dd/MM/yy HH:mm",I18n.locale()).format(new java.util.Date(trip.optLong("started")));long minutes=Math.max(0,(trip.optLong("ended")-trip.optLong("started"))/60000);double km=trip.optDouble("distance"),litres=trip.optDouble("litres");boolean complete=trip.optBoolean("complete");String cons=km>0&&litres>=0?String.format(I18n.locale(),I18n.t("%.1f L/100"),litres*100/km)+(complete?"":" *"):"—";partial|=!complete&&km>0;
            historyCell(row,date,2,false);historyCell(row,String.format(I18n.locale(),I18n.t("%d h %02d"),minutes/60,minutes%60),1,false);historyCell(row,String.format(I18n.locale(),I18n.t("%.1f km"),km),1.2f,false);historyCell(row,cons,1.5f,false);historyCell(row,"sent".equals(trip.optString("sync"))?"✓":"◷",1,false);
        }if(partial){TextView note=new TextView(this);note.setText(I18n.t("* Données partielles : moyenne calculée sur les données enregistrées."));note.setTextSize(15);note.setTextColor(theme().muted);note.setPadding(12,12,12,0);body.addView(note);}
    }
    private int surfaceColor(int color){return ThemeUi.alpha(color,theme()==DashboardThemes.LEGACY?210:255);}
    private android.graphics.drawable.GradientDrawable rounded(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(surfaceColor(color));d.setCornerRadius(theme()==DashboardThemes.LEGACY?radius:theme().radius);return d;}
    private static final String[] internalPages={"Trajet","Entretien","CAN logger","Réglages","CVBS","Historique"};
    private static String[] shortcutChoices(){String[] choices=Arrays.copyOf(internalPages,internalPages.length+1);choices[choices.length-1]=VoicePreferences.CAN_ACTION;return choices;}
    boolean hasVoiceShortcut(){for(String stored:shortcuts)try{if(VoicePreferences.CAN_ACTION.equals(new JSONObject(stored).optString("page")))return true;}catch(Exception ignored){}return false;}
    void toggleVoiceShortcut(){boolean remove=hasVoiceShortcut();if(remove){for(int i=shortcuts.size()-1;i>=0;i--)try{if(VoicePreferences.CAN_ACTION.equals(new JSONObject(shortcuts.get(i)).optString("page")))shortcuts.remove(i);}catch(Exception ignored){}}else shortcuts.add(internalItem(VoicePreferences.CAN_ACTION));persist();showScreen();}
    private static String internalIconName(String page){if(VoicePreferences.CAN_ACTION.equals(page))return "lucide_mic";switch(page){case "Trajet":return "lucide_car_front";case "Entretien":return "lucide_wrench";case "CAN logger":return "lucide_list_filter";case "Réglages":return "lucide_settings";case "CVBS":return "lucide_tv";case "Historique":return "lucide_history";default:return "";}}
    private String internalItem(String name){try{JSONObject o=new JSONObject();o.put("page",name);o.put("label",name);return o.toString();}catch(Exception e){return "";}}
    private void chooseShortcut(){new AlertDialog.Builder(this).setTitle(I18n.t("Ajouter un raccourci")).setItems(new String[]{I18n.t("Interne"),I18n.t("Application"),I18n.t("Activité")},(d,i)->{if(i>0){chooseApplication(i==2);return;}ArrayList<String> available=new ArrayList<>();for(String name:shortcutChoices()){boolean exists=false;for(String item:shortcuts)try{if(name.equals(new JSONObject(item).optString("page")))exists=true;}catch(Exception ignored){}if(!exists)available.add(name);}if(available.isEmpty()){Toast.makeText(this,I18n.t("Tous les écrans sont déjà présents"),Toast.LENGTH_SHORT).show();return;}new AlertDialog.Builder(this).setTitle(I18n.t("Choisir un écran")).setItems(I18n.labels(available.toArray(new String[0])),(dialog,index)->{shortcuts.add(internalItem(available.get(index)));persist();showScreen();}).setNegativeButton(I18n.t("Annuler"),null).show();}).setNegativeButton(I18n.t("Annuler"),null).show();}
    private View shortcutBar(){
        HorizontalScrollView scrolling=new HorizontalScrollView(this);scrolling.setFillViewport(true);scrolling.setHorizontalScrollBarEnabled(false);
        scrolling.setContentDescription(I18n.t("Barre de menu"));scrolling.setOnLongClickListener(v->{setLayoutEditing(!layoutEditing);return true;});
        scrolling.setBackgroundColor(ThemeUi.alpha(theme().surface,theme()==DashboardThemes.LEGACY?160:255));
        LinearLayout row=new LinearLayout(this);row.setPadding(12,5,12,5);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setOnLongClickListener(v->{setLayoutEditing(!layoutEditing);return true;});
        if(layoutEditing){
            TextView add=text("＋",28);add.setGravity(android.view.Gravity.CENTER);add.setContentDescription(I18n.t("Ajouter un élément"));add.setBackground(rounded(theme().raised,8));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(96,96);params.setMargins(4,0,4,0);row.addView(add,params);
            add.setOnClickListener(v->chooseHomeAddition());add.setOnLongClickListener(v->{setLayoutEditing(false);return true;});
        }
        android.content.pm.PackageManager pm=getPackageManager();
        for(String stored:new ArrayList<>(shortcuts)){try{
            JSONObject item=new JSONObject(stored);String internal=item.optString("page","");
            android.content.ComponentName cn=internal.isEmpty()?android.content.ComponentName.unflattenFromString(item.optString("component")):null;
            android.graphics.drawable.Drawable drawable=null;
            if(!internal.isEmpty()){
                int id=getResources().getIdentifier(internalIconName(internal),"drawable",getPackageName());if(id!=0)drawable=getDrawable(id);
            }else if(cn!=null)drawable=pm.getActivityInfo(cn,0).loadIcon(pm);
            if(drawable==null)continue;
            LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(android.view.Gravity.CENTER);tile.setPadding(12,12,12,12);
            android.graphics.drawable.GradientDrawable tileBackground=rounded(theme().raised,8);if(internal.equals(page))tileBackground.setStroke(3,theme().accent);
            tile.setBackground(tileBackground);tile.setSelected(internal.equals(page));String shortcutLabel=item.optString("label");tile.setContentDescription(!internal.isEmpty()&&shortcutLabel.equals(internal)?I18n.t(shortcutLabel):shortcutLabel);
            ImageView icon=new ImageView(this);icon.setImageDrawable(drawable);if(!internal.isEmpty())icon.setColorFilter(theme().accent);icon.setAlpha(0.9f);tile.addView(icon,new LinearLayout.LayoutParams(72,72));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(96,96);params.setMargins(4,0,4,0);row.addView(tile,params);
            tile.setOnClickListener(v->{
                if("Trajet".equals(internal)){
                    long now=android.os.SystemClock.uptimeMillis();
                    boolean doubleClick=lastDashboardClick>0&&now-lastDashboardClick<=android.view.ViewConfiguration.getDoubleTapTimeout();
                    lastDashboardClick=doubleClick?0:now;
                    if(!"Trajet".equals(page)||dashboardGrid==null){page="Trajet";showScreen();}
                    if(doubleClick&&dashboardGrid!=null)dashboardGrid.choosePage();return;
                }
                lastDashboardClick=0;
                if(!internal.isEmpty()){if(VoicePreferences.CAN_ACTION.equals(internal)){VoiceController.request(this);return;}if(internal.equals("CVBS"))startActivity(new android.content.Intent(this,CvbsActivity.class));else{page=internal;showScreen();}}
                else try{android.content.Intent launch=item.optBoolean("application")?pm.getLaunchIntentForPackage(cn.getPackageName()):new android.content.Intent().setComponent(cn);if(launch==null)throw new android.content.ActivityNotFoundException();startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));}
                catch(RuntimeException e){Toast.makeText(this,I18n.t("Impossible de lancer ce raccourci"),Toast.LENGTH_SHORT).show();}
            });
            tile.setOnLongClickListener(v->{
                lastDashboardClick=0;
                if(!layoutEditing){setLayoutEditing(true);return true;}
                trash.setVisibility(View.VISIBLE);android.content.ClipData clip=android.content.ClipData.newPlainText("shortcut","");View.DragShadowBuilder shadow=new View.DragShadowBuilder(v);
                boolean started=AndroidCompat.startDrag(v,clip,shadow,stored);if(!started)trash.setVisibility(View.GONE);return started;
            });
            tile.setOnDragListener((v,event)->{
                switch(event.getAction()){
                    case android.view.DragEvent.ACTION_DRAG_STARTED:return layoutEditing&&event.getLocalState() instanceof String;
                    case android.view.DragEvent.ACTION_DROP:{String moving=(String)event.getLocalState();int from=shortcuts.indexOf(moving),to=shortcuts.indexOf(stored);if(from<0||to<0)return false;if(from!=to){shortcuts.remove(from);shortcuts.add(to,moving);persist();}return true;}
                    case android.view.DragEvent.ACTION_DRAG_ENDED:return true;
                    default:return true;
                }
            });
        }catch(Exception ignored){}}
        scrolling.addView(row);return scrolling;
    }
    private void chooseApplication(boolean selectActivity){android.content.pm.PackageManager pm=getPackageManager();android.content.Intent query=new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);List<android.content.pm.ResolveInfo> apps=pm.queryIntentActivities(query,0);Collections.sort(apps,new android.content.pm.ResolveInfo.DisplayNameComparator(pm));if(apps.isEmpty()){Toast.makeText(this,I18n.t("Aucune application disponible"),Toast.LENGTH_SHORT).show();return;}String[] labels=new String[apps.size()];for(int i=0;i<apps.size();i++)labels[i]=apps.get(i).loadLabel(pm).toString();new AlertDialog.Builder(this).setTitle(I18n.t("Choisir une application")).setItems(labels,(dialog,index)->{android.content.pm.ResolveInfo chosen=apps.get(index);if(selectActivity){chooseActivity(chosen.activityInfo.packageName);return;}try{android.content.Intent launch=pm.getLaunchIntentForPackage(chosen.activityInfo.packageName);if(launch==null||launch.getComponent()==null){Toast.makeText(this,I18n.t("Application non lançable"),Toast.LENGTH_SHORT).show();return;}JSONObject item=new JSONObject();item.put("component",launch.getComponent().flattenToString());item.put("label",chosen.loadLabel(pm).toString());item.put("application",true);shortcuts.add(item.toString());persist();showScreen();}catch(Exception e){Toast.makeText(this,I18n.t("Ajout impossible"),Toast.LENGTH_SHORT).show();}}).setNegativeButton(I18n.t("Annuler"),null).show();}
    private void chooseActivity(String packageName){android.content.pm.PackageManager pm=getPackageManager();try{android.content.pm.PackageInfo pack=pm.getPackageInfo(packageName,android.content.pm.PackageManager.GET_ACTIVITIES);ArrayList<android.content.pm.ActivityInfo> available=new ArrayList<>();if(pack.activities!=null)for(android.content.pm.ActivityInfo info:pack.activities)if(info.exported && info.enabled && info.applicationInfo.enabled && (info.permission==null || checkSelfPermission(info.permission)==android.content.pm.PackageManager.PERMISSION_GRANTED))available.add(info);Collections.sort(available,(a,b)->a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));if(available.isEmpty()){Toast.makeText(this,I18n.t("Aucune activité accessible"),Toast.LENGTH_SHORT).show();return;}String[] names=new String[available.size()];for(int i=0;i<available.size();i++){android.content.pm.ActivityInfo a=available.get(i);names[i]=a.loadLabel(pm)+" · "+a.name.substring(a.name.lastIndexOf('.')+1);}new AlertDialog.Builder(this).setTitle(I18n.t("Choisir une activité")).setItems(names,(dialog,index)->{try{android.content.pm.ActivityInfo a=available.get(index);JSONObject item=new JSONObject();item.put("component",new android.content.ComponentName(a.packageName,a.name).flattenToString());item.put("label",a.loadLabel(pm).toString());shortcuts.add(item.toString());persist();showScreen();}catch(Exception e){Toast.makeText(this,I18n.t("Ajout impossible"),Toast.LENGTH_SHORT).show();}}).setNegativeButton(I18n.t("Annuler"),null).show();}catch(android.content.pm.PackageManager.NameNotFoundException e){Toast.makeText(this,I18n.t("Application introuvable"),Toast.LENGTH_SHORT).show();}}
    private void loggerButton(LinearLayout bar, int icon, String description, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);button.setImageAlpha(230);button.setColorFilter(theme().accent);
        button.setBackground(rounded(theme().raised,10));button.setContentDescription(description);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(64,64);lp.setMargins(4,2,4,2);bar.addView(button,lp);
        button.setOnClickListener(v->action.run());
    }
    private void buildCanLogger() {
        LinearLayout bar=new LinearLayout(this);bar.setGravity(android.view.Gravity.CENTER_VERTICAL);body.addView(bar);
        final boolean hideInfo=getPreferences(MODE_PRIVATE).getBoolean("can_hide_info",true);
        TextView heading=text(I18n.t("CAN · ")+bus,14);heading.setTextSize(16);heading.setSingleLine(true);bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        loggerButton(bar,android.R.drawable.ic_menu_rotate,"Changer de bus",()->{bus=bus.equals("Confort")?"Chargeur CD":"Confort";pausedLog="";if(paused)snapshotCanLog();showScreen();});
        loggerButton(bar,SimulationService.captureSession!=0?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,SimulationService.captureSession!=0?"Arrêter la capture":"Démarrer la capture",()->{if(savingCapture||mutatingCaptures){Toast.makeText(this,I18n.t("Une opération de capture est en cours"),Toast.LENGTH_SHORT).show();return;}if(SimulationService.captureSession==0)SimulationService.captureSession=vehicleStore.openSession(System.currentTimeMillis());else{vehicleStore.stopSession(SimulationService.captureSession,System.currentTimeMillis());SimulationService.captureSession=0;requestCaptureSync();}showScreen();});
        loggerButton(bar,paused?android.R.drawable.ic_media_play:android.R.drawable.ic_menu_view,paused?"Reprendre l’affichage":"Mettre en pause",()->{if(!paused)snapshotCanLog();paused=!paused;showScreen();});
        loggerButton(bar,android.R.drawable.ic_input_add,"Ajouter un marqueur",()->addLogMarker());
        loggerButton(bar,android.R.drawable.ic_menu_delete,"Supprimer les captures locales",()->manageCaptures());
        loggerButton(bar,android.R.drawable.ic_menu_save,"Enregistrer la capture",()->saveCapture());

        loggerButton(bar,android.R.drawable.ic_menu_info_details,hideInfo?"Afficher les informations":"Masquer les informations",()->{getPreferences(MODE_PRIVATE).edit().putBoolean("can_hide_info",!hideInfo).apply();showScreen();});
        canDbcInfo=text(vehicleDbc.summary(),12);canDbcInfo.setTextSize(12);body.addView(canDbcInfo);canDbcInfo.setVisibility(hideInfo?View.GONE:View.VISIBLE);
        captureStatus=text("",14);captureStatus.setTextSize(12);body.addView(captureStatus);captureStatus.setVisibility(hideInfo?View.GONE:View.VISIBLE);refreshCaptureStatus();
        LinearLayout searchBar=new LinearLayout(this);searchBar.setGravity(android.view.Gravity.CENTER_VERTICAL);body.addView(searchBar);
        EditText search=new EditText(this);search.setSingleLine(true);ThemeUi.styleInput(search);search.setTextSize(14);search.setHint(I18n.t("Rechercher : ID, octets, message ou signal DBC"));search.setContentDescription(I18n.t("Rechercher dans les trames CAN"));search.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);search.setText(canSearch);searchBar.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        Button mode=new Button(this);mode.setText(canLatest?I18n.t("Dernières valeurs"):I18n.t("Log"));mode.setTextSize(12);mode.setContentDescription(I18n.t("Basculer Log / Dernières valeurs"));mode.setSelected(canLatest);searchBar.addView(mode);
        mode.setOnClickListener(v->{canLatest=!canLatest;mode.setText(canLatest?I18n.t("Dernières valeurs"):I18n.t("Log"));mode.setSelected(canLatest);renderCanLog();});
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){canSearch=s.toString();renderCanLog();}public void afterTextChanged(android.text.Editable e){}});
        ScrollView logScroll=new ScrollView(this);logScroll.setFillViewport(true);logScroll.setBackground(rounded(theme().surface,10));
        live=text("",14);live.setTextSize(13);live.setTypeface(android.graphics.Typeface.MONOSPACE);live.setTextIsSelectable(true);logScroll.addView(live);
        int height=Math.max(180,getResources().getDisplayMetrics().heightPixels-300);body.addView(logScroll,new LinearLayout.LayoutParams(-1,height));
        renderCanLog();
    }
    private void snapshotCanLog(){pausedCanLog=vehicleStore.canLines(bus,false);pausedCanLatest=vehicleStore.canLines(bus,true);}
    private void renderCanLog(){
        if(live==null)return;
        List<String> lines=paused?(canLatest?pausedCanLatest:pausedCanLog):vehicleStore.canLines(bus,canLatest);
        StringBuilder content=new StringBuilder();int count=0;DbcCatalogue catalogue=vehicleDbc.catalogue();
        for(String line:lines)if(DbcCatalogue.matchesLog(line,canSearch,catalogue)){content.append('\n').append(vehicleDbc.formatLog(line));count++;}
        live.setText((SimulationService.captureSession!=0?I18n.t("● Capture active"):I18n.t("○ Capture arrêtée"))+(paused?I18n.t(" · Affichage en pause"):"")+" · "+(canLatest?I18n.t("Dernières valeurs"):I18n.t("Log"))+" · "+count+" / "+lines.size()+I18n.t(" trame(s)")+content);
    }
    private void requestCaptureSync() {
        android.content.Intent intent=new android.content.Intent(this,SimulationService.class).setAction(SimulationService.ACTION_SYNC_CAPTURES);
        if(android.os.Build.VERSION.SDK_INT>=26)startForegroundService(intent);else startService(intent);
    }
    private void refreshCaptureStatus(){if(captureStatus!=null)captureStatus.setText(savingCapture?I18n.t("Enregistrement en cours…"):I18n.t("Envois Home Assistant : Réglages → Synchronisation · HA"));}
    private void saveCapture() {
        if(savingCapture||mutatingCaptures)return;
        final long session=SimulationService.captureSession!=0?SimulationService.captureSession:vehicleStore.latestSession();
        savingCapture=true;refreshCaptureStatus();
        new Thread(()->{
            try {
                final int count=vehicleStore.saveSession(session,System.currentTimeMillis());
                runOnUiThread(()->{requestCaptureSync();Toast.makeText(this,count==0?I18n.t("Aucune nouvelle trame ; envoi des lots en attente"):count+I18n.t(" entrees enregistrees ; envoi en cours"),Toast.LENGTH_SHORT).show();});
            }catch(RuntimeException e){runOnUiThread(()->Toast.makeText(this,I18n.t("Enregistrement impossible : ")+e.getMessage(),Toast.LENGTH_LONG).show());}
            finally {savingCapture=false;runOnUiThread(()->refreshCaptureStatus());}
        },"capture-save").start();
    }
    private void addLogMarker() {
        long session=SimulationService.captureSession;if(session==0){Toast.makeText(this,I18n.t("Démarrez une capture avant de poser un marqueur"),Toast.LENGTH_SHORT).show();return;}
        final long markerTime=System.currentTimeMillis();final String markerBus=bus;
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint(I18n.t("Description du marqueur"));
        new AlertDialog.Builder(this).setTitle(I18n.t("Ajouter un marqueur")).setView(field).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Ajouter"),(d,w)->{String label=field.getText().toString().trim();if(!label.isEmpty())vehicleStore.addCan(session,markerTime,markerBus,"marker",label);}).show();
    }
    private void manageCaptures(){
        if(savingCapture||mutatingCaptures){Toast.makeText(this,I18n.t("Une opération de capture est en cours"),Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle(I18n.t("Captures CAN"))
            .setMessage(I18n.t("Tout supprimer arrête la capture, efface les trames et marqueurs et annule leurs envois en attente.\n\nLes copies déjà reçues par Home Assistant ne sont pas supprimées. Pour gérer uniquement les envois, ouvrez Réglages → Synchronisation · HA."))
            .setNegativeButton(I18n.t("Retour"),null)
            .setPositiveButton(I18n.t("Tout supprimer"),(d,w)->mutateCaptures(true)).show();
    }
    private void mutateCaptures(boolean deleteAll){
        if(savingCapture||mutatingCaptures)return;
        mutatingCaptures=true;if(deleteAll)SimulationService.captureSession=0;
        SimulationService.captureSyncStatus="Annulation des envois CAN en cours…";refreshCaptureStatus();
        new Thread(()->{
            try{
                CaptureUploadGate.SHARED.cancelAndRun(()->{if(deleteAll)vehicleStore.clearCan();else vehicleStore.cancelPendingCaptures();});
                runOnUiThread(()->{if(deleteAll){frames.clear();markers.clear();pausedLog="";pausedCanLog=Collections.emptyList();pausedCanLatest=Collections.emptyList();}Toast.makeText(this,deleteAll?I18n.t("Captures supprimées et envois annulés"):I18n.t("Envois CAN annulés ; données locales conservées"),Toast.LENGTH_LONG).show();});
            }catch(RuntimeException e){runOnUiThread(()->Toast.makeText(this,I18n.t("Opération impossible : ")+e.getMessage(),Toast.LENGTH_LONG).show());}
            finally{mutatingCaptures=false;runOnUiThread(()->{if(!isFinishing())showScreen();});}
        },"capture-delete").start();
    }
    private void exportCanCsv(){android.content.Intent export=new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(android.content.Intent.EXTRA_TITLE,"capture-can.csv");startActivityForResult(export,701);}
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){super.onActivityResult(request,result,data);if(request==703&&result==RESULT_OK&&data!=null&&data.getData()!=null){CanBridge.exportCaptured(this,data.getData());return;}if(dashboardBackup!=null&&dashboardBackup.result(request,result,data))return;if(request==702&&result==RESULT_OK&&data!=null&&data.getData()!=null){vehicleDbc.export(this,data.getData());return;}if(request==701&&result==RESULT_OK&&data!=null&&data.getData()!=null){try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("Destination indisponible");vehicleStore.writeCsv(out);Toast.makeText(this,I18n.t("Capture exportée"),Toast.LENGTH_SHORT).show();}catch(IOException e){Toast.makeText(this,I18n.t("Export impossible : ")+e.getMessage(),Toast.LENGTH_LONG).show();}}}
    // Display sources belong to widgets/overlays; legacy targets remain executable.
    private static final String[] ASSOCIATION_ACTIONS={"Brightness +","Brightness -","SET Luminosité","Piste suivante","Piste précédente","Lecture / pause","Caméra","Quitter caméra","DARK Android","Retour Android","Accueil Android","Assistant vocal","Focus suivant","Focus précédent","Focus valider","Aucune action"};
    private static final String[] ASSOCIATION_LABELS={"Luminosité +","Luminosité −","SET Luminosité · valeur décodée (%)","Piste suivante","Piste précédente","Lecture / pause","Caméra","Quitter caméra","DARK Android","Retour Android (ESC)","Accueil Android (ESC long)","Assistant vocal","Focus suivant","Focus précédent","Focus valider","Aucune action"};
    private void searchDbcAssociation(){
        DbcSignalPicker.show(this,vehicleDbc,(catalogue,selected,function)->{
            if(function){List<SixInputAssociation.Input> inputs=new ArrayList<>();for(DbcSignalPicker.Input input:selected)inputs.add(new SixInputAssociation.Input(input.bus,input.signal.key));SixInputAssociation rule=new SixInputAssociation(catalogue.fingerprint,inputs,"0","1",SignalAssociation.SET_BRIGHTNESS);SixInputAssociationEditor.show(this,vehicleDbc,"GROUP · "+java.util.UUID.randomUUID(),selected.size()+" entrée(s) · zéro / sinon",rule,ASSOCIATION_LABELS,ASSOCIATION_ACTIONS,()->showScreen());return;}
            DbcSignalPicker.Input input=selected.get(0);String bus=input.bus;DbcCatalogue.SignalInfo signal=input.signal;
            String key="SIGNAL · "+catalogue.fingerprint+" · "+bus+" · "+signal.key+" · rule:"+java.util.UUID.randomUUID();
            EditText name=new EditText(this);name.setSingleLine(true);name.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);name.setText(FavoriteSignals.name(this,catalogue.fingerprint,bus,signal.key,signal.name));name.selectAll();
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(I18n.t("Nommer l’association")).setMessage(signal.idLabel()+" · "+signal.message+" > "+signal.name).setView(name).setPositiveButton(I18n.t("Configurer"),null).setNegativeButton(I18n.t("Annuler"),null).create();
            dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String label=name.getText().toString().trim();if(label.isEmpty()){name.setError(I18n.t("Indiquez un nom"));return;}dialog.dismiss();AssociationEditor.show(this,key,label,catalogue,ASSOCIATION_LABELS,ASSOCIATION_ACTIONS,()->vehicleDbc.catalogue()!=null&&vehicleDbc.catalogue().fingerprint.equals(catalogue.fingerprint),()->showScreen(),()->{});}));dialog.show();
        });
    }
    private void closeSignalLearning(){if(learningScreen!=null){learningScreen.close();learningScreen=null;}}
    private void startCanLearning(){
        if(vehicleDbc.catalogue()==null){Toast.makeText(this,I18n.t("Attendez le chargement de la DBC"),Toast.LENGTH_SHORT).show();return;}
        closeSignalLearning();
        learningScreen=new SignalLearningScreen(this,vehicleDbc,()->returnFromLearning());
        page="Apprendre";showScreen();
    }
    private void returnFromLearning(){closeSignalLearning();settingsState.category="favorites";page="Réglages";showScreen();}
    @Override public void onBackPressed(){if(page.equals("Apprendre"))returnFromLearning();else if(!UiNavigation.closeTop()&&!backCanSettings())super.onBackPressed();}
    private TextView associationText(String value,int size,int color){TextView text=new TextView(this);text.setText(value);text.setTextSize(size);text.setTextColor(color);text.setPadding(0,4,0,6);return text;}
    private LinearLayout associationCard(LinearLayout parent,String heading){LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(18,12,18,14);card.setBackground(rounded(theme().surface,16));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(4,6,4,8);parent.addView(card,lp);if(!heading.isEmpty())card.addView(associationText(heading,18,theme().accent));return card;}
    private Button associationButton(String label,Runnable task){Button button=button(label,task);button.setTextSize(15);button.setAllCaps(false);button.setTextColor(theme().text);button.setBackground(rounded(theme().raised,10));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,4,10,4);button.setLayoutParams(lp);button.setPadding(16,8,16,8);return button;}
    private String associationDescription(String key){
        if(key.startsWith("GROUP · ")){SixInputAssociation function=SixInputAssociation.parse(getSharedPreferences("rt3_associations",MODE_PRIVATE).getString(key,""));return function==null?I18n.t("Fonction invalide"):SixInputAssociationEditor.describe(function,vehicleDbc.catalogue());}
        if(!key.startsWith("SIGNAL · "))return key;
        DbcCatalogue catalogue=vehicleDbc.catalogue();String[] parts=key.split(" · ");if(parts.length!=4&&parts.length!=5)return I18n.t("Signal enregistré");
        if(catalogue==null||!parts[1].equals(catalogue.fingerprint))return I18n.t("Signal d’une autre DBC · sélectionner la référence correspondante");
        String sample=SignalAssociation.rawSample(parts);DbcCatalogue.DecodedSignal saved=catalogue.savedSignal(parts[2],parts[3],sample==null?"0":sample);
        if(saved==null)return I18n.t("Signal absent de la DBC active");
        String value=SimulationService.signalValues(catalogue,vehicleDbc.selectionRevision()).get(parts[2]+";"+parts[3]);
        return saved.info.message+" > "+saved.info.name+" · "+(value==null?"—":I18n.numberText(value))+(saved.info.unit.isEmpty()?"":" "+saved.info.unit)+" · "+parts[2];
    }
    private TextView associationCell(String value,int size,int color){TextView cell=associationText(value,size,color);cell.setSingleLine(true);cell.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.setPadding(8,0,8,0);if(android.os.Build.VERSION.SDK_INT>=26)cell.setTooltipText(value);return cell;}
    private void associationIcon(LinearLayout row,String icon,String description,boolean destructive,Runnable action){
        float density=getResources().getDisplayMetrics().density;int size=(int)(48*density),padding=(int)(12*density);
        ImageButton button=new ImageButton(this);button.setImageResource(getResources().getIdentifier(icon,"drawable",getPackageName()));button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);button.setPadding(padding,padding,padding,padding);button.setImageAlpha(230);button.setColorFilter(destructive?Color.rgb(232,155,148):theme().accent);button.setBackground(rounded(theme().raised,10));button.setContentDescription(description);if(android.os.Build.VERSION.SDK_INT>=26)button.setTooltipText(description);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(size,size);lp.setMargins(6,0,0,0);row.addView(button,lp);button.setOnClickListener(v->action.run());
    }
    private void buildAssociations(LinearLayout parent){
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);header.setPadding(8,0,8,4);parent.addView(header);
        header.addView(associationText(I18n.t("Association"),25,theme().text),new LinearLayout.LayoutParams(0,-2,1));
        header.addView(associationButton("＋ Association",()->searchDbcAssociation()));
        android.content.SharedPreferences prefs=getSharedPreferences("rt3_associations",MODE_PRIVATE);
        Map<String,?> all=prefs.getAll();
        ArrayList<String> keys=new ArrayList<>(all.keySet());keys.removeAll(DashboardConfig.migrated(this));Collections.sort(keys);
        if(keys.isEmpty()){LinearLayout empty=associationCard(parent,I18n.t("Commandes et automatismes"));empty.addView(associationText(I18n.t("Aucune commande configurée. Les signaux d’affichage se choisissent dans chaque widget ou dans Réglages → Overlay."),16,theme().muted));}
        if(!DashboardConfig.migrated(this).isEmpty())parent.addView(associationText(I18n.t("Les associations d’affichage simples ont été transférées dans les widgets et overlays. Leurs originaux sont conservés en archive ; les filtres et fonctions restent ici."),14,theme().muted));
        for(String key:keys){
            String label=getSharedPreferences("rt3_association_names",MODE_PRIVATE).getString(key,I18n.t("Bouton appris"));
            SixInputAssociation function=key.startsWith("GROUP · ")?SixInputAssociation.parse(prefs.getString(key,"")):null;
            SignalAssociation rule=SignalAssociation.parse(prefs.getString(key,""));String description=associationDescription(key)+(function!=null||rule.legacy?"":I18n.t("\nFiltre : ")+I18n.filterDescription(rule.filter)),target=function==null?rule.action:function.action;if(LegacyDashboardMigration.isObsoleteAction(target))target=LegacyDashboardMigration.REASSIGN;
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setBackground(rounded(theme().surface,12));
            LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);rowParams.setMargins(4,4,4,4);parent.addView(card,rowParams);
            LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setPadding(10,4,8,4);card.addView(row,new LinearLayout.LayoutParams(-1,-2));
            boolean expanded=expandedAssociations.contains(key);
            TextView name=associationCell((expanded?"▾ ":"▸ ")+label,16,theme().text);name.setContentDescription((expanded?I18n.t("Replier « "):I18n.t("Déplier « "))+label+" »");
            row.addView(name,new LinearLayout.LayoutParams(0,-2,0.5f));
            row.addView(associationCell("→ "+I18n.t(target),16,theme().accent),new LinearLayout.LayoutParams(0,-2,0.5f));
            TextView details=associationText(description.replace("\n"," · "),14,theme().muted);details.setPadding(18,6,18,14);details.setVisibility(expanded?View.VISIBLE:View.GONE);card.addView(details,new LinearLayout.LayoutParams(-1,-2));
            if(key.startsWith("SIGNAL · "))associationValueRefreshes.add(()->details.setText((associationDescription(key)+(rule.legacy?"":I18n.t("\nFiltre : ")+I18n.filterDescription(rule.filter))).replace("\n"," · ")));
            row.setOnClickListener(v->{boolean open=details.getVisibility()!=View.VISIBLE;if(open)expandedAssociations.add(key);else expandedAssociations.remove(key);details.setVisibility(open?View.VISIBLE:View.GONE);name.setText((open?"▾ ":"▸ ")+label);name.setContentDescription((open?I18n.t("Replier « "):I18n.t("Déplier « "))+label+" »");});
            for(int i=0;i<2;i++)row.getChildAt(i).setOnClickListener(v->row.performClick());
            details.setOnClickListener(v->row.performClick());
            associationIcon(row,"lucide_pencil",I18n.t("Modifier « ")+label+" »",false,()->chooseAssociationAction(key));
            associationIcon(row,"lucide_trash",I18n.t("Supprimer « ")+label+" »",true,()->new AlertDialog.Builder(this).setMessage(I18n.t("Supprimer « ")+label+" » ?").setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Supprimer"),(d,w)->{
                prefs.edit().remove(key).apply();getSharedPreferences("rt3_association_names",MODE_PRIVATE).edit().remove(key).apply();expandedAssociations.remove(key);showScreen();
            }).show());
        }
    }
    private void chooseAssociationAction(String key){
        String name=getSharedPreferences("rt3_association_names",MODE_PRIVATE).getString(key,I18n.t("Bouton appris"));DbcCatalogue catalogue=vehicleDbc.catalogue();
        if(key.startsWith("GROUP · ")){SixInputAssociation function=SixInputAssociation.parse(getSharedPreferences("rt3_associations",MODE_PRIVATE).getString(key,""));if(function==null){Toast.makeText(this,I18n.t("Fonction invalide"),Toast.LENGTH_SHORT).show();return;}SixInputAssociationEditor.show(this,vehicleDbc,key,name,function,ASSOCIATION_LABELS,ASSOCIATION_ACTIONS,()->showScreen());return;}
        AssociationEditor.show(this,key,name,catalogue,ASSOCIATION_LABELS,ASSOCIATION_ACTIONS,()->!key.startsWith("SIGNAL · ")||(vehicleDbc.catalogue()!=null&&key.startsWith("SIGNAL · "+vehicleDbc.catalogue().fingerprint+" · ")),()->showScreen(),()->{});
    }
    private void configureSync(){
        SyncSettings.show(this);
    }
    private void refreshSyncSettings(){
        String text=syncStatusText();if(!live.getText().toString().equals(text))live.setText(text);
        if(syncRetry!=null)syncRetry.setVisibility(SimulationService.syncNeedsRetry?View.VISIBLE:View.INVISIBLE);
    }
    private String syncStatusText(){return I18n.message(SimulationService.captureSyncStatus+"\n"+vehicleStore.captureUploadStatus()+"\n"+DbcUploadSync.status)+I18n.t("\nNouvelle tentative automatique toutes les 30 secondes.");}
    private void showSyncAdvanced(){
        new AlertDialog.Builder(this).setTitle(I18n.t("Synchronisation HA · options avancées"))
            .setItems(new String[]{I18n.t("Annuler les envois CAN en attente")},(dialog,index)->
                new AlertDialog.Builder(this).setTitle(I18n.t("Annuler les envois CAN ?"))
                    .setMessage(I18n.t("Les captures locales sont conservées. Ce n’est pas une pause : les prochains enregistrements restent envoyés automatiquement. Les copies déjà reçues par Home Assistant ne sont pas supprimées."))
                    .setNegativeButton(I18n.t("Retour"),null).setPositiveButton(I18n.t("Annuler les envois"),(d,w)->mutateCaptures(false)).show())
            .setNegativeButton(I18n.t("Fermer"),null).show();
    }
    private interface OnInput {void accept(String value);}
    private void input(String hint,OnInput done){EditText field=new EditText(this);field.setSingleLine(true);field.setHint(hint);new AlertDialog.Builder(this).setTitle(hint).setView(field).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Ajouter"),(d,w)->{String x=field.getText().toString().trim();if(!x.isEmpty())done.accept(x);}).show();}
    private static String measurement(JSONObject state,String key,String format,String unit){
        double value=state.optDouble(key,Double.NaN);return Double.isNaN(value)?"—":String.format(I18n.locale(),format,value)+" "+unit;
    }
    private void refreshLive(JSONObject s,long now){if(dashboardGrid!=null&&"Trajet".equals(page))dashboardGrid.update();if("Réglages".equals(page)){refreshSettingsHub();return;}if(live==null)return;
        String climate=measurement(s,"climate","%.1f","°C");
        switch(page){case "Trajet":
        live.setText(tripStart==0?I18n.t("En attente"):I18n.t("● En cours"));long elapsed=tripStart==0?0:(now-tripStart)/1000;tripDuration.setText(String.format(I18n.locale(),"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60));tripDistance.setText(tripStart==0?"—":String.format(I18n.locale(),I18n.t("%.2f km"),distance));tripClimate.setText(climate);speedGauge.invalidate();rpmGauge.invalidate();tempGauge.invalidate();consumptionGauge.invalidate();break;
        case "Entretien":live.setText(!s.has("fault")?I18n.t("Défaut moteur : indisponible\nAssociez un signal DBC"):s.optBoolean("fault")?I18n.t("Défaut moteur signalé\nCode diagnostic non lu"):I18n.t("Aucun défaut moteur signalé\nCode diagnostic non lu"));break;
        case "CAN logger":refreshCaptureStatus();if(!paused)renderCanLog();break;
        case "Réglages":if("vehicle".equals(settingsState.category))live.setText(vehicleDbc.summary());else if("sync".equals(settingsState.category))refreshSyncSettings();else if("can".equals(settingsState.category)){if(SimulationService.canBridge!=null)SimulationService.canBridge.refreshSettings(live.getRootView());else live.setText(I18n.t("CAN : arrêté"));}break;}
    }
    @Override protected void onStop(){if(learningScreen!=null){closeSignalLearning();page="Réglages";settingsState.category="favorites";refreshLearningOnResume=true;}super.onStop();}
    @Override protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);setIntent(intent);String target=intent.getStringExtra(VoiceActions.PAGE_EXTRA);intent.removeExtra(VoiceActions.PAGE_EXTRA);if(VoiceActions.pageAllowed(target)){page=target;showScreen();}}
    @Override protected void onPause(){if(updater!=null)updater.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(updater!=null)updater.onResume();if(refreshLearningOnResume&&vehicleDbc!=null){refreshLearningOnResume=false;showScreen();Toast.makeText(this,I18n.t("Apprentissage annulé en quittant l’écran"),Toast.LENGTH_SHORT).show();}else if("Réglages".equals(page)&&settingsPanel!=null&&settingsPanel.isLaidOut())showScreen();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("settings.screen",page);out.putBoolean("dashboard.editing",layoutEditing);out.putString("can.search",canSearch);out.putBoolean("can.latest",canLatest);if(settingsPanel!=null){android.view.View can=settingsPanel.findViewWithTag("can-settings-layout");if(can instanceof CanSettingsLayout)((CanSettingsLayout)can).saveDraft();settingsPanel.save(out);}else settingsState.save(out);canSettingsState.save(out);}
    private boolean backCanSettings(){if(!"Réglages".equals(page)||settingsPanel==null)return false;android.view.View can=settingsPanel.findViewWithTag("can-settings-layout");if(can instanceof CanSettingsLayout&&((CanSettingsLayout)can).back())return true;return settingsPanel.back();}
    @Override public boolean onKeyDown(int code,android.view.KeyEvent event){if(code==android.view.KeyEvent.KEYCODE_ESCAPE){event.startTracking();return true;}return super.onKeyDown(code,event);}
    @Override public boolean onKeyUp(int code,android.view.KeyEvent event){if(code==android.view.KeyEvent.KEYCODE_ESCAPE){if(!event.isCanceled()&&!UiNavigation.closeTop())backCanSettings();return true;}return super.onKeyUp(code,event);}
    @Override public boolean onKeyLongPress(int code,android.view.KeyEvent event){if(code==android.view.KeyEvent.KEYCODE_ESCAPE){while(UiNavigation.closeTop()){}page="Trajet";showScreen();return true;}return super.onKeyLongPress(code,event);}
    @Override public void onDestroy() {try{unregisterReceiver(navigationActions);}catch(IllegalArgumentException ignored){} if(updater!=null)updater.close(); closeSignalLearning(); handler.removeCallbacks(tick);if(vehicleDbc!=null)vehicleDbc.close(this); super.onDestroy(); }
}
