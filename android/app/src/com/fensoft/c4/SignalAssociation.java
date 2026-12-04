package com.fensoft.c4;
import java.math.BigDecimal;
import java.math.RoundingMode;

final class SignalAssociation {
    static final String SET_PARKING_VISIBLE="SET Parking affichage";
    static boolean booleanValue(String value){return DecodedValueFilter.number(value).signum()!=0;}
    static final class ParkingZeroDelay {
        private long zeroSince=-1;
        boolean hidden(boolean requested,boolean allZero,long elapsed){
            if(!requested||!allZero){zeroSince=-1;return false;}
            if(zeroSince<0)zeroSince=elapsed;
            return elapsed-zeroSince>=1000;
        }
    }
    static final String SET_VOLUME="SET Volume",SET_BRIGHTNESS="SET Luminosité";
    static final String PARKING_SHOW="Parking · afficher",PARKING_HIDE="Parking · cacher";
    private static final String[] PARKING_ACTIONS={"SET Parking avant gauche","SET Parking avant centre","SET Parking avant droite","SET Parking arrière gauche","SET Parking arrière centre","SET Parking arrière droite"};
    private static final String[] PARKING_SENSORS={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    final String action;final DecodedValueFilter filter;final boolean legacy;
    SignalAssociation(String action,DecodedValueFilter filter){this(action,filter,false);}
    private SignalAssociation(String action,DecodedValueFilter filter,boolean legacy){if(action==null||action.contains("|")||action.length()>128)throw new IllegalArgumentException("Cible invalide");this.action=action;this.filter=filter;this.legacy=legacy;}
    static SignalAssociation parse(String stored){
        if(stored==null)stored="Aucune action";
        try{if(!stored.startsWith("@assoc1|"))return new SignalAssociation(stored,new DecodedValueFilter("any","",""),true);String[] fields=stored.split("\\|",-1);if(fields.length!=5)throw new IllegalArgumentException();return new SignalAssociation(fields[1],new DecodedValueFilter(fields[2],fields[3],fields[4]));}
        catch(IllegalArgumentException e){return new SignalAssociation("Aucune action",new DecodedValueFilter("any","",""));}
    }
    String encode(){return "@assoc1|"+action+"|"+filter.operator+"|"+filter.first+"|"+filter.second;}
    boolean accepts(String decoded,boolean sameRaw){return legacy?sameRaw:filter.matches(decoded);}
    static boolean isSet(String action){return VehicleMeasurements.index(action)>=0||SET_PARKING_VISIBLE.equals(action)||SET_VOLUME.equals(action)||SET_BRIGHTNESS.equals(action)||parkingSensor(action)!=null;}
    static String parkingSensor(String action){for(int i=0;i<PARKING_ACTIONS.length;i++)if(PARKING_ACTIONS[i].equals(action))return PARKING_SENSORS[i];return null;}
    static int distance(String decoded){BigDecimal value=DecodedValueFilter.number(decoded);if(value.compareTo(BigDecimal.valueOf(-1))<0)return -1;if(value.compareTo(BigDecimal.valueOf(500))>0)return 500;return value.setScale(0,RoundingMode.HALF_UP).intValue();}
    static boolean parkingShown(String mode,boolean reverse,boolean demo){return "hide".equals(mode)?false:"show".equals(mode)||reverse||demo;}
    static boolean sameSignal(String stored,String decoded){int separator=decoded.lastIndexOf(" · ");if(!decoded.startsWith("SIGNAL · ")||separator<0)return false;String base=decoded.substring(0,separator);return stored.equals(base)||stored.startsWith(base+" · ");}
    static String rawSample(String[] parts){return parts.length==5&&parts[4].matches("[0-9a-fA-F]{1,16}")?parts[4]:null;}
    static String setHelp(String action){if(VehicleMeasurements.index(action)>=0)return VehicleMeasurements.help(action);if(SET_PARKING_VISIBLE.equals(action))return "Booléen : faux (0) = radar masqué ; vrai (1) = radar affiché. Six distances à zéro masquent le popup après une seconde.";if(SET_VOLUME.equals(action))return "Mémorise et affiche la valeur décodée en %. Aucun réglage audio Android ou MCU : l’ampli de la voiture gère le son.";return parkingSensor(action)!=null?"Distance décodée en cm, arrondie et limitée à −1…500. −1 = indisponible. Pas de conversion d’unité implicite.":"Chaque valeur admise est envoyée directement en %. Arrondie puis limitée à 0–100, sans mise à l’échelle.";}
    static int percentage(String decoded){BigDecimal value=DecodedValueFilter.number(decoded);if(value.signum()<0)return 0;if(value.compareTo(BigDecimal.valueOf(100))>0)return 100;return value.setScale(0,RoundingMode.HALF_UP).intValue();}
}
