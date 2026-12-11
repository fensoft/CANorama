package com.fensoft.c4;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Native catalogue and transactional configuration for one widget or overlay. */
final class DashboardEditor {
    interface Saved {boolean save(DashboardLayout.Item item);}
    interface SourceSelected {void set(DashboardLayout.Source source);}
    interface Chosen {void select(DashboardLayout.Item item);}
    static final String[] SENSOR_KEYS={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    static final String[] SENSOR_NAMES={"Avant gauche","Avant centre","Avant droite","Arrière gauche","Arrière centre","Arrière droite"};
    // Display names for existing saved sources, not a catalogue of selectable CAN measurements.
    static final String[] SOURCE_KEYS={"","speed","rpm","temp","fuel","averageFuel","climate","ignition","reverse","fault","volume","brightness","tripDistance","tripLitres","tripAverage","tripStarted","esp","comfort","cd","frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    static final String[] SOURCE_NAMES={"Aucune source","Vitesse","Régime moteur","Température moteur","Consommation instantanée","Consommation moyenne","Climatisation","Contact","Marche arrière","Défaut moteur","Volume","Luminosité","Distance du trajet","Carburant consommé","Moyenne du trajet","Début du trajet","Liaison CAN","Bus Confort","Bus Chargeur CD","Radar avant gauche","Radar avant centre","Radar avant droite","Radar arrière gauche","Radar arrière centre","Radar arrière droite"};
    static final String[] RENDERERS={"digital","dial","arc","segments","bar","vertical","history","led","condition","minmax"};
    static final String[] RENDER_NAMES={"Grands chiffres","Cadran à aiguille","Arc","Segments LED","Barre horizontale","Barre verticale","Courbe historique","Voyant","Texte conditionnel","Valeur / min / max"};
    static final String[] TRIGGERS={"always","change","nonzero","above","below","reverse"};
    static final String[] TRIGGER_NAMES={"Toujours visible","Sur changement de valeur","Si valeur non nulle","Si supérieur au seuil","Si inférieur au seuil","En marche arrière"};
    static final String[] POSITIONS={"top_left","top_center","top_right","center_left","center","center_right","bottom_left","bottom_center","bottom_right"};
    static final String[] POSITION_NAMES={"Haut gauche","Haut centre","Haut droite","Centre gauche","Centre","Centre droite","Bas gauche","Bas centre","Bas droite"};
    static void catalogue(Activity a,boolean overlay,Chosen selected){DashboardCatalogue.show(a,overlay,selected);}
    static void configure(Activity a,DashboardLayout.Item original,boolean overlay,boolean fresh,Saved save,Runnable delete){DashboardWidgetEditor.show(a,original,overlay,fresh,save,delete);}
    static String sourceName(DashboardLayout.Source s){for(int n=0;n<ANDROID_KEYS.length;n++)if(s.key.equals("android."+ANDROID_KEYS[n]))return "Android · "+I18n.t(ANDROID_NAMES[n]);for(int n=0;n<LOCAL_KEYS.length;n++)if(s.key.equals("local."+LOCAL_KEYS[n]))return I18n.t(LOCAL_NAMES[n]);if(s.key.equals("dbc"))return (s.label.isEmpty()?s.signal:s.label)+" · "+s.bus;for(int n=0;n<SOURCE_KEYS.length;n++)if(SOURCE_KEYS[n].equals(s.key))return I18n.t(SOURCE_NAMES[n]);return s.key;}
    static void chooseSource(Activity a,DashboardLayout.Source current,SourceSelected selected){
        DbcSignalPicker.showSingle(a,VehicleDbc.getInstance(a),(catalogue,signals,function)->{
            if(signals.isEmpty()){selected.set(new DashboardLayout.Source(""));return;}
            DbcSignalPicker.Input picked=signals.get(0);DashboardLayout.Source s;
            if(current.key.equals("dbc")&&current.dbc.equals(catalogue.fingerprint)&&current.bus.equals(picked.bus)&&current.signal.equals(picked.signal.key))s=current.copy();
            else{s=new DashboardLayout.Source("dbc");s.min=DashboardLayout.finite(picked.signal.min)?picked.signal.min:0;s.max=DashboardLayout.finite(picked.signal.max)&&picked.signal.max>s.min?picked.signal.max:s.min+1;}
            s.dbc=catalogue.fingerprint;s.bus=picked.bus;s.signal=picked.signal.key;s.label=FavoriteSignals.name(a,catalogue.fingerprint,picked.bus,picked.signal.key,picked.signal.name);selected.set(s);
        });
    }
    private static final String[] ANDROID_KEYS=new String[]{"media.title","media.artist","media.album","media.state","call.name","call.number","call.state","navigation.instruction","navigation.distance","navigation.eta","voice.state","voice.intent"},ANDROID_NAMES=new String[]{"Titre du média","Artiste","Album","État du média","Nom de l’appelant","Numéro de l’appelant","État de l’appel","Instruction de navigation","Distance de navigation","Arrivée estimée","État de reconnaissance vocale","Intention reconnue"},LOCAL_KEYS=new String[]{"tripDuration","tripDistance","tripLitres","tripAverage","esp","comfort","cd","speed","rpm","temp","clock","date"},LOCAL_NAMES=new String[]{"Durée du trajet","Distance du trajet","Carburant du trajet","Consommation moyenne du trajet","Liaison CAN","Bus Confort","Bus Chargeur CD","Vitesse associée","Régime associé","Température associée","Horloge","Date"};
    static void choosePortableSource(Activity a,DashboardLayout.Source current,SourceSelected selected){
        new AlertDialog.Builder(a).setTitle(I18n.t("Source du champ")).setItems(new String[]{I18n.t("Signal CAN / DBC"),I18n.t("Source Android"),I18n.t("Donnée locale"),I18n.t("Aucune source")},(d,index)->{
            if(index==0){chooseSource(a,current,s->{DbcCatalogue catalogue=VehicleDbc.getInstance(a).catalogue();if(catalogue!=null&&s.key.equals("dbc"))s.unit=catalogue.signalUnit(s.signal);selected.set(s);});return;}
            if(index==3){selected.set(new DashboardLayout.Source(""));return;}
            String[] keys=index==1?ANDROID_KEYS:LOCAL_KEYS;
            String[] names=index==1?ANDROID_NAMES:LOCAL_NAMES;
            String prefix=index==1?"android.":"local.";
            new AlertDialog.Builder(a).setTitle(index==1?I18n.t("Source Android"):I18n.t("Donnée locale")).setItems(I18n.labels(names),(picker,choice)->{DashboardLayout.Source s=new DashboardLayout.Source(prefix+keys[choice]);s.label=names[choice];s.unit=index==1?"":new String[]{"s","km","L","L/100 km","","","","km/h","tr/min","°C","",""}[choice];selected.set(s);}).setNegativeButton(I18n.t("Annuler"),null).show();
        }).setNegativeButton(I18n.t("Annuler"),null).show();
    }
    static void overlaySettings(Activity a,LinearLayout parent,Runnable refresh){
        label(a,parent,I18n.t("Overlay"));label(a,parent,I18n.t("Ajoutez chaque superposition, puis configurez ses signaux, son apparence et son déclencheur."));
        action(a,parent,I18n.t("Ajouter un overlay"),()->{if(DashboardConfig.load(a,true).size()>=64){Toast.makeText(a,I18n.t("64 overlays maximum : retirez-en un avant d’en ajouter."),Toast.LENGTH_LONG).show();return;}catalogue(a,true,item->configure(a,item,true,true,saved->{List<DashboardLayout.Item> list=DashboardConfig.load(a,true);if(list.size()>=64){Toast.makeText(a,I18n.t("64 overlays maximum"),Toast.LENGTH_LONG).show();return false;}list.add(saved);DashboardConfig.save(a,true,list);refresh.run();return true;},()->{}));});
        if(android.os.Build.VERSION.SDK_INT>=23&&!android.provider.Settings.canDrawOverlays(a))action(a,parent,I18n.t("Autoriser les overlays Android"),()->a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+a.getPackageName()))));
        List<DashboardLayout.Item> items=DashboardConfig.load(a,true);if(items.isEmpty())label(a,parent,I18n.t("Aucun overlay ajouté. Le radar, le volume et la luminosité sont les premiers modèles du catalogue."));
        for(DashboardLayout.Item item:items){
            DashboardThemes.Palette t=ThemeUi.current(a);LinearLayout row=new LinearLayout(a);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setMinimumHeight(SettingsUi.dp(a,58));row.setPadding(SettingsUi.dp(a,10),SettingsUi.dp(a,4),SettingsUi.dp(a,8),SettingsUi.dp(a,4));
            android.graphics.drawable.GradientDrawable background=SettingsUi.surface(a,t.surface,10);background.setStroke(SettingsUi.dp(a,1),ThemeUi.alpha(t.muted,45));row.setBackground(background);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,SettingsUi.dp(a,4),0,SettingsUi.dp(a,4));parent.addView(row,lp);
            Switch enabled=new Switch(a);enabled.setContentDescription(I18n.t("Activer ou désactiver l’overlay ")+item.title);enabled.setChecked(item.enabled);row.addView(enabled,new LinearLayout.LayoutParams(-2,SettingsUi.dp(a,48)));enabled.setOnCheckedChangeListener((b,on)->{item.enabled=on;DashboardConfig.save(a,true,items);});
            TextView title=SettingsUi.label(a,item.title+" · "+TRIGGER_NAMES[index(TRIGGERS,item.trigger)],16,t.text);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(SettingsUi.dp(a,12),0,SettingsUi.dp(a,4),0);title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            TextView arrow=SettingsUi.label(a,"›",25,t.muted);arrow.setPadding(0,0,SettingsUi.dp(a,10),0);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(arrow,new LinearLayout.LayoutParams(-2,-2));
            row.setContentDescription(I18n.t("Configurer l’overlay ")+item.title);row.setFocusable(true);row.setOnClickListener(v->configure(a,item,true,false,saved->{List<DashboardLayout.Item> list=DashboardConfig.load(a,true);replace(list,saved);DashboardConfig.save(a,true,list);refresh.run();return true;},()->{List<DashboardLayout.Item> list=DashboardConfig.load(a,true);remove(list,item.id);DashboardConfig.save(a,true,list);refresh.run();}));
            ImageButton preview=new ImageButton(a);preview.setImageResource(android.R.drawable.ic_menu_view);preview.setColorFilter(t.accent);preview.setBackground(SettingsUi.surface(a,t.raised,8));preview.setContentDescription(I18n.t("Aperçu 5 s · ")+item.title);row.addView(preview,new LinearLayout.LayoutParams(SettingsUi.dp(a,44),SettingsUi.dp(a,44)));preview.setOnClickListener(v->{DashboardConfig.prefs(a).edit().putString("preview",item.id).putLong("preview_until",android.os.SystemClock.elapsedRealtime()+5000).apply();Toast.makeText(a,I18n.t("Aperçu avec les valeurs disponibles"),Toast.LENGTH_SHORT).show();});
        }
    }
    static void replace(List<DashboardLayout.Item> list,DashboardLayout.Item item){for(int n=0;n<list.size();n++)if(list.get(n).id.equals(item.id)){list.set(n,item);return;}}
    static void remove(List<DashboardLayout.Item> list,String id){for(int n=list.size()-1;n>=0;n--)if(list.get(n).id.equals(id))list.remove(n);}
    static LinearLayout form(Activity a){LinearLayout f=new LinearLayout(a);f.setOrientation(LinearLayout.VERTICAL);f.setPadding(16,8,16,8);return f;}
    static ScrollView scroll(Activity a,LinearLayout f){ScrollView s=new ScrollView(a);s.addView(f);return s;}
    static void label(Activity a,LinearLayout f,String value){TextView t=SettingsUi.label(a,value,15,ThemeUi.current(a).muted);t.setPadding(4,8,4,8);f.addView(t);}
    static Button action(Activity a,LinearLayout f,String value,Runnable run){Button b=new Button(a);b.setText(value);b.setAllCaps(false);b.setTextColor(ThemeUi.current(a).text);b.setBackground(SettingsUi.surface(a,ThemeUi.current(a).raised,8));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,3,0,3);f.addView(b,p);b.setOnClickListener(v->run.run());return b;}
    static EditText edit(Activity a,LinearLayout f,String name,String value,boolean numeric){label(a,f,name);EditText e=new EditText(a);e.setSingleLine(true);e.setContentDescription(name);e.setText(value);e.setTextSize(16);e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);if(numeric)e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);ThemeUi.styleInput(e);f.addView(e);return e;}
    static Spinner spinner(Activity a,LinearLayout f,String name,String[] values,int selected){label(a,f,name);Spinner s=new Spinner(a);ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,I18n.labels(values)){public View getView(int p,View v,android.view.ViewGroup g){TextView t=(TextView)super.getView(p,v,g);t.setTextColor(ThemeUi.current(a).text);return t;}};s.setAdapter(adapter);s.setSelection(Math.max(0,selected));s.setContentDescription(name);f.addView(s,new LinearLayout.LayoutParams(-1,SettingsUi.dp(a,48)));return s;}
    static LinearLayout section(Activity a,LinearLayout f,String title){LinearLayout content=form(a);content.setVisibility(View.GONE);Button toggle=action(a,f,"▸ "+title,()->{});toggle.setOnClickListener(v->{boolean open=content.getVisibility()==View.VISIBLE;content.setVisibility(open?View.GONE:View.VISIBLE);toggle.setText((open?"▸ ":"▾ ")+title);});f.addView(content);return content;}
    static String[] numbers(int count){String[] s=new String[count];for(int n=0;n<count;n++)s[n]=Integer.toString(n+1);return s;}
    static int index(String[] values,String value){for(int n=0;n<values.length;n++)if(values[n].equals(value))return n;return 0;}
    static double parse(EditText e){try{double d=Double.parseDouble(e.getText().toString().trim().replace(',','.'));if(DashboardLayout.finite(d))return d;}catch(NumberFormatException ignored){}throw new IllegalArgumentException("Nombre invalide : "+e.getContentDescription());}
    static String num(double d){return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();}
    static void show(Activity a,AlertDialog d,int width){d.show();UiNavigation.track(d);d.getWindow().setBackgroundDrawable(SettingsUi.surface(a,ThemeUi.current(a).background,12));d.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-24,SettingsUi.dp(a,width)),-2);}
    private DashboardEditor(){}
}
