package com.fensoft.c4;

/** Each floating instance owns its monotonic trigger state. */
final class OverlayRule {
    private double previous=Double.NaN;private long until;
    boolean visible(DashboardLayout.Item i,double value,boolean reverse,long now){
        if(!i.enabled){previous=Double.NaN;until=0;return false;}
        if("reverse".equals(i.trigger))return reverse;
        if("always".equals(i.trigger))return true;
        if(!DashboardLayout.finite(value)){previous=Double.NaN;until=0;return false;}
        if("change".equals(i.trigger)){
            if(DashboardLayout.finite(previous)&&Double.compare(previous,value)!=0)until=now+Math.max(1,i.seconds)*1000L;
            previous=value;return now<until;
        }
        if("above".equals(i.trigger))return value>i.threshold;
        if("below".equals(i.trigger))return value<i.threshold;
        return value!=0;
    }
}
