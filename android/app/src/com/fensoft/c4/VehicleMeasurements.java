package com.fensoft.c4;

import java.util.LinkedHashMap;
import java.util.Map;

/** Live vehicle values supplied only by configured decoded-signal associations. */
final class VehicleMeasurements {
    static final String[] ACTIONS={"SET Vitesse","SET Régime moteur","SET Température moteur","SET Consommation","SET Climatisation","SET Consommation moyenne","SET Contact","SET Marche arrière","SET Défaut moteur","SET Autonomie","SET Niveau carburant","SET Température extérieure"};
    static final String[] LABELS={"SET Vitesse (km/h)","SET Régime moteur (tr/min)","SET Température moteur (°C)","SET Consommation (L/100 km)","SET Climatisation (°C)","SET Consommation moyenne (L/100 km)","SET Contact (booléen)","SET Marche arrière (booléen)","SET Défaut moteur (booléen)","SET Autonomie (km)","SET Niveau carburant (%)","SET Température extérieure (°C)"};
    static final String[] KEYS={"speed","rpm","temp","fuel","climate","averageFuel","ignition","reverse","fault","range","fuelLevel","outsideTemp"};
    private static final String[] UNITS={"km/h","tr/min","°C","L/100 km","°C","L/100 km","","","","km","%","°C"};
    private final Map<String,Object> values=new LinkedHashMap<>();
    static int index(String action){for(int i=0;i<ACTIONS.length;i++)if(ACTIONS[i].equals(action))return i;return -1;}
    static String help(String action){int i=index(action);if(i<0)return "Mesure inconnue";return UNITS[i].isEmpty()?"Booléen : 0 = faux ; toute valeur non nulle = vrai.":"Valeur physique décodée en "+UNITS[i]+", sans conversion d’unité ni mise à l’échelle. Indisponible avant réception du signal associé.";}
    boolean apply(String action,String decoded){
        int i=index(action);if(i<0)return false;
        java.math.BigDecimal number=DecodedValueFilter.number(decoded);
        if(UNITS[i].isEmpty())values.put(KEYS[i],number.signum()!=0);
        else {double value=number.doubleValue();if(Double.isNaN(value)||Double.isInfinite(value))throw new IllegalArgumentException("Valeur physique hors limites");values.put(KEYS[i],value);}
        return true;
    }
    void clear(){values.clear();}
    void remove(String key){values.remove(key);}
    static boolean tripInterrupted(Boolean ignition,boolean hasReadings){return ignition==null||(ignition&&!hasReadings);}
    Map<String,Object> snapshot(){return new LinkedHashMap<>(values);}
    static String[] append(String[] base,String[] extra){String[] result=java.util.Arrays.copyOf(base,base.length+extra.length);System.arraycopy(extra,0,result,base.length,extra.length);return result;}
}
