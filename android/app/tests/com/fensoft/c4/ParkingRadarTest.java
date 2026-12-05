package com.fensoft.c4;

public final class ParkingRadarTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        ParkingRadar radar=new ParkingRadar();
        check(radar.reading("frontLeft").bars==-1,"unknown before any associated signal");
        radar.apply("frontLeft","Confort","3",0,7);
        check(radar.reading("frontLeft").bars==3&&radar.reading("frontLeft").capacity==7,"0..7 declares seven bars, not centimetres or three fixed zones");
        radar.apply("rearRight","Chargeur CD","2",0,3);
        check(radar.reading("rearRight").bars==2&&radar.reading("rearRight").capacity==3&&radar.reading("frontLeft").capacity==7,"each sensor keeps its own DBC limits");
        radar.apply("frontLeft","Confort","0",0,7);check(radar.reading("frontLeft").bars==0,"zero is empty, not the closest cm threshold");
        radar.apply("frontLeft","Confort","7",0,7);check(radar.reading("frontLeft").bars==7,"maximum fills every available bar");
        radar.apply("frontCenter","Confort","4",2,6);check(radar.reading("frontCenter").bars==2&&radar.reading("frontCenter").capacity==4,"nonzero minimum defines the empty baseline");
        for(String invalid:new String[]{"-1","8","2.5","NaN"}){radar.apply("frontLeft","Confort",invalid,0,7);check(radar.reading("frontLeft").bars==-1,"invalid or fractional bar count is unavailable: "+invalid);}
        for(double[] bounds:new double[][]{{0,0},{7,0},{0,Double.NaN},{0,Double.POSITIVE_INFINITY},{0,3.5}}){radar.apply("frontLeft","Confort","2",bounds[0],bounds[1]);check(radar.reading("frontLeft").bars==-1,"invalid bounds never invent a fallback scale");}
        radar.apply("frontLeft","Confort","64",0,64);check(radar.reading("frontLeft").bars==64&&radar.reading("frontLeft").capacity==64,"largest drawable scale remains exact");
        radar.apply("frontLeft","Confort","1",0,65);check(radar.reading("frontLeft").bars==-1&&radar.reading("frontLeft").capacity==0,"unusable visual scale is explicitly unavailable");
        radar.apply("frontLeft","Confort","5",0,7);radar.apply("frontRight","*","1",0,3);
        check(radar.snapshot().get("frontLeft").equals(5)&&radar.snapshot().get("frontLeftMaxBars").equals(7),"snapshot exposes bar count and capacity");
        radar.clearBus("Confort");check(radar.reading("frontLeft").bars==-1&&radar.reading("rearRight").bars==2&&radar.reading("frontRight").bars==-1,"bus disconnect clears its sensors and mixed-bus functions only");
        radar.clear();check(radar.reading("rearRight").bars==-1&&radar.snapshot().get("rearRight").equals(-1),"DBC change invalidates both values and old scales");
        check(SignalAssociation.setHelp("SET Parking avant gauche").contains("barres")&&!SignalAssociation.setHelp("SET Parking avant gauche").contains("cm"),"association help uses bars");
        System.out.println("Parking radar: per-sensor DBC scales, bar counts, invalid values and resets passed");
    }
}
