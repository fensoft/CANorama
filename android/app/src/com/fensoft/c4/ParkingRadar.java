package com.fensoft.c4;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bar counts from associated DBC ranges, never distances or inferred cm zones. */
final class ParkingRadar {
    static final String[] SENSORS={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    static final int MAX_BARS=64;
    static final class Reading {
        final int bars,capacity;
        final String bus;
        Reading(String bus,int bars,int capacity){this.bus=bus;this.bars=bars;this.capacity=capacity;}
        String label(){return (bars<0?"—":Integer.toString(bars))+(capacity>0?"/"+capacity:"")+" barres";}
    }
    private static final Reading UNKNOWN=new Reading("*",-1,0);
    private final Map<String,Reading> readings=new LinkedHashMap<>();
    Reading reading(String sensor){Reading r=readings.get(sensor);return r==null?UNKNOWN:r;}
    Reading apply(String sensor,String bus,String decoded,double min,double max){
        boolean known=false;for(String key:SENSORS)known|=key.equals(sensor);
        if(!known)throw new IllegalArgumentException("Capteur radar inconnu");
        int capacity=0,bars=-1;
        try{
            if(Double.isNaN(min)||Double.isInfinite(min)||Double.isNaN(max)||Double.isInfinite(max))throw new IllegalArgumentException("Plage radar invalide");
            BigDecimal lower=BigDecimal.valueOf(min),upper=BigDecimal.valueOf(max);
            lower.toBigIntegerExact();upper.toBigIntegerExact();
            capacity=upper.subtract(lower).intValueExact();
            if(capacity<1||capacity>MAX_BARS)throw new IllegalArgumentException("Nombre de barres radar invalide");
            BigDecimal value=DecodedValueFilter.number(decoded);
            if(value.compareTo(lower)>=0&&value.compareTo(upper)<=0)bars=value.subtract(lower).intValueExact();
        }catch(ArithmeticException|IllegalArgumentException e){if(capacity<1||capacity>MAX_BARS)capacity=0;}
        Reading result=new Reading(bus,bars,capacity);readings.put(sensor,result);return result;
    }
    void clear(){readings.clear();}
    void clearBus(String bus){for(java.util.Iterator<Reading> it=readings.values().iterator();it.hasNext();){Reading r=it.next();if(bus.equals(r.bus)||"*".equals(r.bus))it.remove();}}
    Map<String,Object> snapshot(){
        Map<String,Object> result=new LinkedHashMap<>();
        for(String sensor:SENSORS){Reading r=reading(sensor);result.put(sensor,r.bars);result.put(sensor+"MaxBars",r.capacity);}
        return result;
    }
}
