package com.fensoft.c4;

import java.util.HashSet;

public final class DashboardWidgetsTest {
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args){
        check(DashboardWidgets.ALL.length==5,"Five widget styles");HashSet<String> ids=new HashSet<>();
        for(DashboardWidgets.Style style:DashboardWidgets.ALL){check(ids.add(style.id),"Unique ID");check(DashboardWidgets.find(style.id)==style,"Stable lookup");}
        check(DashboardWidgets.find(null)==DashboardWidgets.HISTORY,"Default preserves existing charts");
        check(DashboardWidgets.find("obsolete")==DashboardWidgets.HISTORY,"Unknown preference fallback");
        check(!DashboardWidgets.PREFERENCE.equals(DashboardThemes.PREFERENCE),"Independent preference keys");
        check(Double.isNaN(DashboardWidgets.fraction(Double.NaN,0,100)),"Unknown stays unknown");
        check(Double.isNaN(DashboardWidgets.fraction(Double.POSITIVE_INFINITY,0,100)),"Infinity stays unavailable");
        check(DashboardWidgets.fraction(-20,-40,130)>0,"Negative temperature has a valid position");
        check(DashboardWidgets.fraction(-50,-40,130)==0,"Underflow clamps");check(DashboardWidgets.fraction(200,-40,130)==1,"Overflow clamps");
        for(int metric=0;metric<4;metric++){
            double min=DashboardWidgets.minimum(metric,-65),max=DashboardWidgets.maximum(metric,15000);
            check(min<=-65&&max>=15000&&max>min,"Extreme signal remains within scale");
            check(DashboardWidgets.maximum(metric,Double.NaN)>DashboardWidgets.minimum(metric,Double.NaN),"Unknown has nominal scale");
        }
        check("—".equals(DashboardWidgets.format(Double.NaN,0)),"Unknown not zero");
        check("—".equals(DashboardWidgets.format(Double.NEGATIVE_INFINITY,1)),"Infinity not a reading");
        check("86,4".equals(DashboardWidgets.format(86.4,0)),"Speed precision preserved");
        check("0,7".equals(DashboardWidgets.format(.65,3)),"Consumption precision preserved");
        System.out.println("PASS five independent widgets, fallback, negative/extreme scales and unknown values");
    }
}
