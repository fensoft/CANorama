package com.fensoft.c4;

import java.util.Map;

public final class VehicleMeasurementsTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        VehicleMeasurements readings=new VehicleMeasurements();
        check(readings.snapshot().isEmpty(),"no invented readings on startup");
        String[] actions={"SET Vitesse","SET Régime moteur","SET Température moteur","SET Consommation","SET Climatisation","SET Consommation moyenne","SET Contact","SET Marche arrière","SET Défaut moteur"};
        String[] keys={"speed","rpm","temp","fuel","climate","averageFuel","ignition","reverse","fault"};
        String[] decoded={"83.75","2345.5","-12.5","6.8","19.5","7.2","1","0","-1"};
        Object[] expected={83.75,2345.5,-12.5,6.8,19.5,7.2,true,false,true};
        for(int i=0;i<actions.length;i++){
            check(readings.apply(actions[i],decoded[i]),"recognized target");
            check(expected[i].equals(readings.snapshot().get(keys[i])),"physical value and units preserved for "+keys[i]);
        }
        check(readings.apply("SET Vitesse","0"),"stationary speed accepted");
        check(Double.valueOf(0).equals(readings.snapshot().get("speed")),"zero is available, not missing");
        Map<String,Object> before=readings.snapshot();
        check(!readings.apply("SET Volume","10"),"volume stays on its existing route");
        for(String invalid:new String[]{"NaN","Infinity","abc"}){
            try{readings.apply("SET Vitesse",invalid);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expectedError){}
        }
        check(before.equals(readings.snapshot()),"unrelated or invalid updates preserve all readings");
        check(readings.apply("SET Autonomie","365.5")&&Double.valueOf(365.5).equals(readings.snapshot().get("range")),"range is numeric kilometres, not a boolean");
        check(readings.apply("SET Niveau carburant","42.5")&&Double.valueOf(42.5).equals(readings.snapshot().get("fuelLevel")),"fuel level retains percentage");
        check(readings.apply("SET Température extérieure","-3.5")&&Double.valueOf(-3.5).equals(readings.snapshot().get("outsideTemp")),"outside temperature retains negative degrees");
        readings.clear();
        check(readings.snapshot().isEmpty(),"disconnect or DBC change invalidates all readings");
        readings.apply("SET Température moteur","25");
        check(readings.snapshot().size()==1&&!readings.snapshot().containsKey("speed"),"one new signal cannot make other gauges available");
        DbcCatalogue dbc=new DbcCatalogue("BO_ 416 MESURES: 2 ECU\n SG_ vitesse : 0|16@1+ (0.5,0) [0|300] \"km/h\" ECU\n");
        SignalAssociation speedRule=new SignalAssociation("SET Vitesse",new DecodedValueFilter("ge","100",""));
        for(String frame:new String[]{"0x1A0 · 2 · 00 01","0x1A0 · 2 · 14 00"}){
            for(DbcCatalogue.DecodedSignal signal:dbc.decode("Confort",frame)){
                if(speedRule.accepts(signal.exactValue,false))readings.apply(speedRule.action,signal.exactValue);
            }
        }
        check(Double.valueOf(128).equals(readings.snapshot().get("speed")),"DBC factor applied once, speed above 100 preserved, filtered sample ignored");
        check(!VehicleMeasurements.tripInterrupted(Boolean.FALSE,true),"normal ignition-off preserves trip completeness");
        check(!VehicleMeasurements.tripInterrupted(Boolean.FALSE,false),"ignition-off does not require ongoing measurements");
        check(!VehicleMeasurements.tripInterrupted(Boolean.TRUE,true),"known active measurements are complete");
        check(VehicleMeasurements.tripInterrupted(Boolean.TRUE,false),"missing active measurements make a trip incomplete");
        check(VehicleMeasurements.tripInterrupted(null,false)&&VehicleMeasurements.tripInterrupted(null,true),"unknown ignition is a data gap, not an explicit stop");
        System.out.println("Vehicle measurements: all checks passed");
    }
}
