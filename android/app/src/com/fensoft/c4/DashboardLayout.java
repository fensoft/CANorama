package com.fensoft.c4;

import java.util.*;

/** Platform-independent dashboard catalogue, placement and signal conversion. */
final class DashboardLayout {
    static final int MIN_PRECISION=-6,MAX_PRECISION=6;
    static final int COLUMNS=8,ROWS=5,MAX_PAGES=64;
    static final int MAX_WIDGETS=MAX_PAGES*COLUMNS*ROWS;static final String HOME_PAGE="home";
    static final class Type {
        final String id,name,group,renderer,key,unit;final double min,max;final int w,h;
        Type(String id,String name,String group,String renderer,String key,String unit,double min,double max,int w,int h){this.id=id;this.name=name;this.group=group;this.renderer=renderer;this.key=key;this.unit=unit;this.min=min;this.max=max;this.w=w;this.h=h;}
        @Override public String toString(){return name;}
    }
    private static Type t(String id,String name,String group,String renderer,String key,String unit,double min,double max,int w,int h){return new Type(id,name,group,renderer,key,unit,min,max,w,h);}
    static final Type[] TYPES={
        t("digital","Valeur numérique","Instruments","digital","","",0,100,2,2),
        t("dial","Cadran à aiguille","Instruments","dial","","",0,100,2,2),
        t("arc","Jauge en arc","Instruments","arc","","",0,100,2,2),
        t("segments","Segments LED","Instruments","segments","","",0,100,2,2),
        t("bar","Barre horizontale","Instruments","bar","","",0,100,3,1),
        t("vertical","Barre verticale","Instruments","vertical","","",0,100,1,3),
        t("history","Courbe historique","Instruments","history","","",0,100,4,2),
        t("led","Voyant lumineux","Instruments","led","","",0,1,1,1),
        t("condition","Texte conditionnel","Instruments","condition","","",0,1,2,1),
        t("minmax","Valeur · min / max","Instruments","minmax","","",0,100,2,2),
        t("speed","Vitesse","Véhicule","dial","speed","km/h",0,240,2,2),
        t("rpm","Régime moteur","Véhicule","dial","rpm","tr/min",0,8000,2,2),
        t("temp","Température moteur","Véhicule","arc","temp","°C",-40,130,2,2),
        t("fuel","Consommation instantanée","Véhicule","history","fuel","L/100 km",0,20,3,2),
        t("averageFuel","Consommation moyenne","Véhicule","digital","averageFuel","L/100 km",0,20,2,2),
        t("climate","Climatisation","Véhicule","digital","climate","°C",10,35,2,1),
        t("ignition","Contact","Véhicule","led","ignition","",0,1,1,1),
        t("reverse","Marche arrière","Véhicule","led","reverse","",0,1,1,1),
        t("fault","Défaut moteur","Véhicule","led","fault","",0,1,1,1),
        t("radar","Radar de recul","Véhicule","radar","reverse","",0,1,3,3),
        t("volume","Volume","Autoradio","bar","volume","%",0,100,3,1),
        t("brightness","Luminosité","Autoradio","bar","brightness","%",0,100,3,1),
        t("clock","Horloge","Informations","clock","","",0,1,2,1),
        t("date","Date","Informations","date","","",0,1,2,1),
        t("duration","Durée du trajet","Trajet","duration","tripStarted","",0,1,2,1),
        t("distance","Distance du trajet","Trajet","digital","tripDistance","km",0,1000,2,1),
        t("litres","Carburant consommé","Trajet","digital","tripLitres","L",0,80,2,1),
        t("tripAverage","Moyenne du trajet","Trajet","digital","tripAverage","L/100 km",0,20,2,1),
        t("connection","Liaison CAN","Informations","connection","esp","",0,1,2,1),
        t("comfort","Bus Confort","Informations","led","comfort","",0,1,1,1),
        t("cd","Bus Chargeur CD","Informations","led","cd","",0,1,1,1),
        t("logger","Raccourci CAN logger","Raccourcis","shortcut","CAN logger","",0,1,2,1),
        t("settings","Raccourci Réglages","Raccourcis","shortcut","Réglages","",0,1,2,1),
        t("camera","Raccourci Caméra","Raccourcis","shortcut","CVBS","",0,1,2,1),
        t("trips","Raccourci Historique","Raccourcis","shortcut","Historique","",0,1,2,1),
        t("alarm","Alerte à seuil","Alertes","condition","","",0,100,3,1),
        t("openings","Ouvrants","Carrosserie","vehicle_panel","","",0,1,3,3),
        t("exteriorLights","Eclairage","Carrosserie","vehicle_panel","","",0,1,3,3),
        t("seatbelts","Ceintures","Carrosserie","vehicle_panel","","",0,1,3,3),
        t("cruiseControl","Régulateur / limiteur","Conduite","vehicle_panel","","km/h",0,254,3,2),
        t("tyres","Pression des pneus","Conduite","vehicle_panel","","bar",0,6.2,3,3),
        t("maintenance","Échéance d’entretien","Conduite","vehicle_panel","","",0,140000,3,2),
        t("fuelRange","Réservoir et autonomie","Conduite","vehicle_panel","","",0,100,3,2),
        t("gearbox","Rapport et mode de boîte","Conduite","vehicle_panel","","",0,15,2,2),
        t("engineTemperatures","Températures eau / huile","Moteur et clim","vehicle_panel","","°C",-40,150,4,3),
        t("ecuVoltage","Tension calculateur frein","Moteur et clim","vehicle_panel","","V",7,18.5,3,2),
        t("dualClimate","Climatisation bi-zone","Moteur et clim","vehicle_panel","","",0,35,4,3),
        t("acDiagnostics","Diagnostic climatisation","Moteur et clim","vehicle_panel","","",0,4000,4,2),
        t("portableOpenings","Ouvrants configurables","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableSeatbelts","Boucles de ceinture","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableClimate","Climatisation bizone","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableValues","Panneau multivaleurs","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableAlerts","Liste d’alertes","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableTrip","Résumé de trajet","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableMedia","Carte média","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableCall","Carte appel","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableNavigation","Instruction de navigation","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableTyres","État des pneumatiques","Panneaux configurables","portable_panel","","",0,1,4,3),
        t("portableConnection","État de liaison","Panneaux configurables","portable_panel","","",0,1,4,2)
    };
    static final String[] OVERLAYS={"radar","volume","brightness","digital","dial","arc","segments","bar","vertical","history","led","condition","minmax","alarm","speed","rpm","temp","fuel","averageFuel","climate","fault","ignition","reverse","clock","date","duration","distance","litres","tripAverage","connection","comfort","cd","portableOpenings","portableSeatbelts","portableClimate","portableValues","portableAlerts","portableTrip","portableMedia","portableCall","portableNavigation","portableTyres","portableConnection"};
    static Type type(String id){for(Type t:TYPES)if(t.id.equals(id))return t;return TYPES[0];}
    static final class Source {
        String key,dbc="",bus="Confort",signal="",label="",unit="auto";double factor=1,offset=0,min=0,max=7;
        String recipe="";String guardSignal="";double guardValue=0;boolean bounded;
        Source(String key){this.key=key;}
        double read(Map<String,?> state,Map<String,String> signals,String fingerprint){
            Object raw="dbc".equals(key)?(!dbc.isEmpty()&&dbc.equals(fingerprint)?signals.get(bus+";"+signal):null):state.get(key);
            if(raw==null)return Double.NaN;
            try{if(!guardSignal.isEmpty()){String guard=signals.get(bus+";"+guardSignal);if(guard==null||Double.parseDouble(guard)!=guardValue)return Double.NaN;}double v=raw instanceof Boolean?((Boolean)raw?1:0):Double.parseDouble(raw.toString());if(bounded&&(!finite(v)||v<min||v>max))return Double.NaN;double result=v*factor+offset;return finite(result)?result:Double.NaN;}catch(NumberFormatException e){return Double.NaN;}
        }
        Source copy(){Source s=new Source(key);s.recipe=recipe;s.dbc=dbc;s.bus=bus;s.signal=signal;s.label=label;s.unit=unit;s.factor=factor;s.offset=offset;s.min=min;s.max=max;s.guardSignal=guardSignal;s.guardValue=guardValue;s.bounded=bounded;return s;}
        boolean same(Source s){return s!=null&&key.equals(s.key)&&dbc.equals(s.dbc)&&bus.equals(s.bus)&&signal.equals(s.signal)&&factor==s.factor&&offset==s.offset&&unit.equals(s.unit)&&recipe.equals(s.recipe)&&bounded==s.bounded&&(!bounded||min==s.min&&max==s.max)&&guardSignal.equals(s.guardSignal)&&guardValue==s.guardValue;}
    }
    static final class Item {
        String id=UUID.randomUUID().toString(),type,title,unit,renderer,onText="Actif",offText="Inactif",trigger="always",position="top_right";
        String page=HOME_PAGE,levelMode="direct";
        int x,y,w,h,doors=5,decimals=1,color=0,seconds=3,size=100,priority=50;double min,max,threshold=0,hysteresis=0;String condition="";boolean enabled=true,autoPrecision;
        Source source;final Map<String,Source> inputs=new LinkedHashMap<>();
        Item copy(){Item c=new Item();c.id=id;c.page=page;c.levelMode=levelMode;c.type=type;c.title=title;c.unit=unit;c.renderer=renderer;c.onText=onText;c.offText=offText;c.trigger=trigger;c.position=position;c.doors=doors;c.x=x;c.y=y;c.w=w;c.h=h;c.decimals=decimals;c.autoPrecision=autoPrecision;c.color=color;c.seconds=seconds;c.size=size;c.priority=priority;c.min=min;c.max=max;c.threshold=threshold;c.hysteresis=hysteresis;c.condition=condition;c.enabled=enabled;c.source=source.copy();for(Map.Entry<String,Source> e:inputs.entrySet())c.inputs.put(e.getKey(),e.getValue().copy());return c;}
    }
    static Item create(String id){Type t=type(id);Item i=new Item();i.type=t.id;i.renderer=t.renderer;i.title=t.name;i.unit="auto";i.source=new Source(t.key);i.min=t.min;i.max=t.max;i.w=t.w;i.h=t.h;
        if(id.equals("volume")||id.equals("brightness"))i.trigger="change";
        if(id.equals("radar"))i.trigger="reverse";
        if(id.equals("alarm")){i.trigger="above";i.threshold=90;i.onText="ALERTE";i.offText="Normal";}
        C4Widgets.configure(i);PortablePanels.configure(i);return i;
    }
    static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    static boolean level(Item item){return item.type.equals("volume")||item.type.equals("brightness");}
    static boolean percentLevel(Item item){return level(item)&&item.levelMode.equals("percent");}
    static double levelValue(Item item,double value,String fingerprint,double dbcMin,double dbcMax){
        if(!percentLevel(item)||!finite(value))return value;
        if(!item.source.key.equals("dbc"))return Math.max(0,Math.min(100,value));
        GaugeRange range=dbcRange(item,fingerprint,dbcMin,dbcMax);
        return range.valid?Math.max(0,Math.min(100,(value-range.min)/(range.max-range.min)*100)):Double.NaN;
    }
    static final class GaugeRange {
        final double min,max;final boolean dbc,valid;
        GaugeRange(double min,double max,boolean dbc){this.min=min;this.max=max;this.dbc=dbc;valid=finite(min)&&finite(max)&&max>min&&finite(max-min);}
    }
    /** DBC bounds are already physical: only the user's additional conversion is applied. */
    static GaugeRange gaugeRange(Item item,boolean overlay,String fingerprint,double dbcMin,double dbcMax){
        if(percentLevel(item)){
            if(item.source.key.equals("dbc")&&!dbcRange(item,fingerprint,dbcMin,dbcMax).valid)return new GaugeRange(Double.NaN,Double.NaN,true);
            return new GaugeRange(0,100,item.source.key.equals("dbc"));
        }
        if((!overlay&&!level(item))||!item.source.key.equals("dbc"))return new GaugeRange(item.min,item.max,false);
        return dbcRange(item,fingerprint,dbcMin,dbcMax);
    }
    private static GaugeRange dbcRange(Item item,String fingerprint,double dbcMin,double dbcMax){
        if(item.source.dbc.isEmpty()||!item.source.dbc.equals(fingerprint)||!finite(dbcMin)||!finite(dbcMax)||dbcMax<=dbcMin)return new GaugeRange(Double.NaN,Double.NaN,true);
        double a=dbcMin*item.source.factor+item.source.offset,b=dbcMax*item.source.factor+item.source.offset;
        return new GaugeRange(Math.min(a,b),Math.max(a,b),true);
    }
    static String unit(Item item,String fingerprint,String dbcUnit){
        if(percentLevel(item))return "%";
        if(!"auto".equalsIgnoreCase(item.unit.trim()))return item.unit;
        if(item.source.key.equals("dbc"))return !item.source.dbc.isEmpty()&&item.source.dbc.equals(fingerprint)?dbcUnit:"";
        if(!item.source.key.isEmpty())for(Type type:TYPES)if(type.key.equals(item.source.key))return type.unit;
        return "";
    }
    static Map<String,Source> channels(List<Item> items){Map<String,Source> owners=new LinkedHashMap<>();List<String> keys=Arrays.asList("speed","rpm","temp","fuel","averageFuel","climate","ignition","reverse","fault","volume","brightness");for(Item i:items)if(i.enabled&&i.source.key.equals("dbc")&&keys.contains(i.type)&&!owners.containsKey(i.type))owners.put(i.type,i.source.copy());return owners;}
    static boolean fits(List<Item> items,String own,int x,int y,int w,int h){
        String page=HOME_PAGE;for(Item item:items)if(item.id.equals(own)){page=item.page;break;}
        return fits(items,own,page,x,y,w,h);
    }
    static boolean fits(List<Item> items,String own,String page,int x,int y,int w,int h){
        if(x<0||y<0||w<1||h<1||w>COLUMNS||h>ROWS||x>COLUMNS-w||y>ROWS-h)return false;
        for(Item i:items)if(i.page.equals(page)&&!i.id.equals(own)&&x<i.x+i.w&&x+w>i.x&&y<i.y+i.h&&y+h>i.y)return false;
        return true;
    }
    static boolean place(List<Item> items,Item i){for(int y=0;y<ROWS;y++)for(int x=0;x<COLUMNS;x++)if(fits(items,i.id,i.page,x,y,i.w,i.h)){i.x=x;i.y=y;return true;}return false;}
    static String format(double value,int precision){return finite(value)?java.math.BigDecimal.valueOf(value).setScale(Math.max(MIN_PRECISION,Math.min(18,precision)),java.math.RoundingMode.HALF_UP).toPlainString().replace('.',','):"—";}
    private DashboardLayout(){}
}
