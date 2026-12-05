package com.fensoft.c4;

/** Widget presentation is independent from theme palettes and wallpaper selection. */
final class DashboardWidgets {
    static final String PREFERENCE="dashboard_widgets";
    static final class Style {
        final String id,name,description;
        Style(String id,String name,String description){this.id=id;this.name=name;this.description=description;}
    }
    static final Style HISTORY=new Style("history","Courbes historiques","Valeur, barre et courbe sur cinq minutes");
    static final Style DIGITAL=new Style("digital","Grands chiffres","Lecture numérique épurée et barre de progression");
    static final Style DIAL=new Style("dial","Cadran à aiguille","Graduations circulaires et valeur numérique");
    static final Style ARC=new Style("arc","Arc","Jauge en arc et valeur numérique");
    static final Style SEGMENTS=new Style("segments","Segments","Barres graduées façon afficheur LED");
    static final Style[] ALL={HISTORY,DIGITAL,DIAL,ARC,SEGMENTS};
    static Style find(String id){for(Style style:ALL)if(style.id.equals(id))return style;return HISTORY;}
    static boolean known(double value){return !Double.isNaN(value)&&!Double.isInfinite(value);}
    static double minimum(int metric,double value){double nominal=metric==2?-40:0;return known(value)?Math.min(nominal,value):nominal;}
    static double maximum(int metric,double value){double nominal=metric==0?240:metric==1?8000:metric==2?130:20;return known(value)?Math.max(nominal,value):nominal;}
    static double fraction(double value,double min,double max){if(!known(value)||!known(min)||!known(max)||max<=min)return Double.NaN;return Math.max(0,Math.min(1,(value-min)/(max-min)));}
    static String format(double value,int metric){
        if(!known(value))return "—";
        java.math.BigDecimal number=java.math.BigDecimal.valueOf(value);
        if(metric==3)return number.setScale(1,java.math.RoundingMode.HALF_UP).toPlainString().replace('.',',');
        return number.round(new java.math.MathContext(metric==0?3:2,java.math.RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString().replace('.',',');
    }
    private DashboardWidgets(){}
}
