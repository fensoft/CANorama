package com.fensoft.c4;

import java.util.*;

/** Isolated visual examples. Never changes an Item or supplies operational CAN/control values. */
final class DashboardExamples {
    static final String[] SENSORS={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    static final class Sample {
        final double value;final String unit;final double[] history;
        final Map<String,Object> state=new HashMap<>();
        final Map<DashboardLayout.Source,Double> sources=new IdentityHashMap<>();
        Sample(double value,String unit,double[] history){this.value=value;this.unit=unit;this.history=history;}
    }
    static Sample create(DashboardLayout.Item item,long now){
        double low=DashboardLayout.finite(item.min)?item.min:0,high=DashboardLayout.finite(item.max)&&item.max>low?item.max:low+100;
        double value=low+(high-low)*.647;String unit=DashboardLayout.type(item.type).unit;
        switch(item.type){
            case "speed":value=86;break;case "rpm":value=2350;break;case "temp":value=88.5;break;
            case "fuel":value=6.7;break;case "averageFuel":value=6.2;break;case "climate":value=21.5;break;
            case "volume":value=42;break;case "brightness":value=68;break;case "distance":value=37.4;break;
            case "litres":value=2.6;break;case "tripAverage":value=6.9;break;
        }
        if(item.renderer.equals("led")||item.renderer.equals("connection")||item.renderer.equals("radar"))value=1;
        if(item.renderer.equals("condition"))value=Math.max(high*.95,item.threshold+Math.max(1,Math.abs(item.threshold)*.05));
        double[] shape={.35,.41,.38,.48,.56,.52,.65,.71,.64,.76,.69,.73,.647};double[] history=new double[shape.length];
        for(int n=0;n<history.length;n++)history[n]=low+(high-low)*shape[n];
        if(item.renderer.equals("history")||item.renderer.equals("minmax"))value=history[history.length-1];
        if(unit.isEmpty()&&!Arrays.asList("clock","date","duration","shortcut","connection","radar","led","condition","vehicle_panel").contains(item.renderer))unit="%";
        Sample sample=new Sample(value,unit,history);sample.sources.put(item.source,value);
        sample.state.put("tripStarted",Math.max(1,now-3723000));sample.state.put("reverse",true);sample.state.put("parkingVisible",true);sample.state.put("brightnessApplied",true);
        double[] levels={1,2,1,3,6,4};for(int n=0;n<SENSORS.length;n++){sample.state.put(SENSORS[n],levels[n]);sample.state.put(SENSORS[n]+"MaxBars",7);}
        for(Map.Entry<String,DashboardLayout.Source> input:item.inputs.entrySet()){
            DashboardLayout.Source source=input.getValue();double reading=input.getKey().equals("trigger")?value:1;
            for(int n=0;n<SENSORS.length;n++)if(SENSORS[n].equals(input.getKey()))reading=source.min+(source.max-source.min)*levels[n]/7;
            sample.sources.put(source,reading);
        }
        if(C4Widgets.isPanel(item.type))for(Map.Entry<String,DashboardLayout.Source> input:item.inputs.entrySet())sample.sources.put(input.getValue(),vehicle(item.type,input.getKey()));
        return sample;
    }
    private static double vehicle(String type,String key){
        switch(type){
            case "openings":return key.equals("frontLeft")||key.equals("rearRight")?1:0;
            case "exteriorLights":return Arrays.asList("sidelights","lowBeam","leftTurn").contains(key)?1:0;
            case "dualClimate":
                if(key.equals("center"))return 3;if(key.equals("leftCode"))return 11;if(key.equals("rightCode"))return 13;
                if(key.equals("fan"))return 3;if(key.equals("leftDistribution"))return 5;if(key.equals("rightDistribution"))return 3;
                return key.equals("auto")||key.equals("dual")||key.equals("rearHeated")?1:0;
            case "cruiseControl":return key.equals("speed")?110:key.equals("unit")?0:1;
            case "tyres":return key.equals("alert")?0:key.equals("rearLeft")?2.2:key.equals("rearRight")?2.1:2.3;
            case "maintenance":return key.equals("distance")?12000:key.equals("days")?180:key.equals("icon")?1:0;
            case "engineTemperatures":return key.equals("coolant")?88:94;
            case "fuelRange":return key.equals("level")?62:key.equals("range")?480:0;
            case "seatbelts":return key.equals("frontRight")||key.equals("frontRightBlink")?1:0;
            case "gearbox":return key.equals("gear")?7:key.equals("mode")?4:key.equals("kind")?2:0;
            case "ecuVoltage":return 14.2;
            case "acDiagnostics":return key.equals("pressure")?1200:key.equals("evaporator")?6.5:1;
            default:return Double.NaN;
        }
    }
    private DashboardExamples(){}
}
