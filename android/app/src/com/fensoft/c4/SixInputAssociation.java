package com.fensoft.c4;
import java.util.*;

/** Conditional SET using latest decoded physical values, never invented zeros. */
final class SixInputAssociation {
    static final class Input {
        final String bus,signal;
        Input(String bus,String signal){if(!("Confort".equals(bus)||"Chargeur CD".equals(bus))||signal==null||!signal.matches("\\d+:\\w+"))throw new IllegalArgumentException("Entrée DBC invalide");this.bus=bus;this.signal=signal;}
        String cacheKey(){return bus+";"+signal;}
    }
    final String dbc,zeroOutput,otherOutput,action;
    final List<Input> inputs;
    SixInputAssociation(String dbc,List<Input> inputs,String zero,String other,String action){
        if(dbc==null||!dbc.matches("[0-9a-f]{64}")||inputs==null||inputs.isEmpty()||!SignalAssociation.isSet(action))throw new IllegalArgumentException("Choisissez au moins un signal et une cible SET");
        Set<String> seen=new HashSet<>();for(Input input:inputs)if(input==null||!seen.add(input.cacheKey()))throw new IllegalArgumentException("Les entrées doivent être distinctes");
        this.dbc=dbc;this.inputs=Collections.unmodifiableList(new ArrayList<>(inputs));this.zeroOutput=DecodedValueFilter.number(zero).stripTrailingZeros().toPlainString();this.otherOutput=DecodedValueFilter.number(other).stripTrailingZeros().toPlainString();this.action=action;
    }
    String evaluate(Map<String,String> values){boolean allZero=true;for(Input input:inputs){String value=values.get(input.cacheKey());if(value==null)return null;try{if(DecodedValueFilter.number(value).signum()!=0)allZero=false;}catch(IllegalArgumentException e){return null;}}return allZero?zeroOutput:otherOutput;}
    boolean touches(Set<String> updated){for(Input input:inputs)if(updated.contains(input.cacheKey()))return true;return false;}
    String encode(){StringBuilder out=new StringBuilder("@six1|").append(dbc).append('|').append(action).append('|').append(zeroOutput).append('|').append(otherOutput);for(Input input:inputs)out.append('|').append(input.cacheKey());return out.toString();}
    static SixInputAssociation parse(String stored){if(stored==null||!stored.startsWith("@six1|"))return null;try{String[] fields=stored.split("\\|",-1);if(fields.length<6)return null;List<Input> inputs=new ArrayList<>();for(int i=5;i<fields.length;i++){String[] source=fields[i].split(";",-1);if(source.length!=2)return null;inputs.add(new Input(source[0],source[1]));}return new SixInputAssociation(fields[1],inputs,fields[3],fields[4],fields[2]);}catch(IllegalArgumentException e){return null;}}
}
