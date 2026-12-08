package com.fensoft.c4;

import android.content.*;
import org.json.*;
import java.util.*;

/** Versioned, per-instance storage. Dialogs work on copies and commit only on Save. */
final class DashboardConfig {
    static final String PREFERENCES="dashboard_layout",WIDGETS="widgets",OVERLAYS="overlays";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFERENCES,Context.MODE_PRIVATE);}
    static synchronized void initialize(Context c){
        LegacyDashboardMigration.initialize(c);
        SharedPreferences p=prefs(c);if(!p.contains("pages"))p.edit().putString("pages",DashboardPages.defaults().toString()).apply();DashboardPages.recoverLocal(p);if(p.contains(WIDGETS)&&p.contains(OVERLAYS))return;
        List<DashboardLayout.Item> widgets=new ArrayList<>(),overlays=new ArrayList<>();
        Map<String,?> legacy=c.getSharedPreferences("rt3_associations",0).getAll();
        // An existing installation keeps its dashboard and three existing floating features.
        if(!legacy.isEmpty()||ThemeUi.preferences(c).contains(DashboardWidgets.PREFERENCE)){
            for(String type:new String[]{"speed","rpm","temp","averageFuel","duration","distance","climate","connection"}){
                DashboardLayout.Item i=DashboardLayout.create(type);i.w=2;i.h=type.equals("speed")||type.equals("rpm")||type.equals("temp")||type.equals("averageFuel")?2:1;
                if(DashboardLayout.place(widgets,i))widgets.add(i);
            }
            for(String type:new String[]{"radar","volume","brightness"})overlays.add(DashboardLayout.create(type));
        }
        SharedPreferences.Editor e=p.edit();if(!p.contains(WIDGETS))e.putString(WIDGETS,encode(widgets));if(!p.contains(OVERLAYS))e.putString(OVERLAYS,encode(overlays));e.putInt("version",1).apply();
    }
    static List<DashboardLayout.Item> load(Context c,boolean overlay){initialize(c);return decode(prefs(c).getString(overlay?OVERLAYS:WIDGETS,"[]"),overlay);}
    static void save(Context c,boolean overlay,List<DashboardLayout.Item> items){prefs(c).edit().putString(overlay?OVERLAYS:WIDGETS,encode(items)).apply();}
    static JSONObject positions(Context c){
        SharedPreferences p=prefs(c);if(p.contains("overlay_positions"))try{return new JSONObject(p.getString("overlay_positions","{}"));}catch(JSONException ignored){return new JSONObject();}
        JSONObject positions=new JSONObject();SharedPreferences old=c.getSharedPreferences("dashboard_overlay_positions",0);
        try{for(DashboardLayout.Item i:load(c,true))if(old.contains(i.id+".anchor"))positions.put(i.id,new JSONObject().put("anchor",old.getString(i.id+".anchor",i.position)).put("x",old.getFloat(i.id+".x",0)).put("y",old.getFloat(i.id+".y",0)));}catch(JSONException|ClassCastException ignored){}
        p.edit().putString("overlay_positions",positions.toString()).apply();return positions;
    }
    static void position(Context c,String id,String anchor,float x,float y){try{JSONObject all=positions(c);all.put(id,new JSONObject().put("anchor",anchor).put("x",x).put("y",y));prefs(c).edit().putString("overlay_positions",all.toString()).apply();}catch(JSONException e){throw new IllegalArgumentException(e);}}
    static Set<String> migrated(Context c){return new HashSet<>(prefs(c).getStringSet("migrated_display_associations",Collections.emptySet()));}
    /** Move simple display bindings into their owner, keeping originals as a reversible archive. */
    static synchronized void migrateDisplays(Context c){
        initialize(c);SharedPreferences p=prefs(c);DbcCatalogue catalogue=VehicleDbc.getInstance(c).catalogue();if(catalogue==null||catalogue.fingerprint.equals(p.getString("migrated_dbc","")))return;
        List<DashboardLayout.Item> widgets=decode(p.getString(WIDGETS,"[]"),false),overlays=decode(p.getString(OVERLAYS,"[]"),true);Set<String> moved=migrated(c),targets=new HashSet<>();
        Map<String,DbcCatalogue.SignalInfo> definitions=new HashMap<>();for(DbcCatalogue.SignalInfo s:catalogue.signalDefinitions())definitions.put(s.key,s);
        Map<String,?> legacy=c.getSharedPreferences("rt3_associations",0).getAll();List<String> keys=new ArrayList<>(legacy.keySet());Collections.sort(keys);
        for(String key:keys){
            if(moved.contains(key)||!(legacy.get(key) instanceof String))continue;String[] parts=key.split(" · ");if(parts.length<4||!parts[0].equals("SIGNAL")||!parts[1].equals(catalogue.fingerprint))continue;
            SignalAssociation rule=SignalAssociation.parse((String)legacy.get(key));if(rule.legacy||!rule.filter.operator.equals("any"))continue;
            String type="",input="";int metric=VehicleMeasurements.index(rule.action);if(metric>=0)type=VehicleMeasurements.KEYS[metric];
            if(rule.action.equals(SignalAssociation.SET_VOLUME))type="volume";if(rule.action.equals(SignalAssociation.SET_BRIGHTNESS))type="brightness";
            String sensor=SignalAssociation.parkingSensor(rule.action);if(sensor!=null){type="radar";input=sensor;}if(rule.action.equals(SignalAssociation.SET_PARKING_VISIBLE)){type="radar";input="parkingVisible";}
            if(type.isEmpty()||!targets.add(type+"/"+input))continue;
            DbcCatalogue.SignalInfo signal=definitions.get(parts[3]);if(signal==null)continue;DashboardLayout.Source source=new DashboardLayout.Source("dbc");source.dbc=catalogue.fingerprint;source.bus=parts[2];source.signal=signal.key;source.label=signal.name;source.min=signal.min;source.max=signal.max;
            boolean floating=type.equals("radar")||type.equals("volume")||type.equals("brightness");List<DashboardLayout.Item> list=floating?overlays:widgets;DashboardLayout.Item owner=null;
            for(DashboardLayout.Item i:list)if(i.type.equals(type)){owner=i;break;}
            if(owner==null){if(!floating&&widgets.size()>=DashboardLayout.MAX_WIDGETS)continue;owner=DashboardLayout.create(type);owner.page=DashboardPages.id(DashboardPages.load(c),0);if(!floating&&!DashboardLayout.place(widgets,owner))continue;list.add(owner);}
            DashboardLayout.Source existing=input.isEmpty()?owner.source:owner.inputs.get(input);
            // Never replace a source already customized by the user.
            if(existing!=null&&existing.key.equals("dbc"))continue;
            if(input.isEmpty())owner.source=source;else owner.inputs.put(input,source);moved.add(key);
        }
        p.edit().putString(WIDGETS,encode(widgets)).putString(OVERLAYS,encode(overlays)).putStringSet("migrated_display_associations",moved).putString("migrated_dbc",catalogue.fingerprint).commit();
    }
    static JSONObject sourceJson(DashboardLayout.Source s)throws JSONException{return new JSONObject().put("key",s.key).put("dbc",s.dbc).put("bus",s.bus).put("signal",s.signal).put("label",s.label).put("unit",s.unit).put("recipe",s.recipe).put("factor",s.factor).put("offset",s.offset).put("min",s.min).put("max",s.max).put("bounded",s.bounded).put("guardSignal",s.guardSignal).put("guardValue",s.guardValue);}
    static DashboardLayout.Source source(JSONObject o){DashboardLayout.Source s=new DashboardLayout.Source(o.optString("key",""));s.dbc=o.optString("dbc");s.bus=o.optString("bus","Confort");s.signal=o.optString("signal");s.label=o.optString("label");s.unit=o.optString("unit","auto");s.recipe=o.optString("recipe","");s.factor=number(o,"factor",1);s.offset=number(o,"offset",0);s.min=number(o,"min",0);s.max=number(o,"max",7);s.bounded=o.optBoolean("bounded",false);s.guardSignal=o.optString("guardSignal","");s.guardValue=number(o,"guardValue",0);return s;}
    private static double number(JSONObject o,String key,double fallback){double v=o.optDouble(key,fallback);return DashboardLayout.finite(v)?v:fallback;}
    static JSONObject json(DashboardLayout.Item i)throws JSONException{
        JSONObject o=new JSONObject().put("id",i.id).put("type",i.type).put("page",i.page).put("title",i.title).put("unit",i.unit).put("source",sourceJson(i.source)).put("x",i.x).put("y",i.y).put("w",i.w).put("h",i.h).put("min",i.min).put("max",i.max).put("decimals",i.decimals).put("autoPrecision",i.autoPrecision).put("color",i.color).put("threshold",i.threshold).put("onText",i.onText).put("offText",i.offText).put("enabled",i.enabled).put("trigger",i.trigger).put("seconds",i.seconds).put("position",i.position).put("size",i.size).put("priority",i.priority).put("condition",i.condition).put("hysteresis",i.hysteresis);
        o.put("renderer",i.renderer).put("doors",i.doors).put("levelMode",i.levelMode);JSONObject inputs=new JSONObject();for(Map.Entry<String,DashboardLayout.Source> e:i.inputs.entrySet())inputs.put(e.getKey(),sourceJson(e.getValue()));return o.put("inputs",inputs);
    }
    static String encode(List<DashboardLayout.Item> items){JSONArray a=new JSONArray();try{for(DashboardLayout.Item i:items)a.put(json(i));}catch(JSONException e){throw new IllegalArgumentException("Configuration invalide",e);}return a.toString();}
    static List<DashboardLayout.Item> decode(String text,boolean overlay){
        List<DashboardLayout.Item> list=new ArrayList<>();Set<String> ids=new HashSet<>();
        try{JSONArray a=new JSONArray(text);for(int n=0;n<a.length();n++){JSONObject o=a.optJSONObject(n);if(o==null)continue;DashboardLayout.Item i=DashboardLayout.create(o.optString("type"));if(LegacyDashboardMigration.isObsoleteType(o.optString("type"))){i.type=o.optString("type");i.renderer=i.type.equals("vehicleCentre")?"shortcut":"cockpit_panel";}i.id=o.optString("id",i.id);if(!ids.add(i.id))continue;
            i.doors=o.optInt("doors",5)==3?3:5;i.page=o.optString("page",DashboardLayout.HOME_PAGE);i.title=o.optString("title",i.title);i.unit=o.optString("unit",i.unit);i.renderer=o.optString("renderer",i.renderer);if(PortablePanels.isPanel(i.type))i.renderer="portable_panel";else if(i.renderer.equals("portable_panel"))i.renderer=DashboardLayout.type(i.type).renderer;if(C4Widgets.isPanel(i.type))i.renderer="vehicle_panel";else if(i.renderer.equals("vehicle_panel"))i.renderer=DashboardLayout.type(i.type).renderer;JSONObject s=o.optJSONObject("source");if(s!=null)i.source=source(s);
            i.levelMode=o.optString("levelMode","direct").equals("percent")?"percent":"direct";
            i.x=o.optInt("x");i.y=o.optInt("y");i.w=Math.max(1,Math.min(8,o.optInt("w",i.w)));i.h=Math.max(1,Math.min(5,o.optInt("h",i.h)));
            i.min=number(o,"min",i.min);i.max=number(o,"max",i.max);if(i.max<=i.min)i.max=i.min+1;i.threshold=number(o,"threshold",0);
            i.decimals=Math.max(DashboardLayout.MIN_PRECISION,Math.min(DashboardLayout.MAX_PRECISION,o.optInt("decimals",1)));i.autoPrecision=o.optBoolean("autoPrecision",false);i.color=o.optInt("color");i.seconds=Math.max(1,Math.min(120,o.optInt("seconds",3)));i.size=Math.max(50,Math.min(200,o.optInt("size",100)));i.priority=Math.max(0,Math.min(100,o.optInt("priority",50)));i.condition=o.optString("condition","");i.hysteresis=Math.max(0,number(o,"hysteresis",0));
            i.onText=o.optString("onText",i.onText);i.offText=o.optString("offText",i.offText);i.enabled=o.optBoolean("enabled",true);i.trigger=o.optString("trigger",i.trigger);i.position=o.optString("position",i.position);
            JSONObject inputs=o.optJSONObject("inputs");if(inputs!=null){if(C4Widgets.isPanel(i.type)||PortablePanels.isPanel(i.type))i.inputs.clear();Iterator<String> keys=inputs.keys();while(keys.hasNext()){String k=keys.next();JSONObject input=inputs.optJSONObject(k);if(input!=null)i.inputs.put(k,source(input));}}
            if(overlay||DashboardLayout.fits(list,i.id,i.page,i.x,i.y,i.w,i.h)||DashboardLayout.place(list,i))list.add(i);
        }}catch(JSONException e){android.util.Log.w("Dashboard","Configuration illisible",e);}return list;
    }
    /** Legacy associations remain intact; copy a compatible source only on explicit selection. */
    static Map<String,DashboardLayout.Source> legacySources(Context c){
        Map<String,DashboardLayout.Source> result=new TreeMap<>();Map<String,?> names=c.getSharedPreferences("rt3_association_names",0).getAll();
        for(Map.Entry<String,?> e:c.getSharedPreferences("rt3_associations",0).getAll().entrySet()){
            String[] p=e.getKey().split(" · ");if(p.length<4||!p[0].equals("SIGNAL")||!(e.getValue() instanceof String))continue;
            SignalAssociation rule=SignalAssociation.parse((String)e.getValue());if(rule.legacy||!rule.filter.operator.equals("any"))continue;
            DashboardLayout.Source s=new DashboardLayout.Source("dbc");s.dbc=p[1];s.bus=p[2];s.signal=p[3];s.label=String.valueOf(names.containsKey(e.getKey())?names.get(e.getKey()):p[3]);result.put(s.label+" · "+rule.action,s);
        }return result;
    }
    private DashboardConfig(){}
}
