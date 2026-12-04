package com.fensoft.c4;
import java.util.*;
public final class SixInputAssociationTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        String dbc=String.join("",Collections.nCopies(64,"a"));
        List<SixInputAssociation.Input> inputs=new ArrayList<>();for(int i=0;i<6;i++)inputs.add(new SixInputAssociation.Input(i<3?"Confort":"Chargeur CD",(100+i)+":signal"+i));
        SixInputAssociation rule=new SixInputAssociation(dbc,inputs,"12","34",SignalAssociation.SET_VOLUME);
        Map<String,String> values=new HashMap<>();check(rule.evaluate(values)==null,"no output without data");
        for(int i=0;i<5;i++)values.put(inputs.get(i).cacheKey(),"0");check(rule.evaluate(values)==null,"wait for all six values");
        values.put(inputs.get(5).cacheKey(),"0.000");check(rule.evaluate(values).equals("12"),"six physical zero values -> X");
        values.put(inputs.get(2).cacheKey(),"-0.1");check(rule.evaluate(values).equals("34"),"any nonzero -> Y");
        values.put(inputs.get(2).cacheKey(),"-0");check(rule.evaluate(values).equals("12"),"signed zero -> X");
        values.put(inputs.get(2).cacheKey(),"18446744073709551615");check(rule.evaluate(values).equals("34"),"64-bit nonzero");
        values.put(inputs.get(2).cacheKey(),"bad");check(rule.evaluate(values)==null,"invalid value does not command output");
        values.put(inputs.get(2).cacheKey(),"0");
        SixInputAssociation loaded=SixInputAssociation.parse(rule.encode());check(loaded!=null&&loaded.inputs.size()==6&&loaded.evaluate(values).equals("12"),"persistence roundtrip");
        check(SixInputAssociation.parse("@six1|broken")==null,"malformed saved function rejected");
        for(int count:new int[]{1,2,5,6,9}){List<SixInputAssociation.Input> many=new ArrayList<>();Map<String,String> zeros=new HashMap<>();for(int i=0;i<count;i++){SixInputAssociation.Input input=new SixInputAssociation.Input("Confort",(200+i)+":input");many.add(input);zeros.put(input.cacheKey(),"0");}SixInputAssociation variable=new SixInputAssociation(dbc,many,"0","1",SignalAssociation.SET_VOLUME);check(SixInputAssociation.parse(variable.encode()).inputs.size()==count&&variable.evaluate(zeros).equals("0"),"variable input count roundtrip");}
        boolean failed=false;try{new SixInputAssociation(dbc,Collections.emptyList(),"1","0",SignalAssociation.SET_VOLUME);}catch(IllegalArgumentException e){failed=true;}check(failed,"at least one required");
        SixInputAssociation bool=new SixInputAssociation(dbc,inputs,"0","1",SignalAssociation.SET_PARKING_VISIBLE);check(bool.evaluate(values).equals("0")&&!SignalAssociation.booleanValue("0")&&SignalAssociation.booleanValue("1"),"boolean output false/true");
        List<SixInputAssociation.Input> duplicates=new ArrayList<>(inputs);duplicates.set(5,inputs.get(0));failed=false;try{new SixInputAssociation(dbc,duplicates,"1","0",SignalAssociation.SET_VOLUME);}catch(IllegalArgumentException e){failed=true;}check(failed,"duplicate input rejected");
        failed=false;try{new SixInputAssociation(dbc,inputs,"1","0","Volume +");}catch(IllegalArgumentException e){failed=true;}check(failed,"only SET targets");
        System.out.println("Six-input zero/X/Y functions: all checks passed");
    }
}
