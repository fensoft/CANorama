package com.fensoft.c4;

import java.util.*;

/** Audited B5/C4 physical-value bindings and presentation semantics, with no Android dependency. */
final class C4Widgets {
    static final String HASH="8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf";
    interface Reader { double read(DashboardLayout.Source source); }
    private static final Map<String,List<Input>> TYPES=new LinkedHashMap<>();
    private static final class Input {
        final String key,label,unit,signal;final double min,max;
        Input(String key,String label,String unit,int frame,String signal,double min,double max){this.key=key;this.label=label;this.unit=unit;this.signal=frame+":"+signal;this.min=min;this.max=max;}
    }
    private static Input b(String key,String label,int frame,String signal){return n(key,label,"",frame,signal,0,1);}
    private static Input n(String key,String label,String unit,int frame,String signal,double min,double max){return new Input(key,label,unit,frame,signal,min,max);}
    private static void type(String type,Input... inputs){TYPES.put(type,Arrays.asList(inputs));}
    static {
        type("openings",b("frontLeft","Porte avant gauche",544,"FRONT_LEFT_DOOR_STATUS"),b("frontRight","Porte avant droite",544,"FRONT_RIGHT_DOOR_STATUS"),b("rearLeft","Porte arrière gauche",544,"REAR_LEFT_DOOR_STATUS"),b("rearRight","Porte arrière droite",544,"REAR_RIGHT_DOOR_STATUS"),b("trunk","Coffre",544,"TRUNK_STATUS_USER"),b("bonnet","Capot",544,"BONNET_STATUS"),b("fuelCap","Trappe carburant",544,"FUEL_CAP"));
        type("exteriorLights",b("sidelights","Position",296,"SIDELIGHTS"),b("lowBeam","Croisement",296,"LOW_BEAM"),b("fullBeam","Route",296,"FULL_BEAM"),b("frontFog","Antibrouillards avant",296,"FRONT_FOG_LIGHTS"),b("rearFog","Antibrouillard arrière",296,"REAR_FOG_LIGHTS"),b("leftTurn","Clignotant gauche",296,"LEFT_TURN"),b("rightTurn","Clignotant droit",296,"RIGHT_TURN"),b("warnings","Feux de détresse",296,"WARNINGS"));
        type("dualClimate",n("center","Consigne centrée (code)","",483,"CENTER_TEMPERATURE_SETPOINT",0,7),n("leftCode","Consigne gauche (code)","",483,"FRONT_LEFT_TEMPERATURE_SETPOINT",0,22),n("rightCode","Consigne droite (code)","",483,"FRONT_RIGHT_TEMPERATURE_SETPOINT",0,22),b("leftMin","Minimum gauche",483,"FRONT_LEFT_MIN"),b("leftMax","Maximum gauche",483,"FRONT_LEFT_MAX"),b("rightMin","Minimum droite",483,"FRONT_RIGHT_MIN"),b("rightMax","Maximum droite",483,"FRONT_RIGHT_MAX"),n("fan","Pulseur (code)","",483,"AIR_SPEED_LEVEL",0,15),b("auto","Mode automatique",483,"AC_AUTOMATIC_MODE_STATUS"),b("dual","Deux zones",483,"AC_DUAL_MODE"),b("recirc","Recyclage",483,"AIR_RECYCLING_STATUS"),b("compressor","Compresseur (0 = marche)",483,"COMPRESSOR_STATUS"),b("visibility","Visibilité",483,"VISIBILITY_MODE_STATUS"),b("rearHeated","Lunette chauffante",483,"REAR_WINDOW_HEATING_STATUS"),n("leftDistribution","Distribution gauche","",483,"FRONT_LEFT_AIRFLOW_DISTRIBUTION",0,8),n("rightDistribution","Distribution droite","",483,"FRONT_RIGHT_AIRFLOW_DISTRIBUTION",0,8));
        type("cruiseControl",n("function","Fonction","",424,"FONCT_ACT_LVV_RVV",0,3),n("state","État","",424,"ETAT_FONCT_LVV_RVV",0,7),n("speed","Consigne","km/h",424,"CRUISE_CONTROL_SPEED",0,254),b("unit","Unité de traitement BSI",424,"UNITE_CONSIGNE_LVV_RVV"));
        type("tyres",n("frontLeft","Avant gauche","bar",929,"FRONT_LEFT_TYRE_PRESSURE",0,6.2),n("frontRight","Avant droite","bar",929,"FRONT_RIGHT_TYRE_PRESSURE",0,6.2),n("rearLeft","Arrière gauche","bar",929,"REAR_LEFT_TYRE_PRESSURE",0,6.2),n("rearRight","Arrière droite","bar",929,"REAR_RIGHT_TYRE_PRESSURE",0,6.2),b("alert","Pression basse signalée au démarrage",288,"TYRE_PRESSURE_TOO_LOW"));
        type("maintenance",n("distance","Distance","km",935,"DISTANCE",0,140000),n("days","Échéance","j",935,"TIME",0,730),b("distanceSign","Signe distance",935,"DISTANCE_SYMBOL"),b("daysSign","Signe échéance",935,"TIME_SYMBOL"),b("kind","Type",935,"MAINTENANCE_TYPE"),n("icon","Témoin clé","",935,"ICON_STATUS",0,2));
        type("engineTemperatures",n("coolant","Liquide de refroidissement","°C",246,"COOLANT_TEMPERATURE",-40,214),n("oil","Huile moteur","°C",353,"ENGINE_OIL_TEMPERATURE",-40,214));
        type("fuelRange",n("level","Niveau","%",353,"FILTERED_FUEL_LEVEL",0,100),n("range","Autonomie","km",545,"AUTONOMY",0,2000),b("reserve","Réserve",296,"LOW_FUEL"));
        type("seatbelts",b("frontLeft","Avant gauche",296,"FRONT_LEFT_SEATBELT"),b("frontRight","Avant droite",296,"FRONT_RIGHT_SEATBELT"),b("rearLeft","Arrière gauche",296,"REAR_LEFT_SEATBELT"),b("rearCenter","Arrière centre",296,"REAR_MIDDLE_SEATBELT"),b("rearRight","Arrière droite",658,"REAR_ROW2_RIGHT_SEATBELT_STATUS"),b("frontLeftBlink","Clignotement avant gauche",296,"FRONT_LEFT_SEATBELT_BLINK"),b("frontRightBlink","Clignotement avant droite",296,"FRONT_RIGHT_SEATBELT_BLINK"),b("rearLeftBlink","Clignotement arrière gauche",296,"REAR_LEFT_SEATBELT_BLINK"),b("rearRightBlink","Clignotement arrière droite",296,"REAR_RIGHT_SEATBELT_BLINK"));
        type("gearbox",n("gear","Rapport","",296,"GEAR_POSITION_TO_DISPLAY",0,15),n("mode","Programme","",296,"GEARBOX_MODE",0,6),n("kind","Type de boîte","",296,"GEARBOX_TYPE",0,3),b("blink","Clignotement",296,"CURRENT_GEAR_BLINK"));
        type("ecuVoltage",n("voltage","Alimentation calculateur de frein","V",230,"BATTERY_VOLTAGE_UC_BRAKE",7,18.5));
        type("acDiagnostics",n("pressure","Pression frigorifique","kPa",365,"PRESSURE_VALUE",0,4000),n("evaporator","Évaporateur","°C",365,"EVAPORATOR_TEMPERATURE",-40,80),b("compressor","Compresseur enclenché",365,"COMPRESSOR_STATUS"),b("rearHeated","Lunette chauffante",365,"REAR_WINDOW_HEATING_STATUS"));
    }
    static boolean isPanel(String type){return TYPES.containsKey(type);}
    static String[] keys(String type){List<Input> defs=TYPES.get(type);if(defs==null)return new String[0];String[] result=new String[defs.size()];for(int n=0;n<result.length;n++)result[n]=defs.get(n).key;return result;}
    private static Input input(String type,String key){List<Input> defs=TYPES.get(type);if(defs!=null)for(Input d:defs)if(d.key.equals(key))return d;return null;}
    static String label(String type,String key){Input d=input(type,key);return d==null?key:d.label;}
    static String unit(String type,String key){if(type.equals("dualClimate")&&(key.equals("leftTemp")||key.equals("rightTemp")))return "°C";if(type.equals("maintenance")){if(key.equals("signedDistance"))return "km";if(key.equals("signedDays"))return "j";}Input d=input(type,key);return d==null?"":d.unit;}
    static void configure(DashboardLayout.Item i){
        List<Input> defs=TYPES.get(i.type);if(defs==null)return;
        i.inputs.clear();i.decimals=(i.type.equals("dualClimate")||i.type.equals("tyres")||i.type.equals("ecuVoltage")||i.type.equals("acDiagnostics"))?1:0;
        for(Input d:defs){DashboardLayout.Source s=new DashboardLayout.Source("dbc");s.dbc=HASH;s.signal=d.signal;s.label=d.label;s.bounded=true;s.min=d.min;s.max=d.max;
            // These are already physical decoder outputs: never reapply DBC scale/offset.
            if(i.type.equals("fuelRange")&&d.key.equals("range")){s.guardSignal="545:CHECK_AUTONOMY";s.guardValue=0;}
            // Enum normalization, not DBC scaling: 658 has open=1/buckled=2, invalid=0/3.
            if(i.type.equals("seatbelts")&&d.key.equals("rearRight")){s.min=1;s.max=2;s.factor=-1;s.offset=2;}
            i.inputs.put(d.key,s);
        }
        // Composite panels consume only inputs; no stale hidden primary DBC dependency.
        i.source=new DashboardLayout.Source("");
    }
    static final class Panel {
        private final Map<String,Double> values=new HashMap<>();private final Map<String,String> texts=new HashMap<>();private boolean available;
        double value(String key){Double n=values.get(key);return n==null?Double.NaN:n;}
        String text(String key){String text=texts.get(key);return text!=null?text:DashboardLayout.format(value(key),1).replaceAll(",0$","");}
        boolean available(){return available;}
        private void put(String key,double value){values.put(key,value);}
        private void text(String key,String value){texts.put(key,value);}
        private void choice(String key,String... choices){int n=code(value(key));text(key,n>=0&&n<choices.length?choices[n]:"—");}
        private void binary(String key,String off,String on){choice(key,off,on);}
    }
    private static int code(double value){return DashboardLayout.finite(value)&&value>=0&&value<=Integer.MAX_VALUE&&value==Math.rint(value)?(int)value:-1;}
    static Panel read(DashboardLayout.Item i,Reader reader){
        Panel p=new Panel();List<Input> defs=TYPES.get(i.type);if(defs==null)return p;
        for(Input d:defs){DashboardLayout.Source s=i.inputs.get(d.key);double v=s==null?Double.NaN:reader.read(s);if(!DashboardLayout.finite(v)||v<d.min||v>d.max||(d.unit.isEmpty()&&code(v)<0))v=Double.NaN;
            if(i.type.equals("dualClimate")&&d.key.equals("fan")&&v>7&&v!=15)v=Double.NaN;
            if(i.type.equals("gearbox")&&((d.key.equals("gear")&&(v==10||v>=13))||(d.key.equals("mode")&&(v==1||v==3))))v=Double.NaN;
            if(i.type.equals("cruiseControl")&&d.key.equals("state")&&v==5)v=Double.NaN;
            p.put(d.key,v);if(DashboardLayout.finite(v))p.available=true;
        }
        switch(i.type){
            case "openings":for(Input d:defs)p.binary(d.key,"Fermé","Ouvert");break;
            case "exteriorLights":for(Input d:defs)p.binary(d.key,"Éteint","Allumé");break;
            case "dualClimate":
                climate(p,"left");climate(p,"right");double fan=p.value("fan");p.put("fanLevel",fan==15?0:fan+1);p.put("compressorOn",1-p.value("compressor"));p.binary("compressor","Marche","Arrêt");
                p.binary("auto","Manuel","Automatique");p.binary("dual","Mono","Dual");p.binary("recirc","Air extérieur / partiel","Recyclage");p.binary("visibility","Inactif","Actif");p.binary("rearHeated","Inactif","Actif");
                for(String key:new String[]{"leftDistribution","rightDistribution"})p.choice(key,"Confort auto","Visibilité auto","Pieds","Aération","Dégivrage","Pieds + aération","Pieds + désembuage","Aération + dégivrage","Pieds + aération + désembuage");break;
            case "cruiseControl":p.choice("function","Désactivé","Régulateur","Limiteur","ACC");p.choice("state","Veille","Actif sans dépassement","Limitation en cours","Dépassement sans reprise pédale","Dépassement à la reprise pédale","—","Non activable","Défaut");p.text("unit",DashboardLayout.finite(p.value("speed"))?"km/h":"—");break;
            case "tyres":p.binary("alert","Sans alerte au démarrage","Pression basse au démarrage");break;
            case "maintenance":
                p.put("signedDistance",signed(p.value("distance"),p.value("distanceSign")));p.put("signedDays",signed(p.value("days"),p.value("daysSign")));p.binary("kind","Kilométrique","Temporelle");p.choice("icon","Éteint","Fixe","Clignotant");
                if(p.value("distanceSign")==1||p.value("daysSign")==1)p.text("status","Échéance dépassée");else if(p.value("distanceSign")==0&&p.value("daysSign")==0)p.text("status","Échéance à venir");else p.text("status","—");break;
            case "fuelRange":p.binary("reserve","Sans alerte réserve","Réserve");break;
            case "seatbelts":for(Input d:defs)p.binary(d.key,d.key.endsWith("Blink")?"Fixe":"Sans alerte",d.key.endsWith("Blink")?"Clignotant":"Non bouclée");break;
            case "gearbox":p.choice("gear","P","R","N","D","6e","5e","4e","3e","2e","1re","—","Aucun rapport","7e");p.choice("mode","Automatique","—","Auto + Sport","—","Séquentiel","Séquentiel + Sport","Auto + Neige");p.choice("kind","Automatique","Manuelle","Manuelle pilotée","DCT");p.binary("blink","Fixe","Clignotant");break;
            case "acDiagnostics":p.put("compressorOn",p.value("compressor"));p.binary("compressor","Non enclenché","Enclenché");p.binary("rearHeated","Inactif","Actif");break;
            default:break;
        }
        return p;
    }
    private static double signed(double magnitude,double sign){return sign==0?magnitude:sign==1?-magnitude:Double.NaN;}
    private static final double[] OFFSETS={-7,-6,-5,-4,-3,-2.5,-2,-1.5,-1,-.5,0,.5,1,1.5,2,2.5,3,4,5,6,7};
    private static void climate(Panel p,String side){
        p.put(side+"Temp",Double.NaN);p.text(side,"—");double lo=p.value(side+"Min"),hi=p.value(side+"Max");
        if(!DashboardLayout.finite(lo)||!DashboardLayout.finite(hi)||(lo==1&&hi==1))return;
        if(lo==1){p.text(side,"LO");return;}if(hi==1){p.text(side,"HI");return;}
        int c=code(p.value(side+"Code"));if(c==0){p.text(side,"Local");return;}if(c==22){p.text(side,"HI");return;}
        double center=p.value("center");if(c<1||c>21||!DashboardLayout.finite(center))return;
        double temperature=18+center+OFFSETS[c-1];p.put(side+"Temp",temperature);p.text(side,DashboardLayout.format(temperature,1).replaceAll(",0$",""));
    }
    private C4Widgets(){}
}
