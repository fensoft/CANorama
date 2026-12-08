package com.fensoft.c4;

import java.util.HashSet;

public final class DashboardThemesTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static double channel(int c){double s=c/255.0;return s<=0.04045?s/12.92:Math.pow((s+0.055)/1.055,2.4);}
    private static double luminance(int c){return .2126*channel((c>>16)&255)+.7152*channel((c>>8)&255)+.0722*channel(c&255);}
    private static double contrast(int a,int b){double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    public static void main(String[] args){
        check(DashboardThemes.ALL.length==28,"Twenty existing plus eight approved RT3 themes");
        HashSet<String> ids=new HashSet<>();
        for(DashboardThemes.Palette t:DashboardThemes.ALL){
            check(ids.add(t.id),"Duplicate ID: "+t.id);
            check(DashboardThemes.find(t.id)==t,"Stable lookup: "+t.id);
            for(int surface:new int[]{t.surface,t.raised}){
                check(contrast(t.text,surface)>=4.5,"Text contrast: "+t.id);
                check(contrast(t.muted,surface)>=4.5,"Secondary text contrast: "+t.id);
                check(contrast(t.accent,surface)>=3,"Instrument contrast: "+t.id);
            }
        }
        check(DashboardThemes.find(null)==DashboardThemes.LEGACY,"Absent preference preserves old style");
        check(DashboardThemes.find("deleted-theme")==DashboardThemes.LEGACY,"Unknown preference fallback");
        check(Double.isNaN(DashboardThemes.fraction(Double.NaN,100)),"Unknown stays unknown");
        check(DashboardThemes.fraction(-10,100)==0,"Negative clamps");
        check(DashboardThemes.fraction(150,100)==1,"Overflow clamps");
        check(DashboardThemes.fraction(50,100)==.5,"Scale");
        System.out.println("PASS twenty-eight themes, stable IDs, fallback, contrast and gauge scaling");
    }
}
