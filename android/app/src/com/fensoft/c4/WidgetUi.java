package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.widget.*;
import java.util.Locale;

/** Independent style chooser and Canvas widgets, sharing only colors with the selected theme. */
final class WidgetUi {
    static DashboardWidgets.Style current(Context c){return DashboardWidgets.find(ThemeUi.preferences(c).getString(DashboardWidgets.PREFERENCE,null));}
    static void choose(Activity a,Runnable refresh){
        DashboardThemes.Palette t=ThemeUi.current(a);DashboardWidgets.Style selected=current(a);
        ScrollView scroll=new ScrollView(a);LinearLayout grid=new LinearLayout(a);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(12,8,12,8);scroll.addView(grid);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Choisir les widgets")).setView(scroll).setNegativeButton(I18n.t("Fermer"),null).create();
        int columns=a.getResources().getConfiguration().orientation==2?3:2;
        for(int i=0;i<DashboardWidgets.ALL.length;i+=columns){
            LinearLayout row=new LinearLayout(a);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int j=0;j<columns;j++){
                if(i+j>=DashboardWidgets.ALL.length){row.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));continue;}
                DashboardWidgets.Style style=DashboardWidgets.ALL[i+j];
                LinearLayout tile=new LinearLayout(a);tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(6,6,6,6);
                android.graphics.drawable.GradientDrawable edge=new android.graphics.drawable.GradientDrawable();edge.setColor(t.surface);edge.setCornerRadius(SettingsUi.dp(a,10));edge.setStroke(SettingsUi.dp(a,style==selected?3:1),style==selected?t.accent:t.muted);tile.setBackground(edge);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(5,5,5,5);row.addView(tile,lp);
                View preview=new View(a){final Paint p=new Paint(3);protected void onDraw(Canvas c){drawPreview(c,p,t,style,getWidth(),getHeight());}};tile.addView(preview,new LinearLayout.LayoutParams(-1,SettingsUi.dp(a,150)));
                TextView name=new TextView(a);name.setText((style==selected?"✓ ":"")+I18n.t(style.name));name.setTextColor(t.text);name.setTextSize(17);name.setPadding(8,6,8,4);tile.addView(name);
                TextView description=new TextView(a);description.setText(I18n.t(style.description));description.setTextColor(t.muted);description.setTextSize(13);description.setPadding(8,0,8,8);tile.addView(description);
                tile.setContentDescription(I18n.t("Widgets : ")+I18n.t(style.name));tile.setSelected(style==selected);tile.setFocusable(true);
                tile.setOnClickListener(v->{ThemeUi.preferences(a).edit().putString(DashboardWidgets.PREFERENCE,style.id).apply();dialog.dismiss();refresh.run();});
            }
        }
        dialog.show();dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-24,SettingsUi.dp(a,1000)),-2);
    }
    static void drawPreview(Canvas c,Paint p,DashboardThemes.Palette t,DashboardWidgets.Style style,float w,float h){
        if(style==DashboardWidgets.HISTORY){ThemeUi.drawPreview(c,p,t,w,h);return;}
        p.setColor(t.surface);p.setStyle(Paint.Style.FILL);c.drawRoundRect(w*.04f,h*.04f,w*.96f,h*.96f,t.radius,t.radius,p);
        draw(c,p,t,style,w,h,I18n.t("VITESSE"),"km/h",86,0);
    }
    private static void centered(Canvas c,Paint p,String value,float x,float y,float size,float maxWidth,int color){
        p.setColor(color);p.setTextSize(size);float measured=p.measureText(value);if(measured>maxWidth&&measured>0)p.setTextSize(size*maxWidth/measured);c.drawText(value,x-p.measureText(value)/2,y,p);
    }
    static void draw(Canvas c,Paint p,DashboardThemes.Palette t,DashboardWidgets.Style style,float w,float h,String title,String unit,double value,int metric){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",0));float s=Math.min(w,h);
        centered(c,p,title,w/2,h*.13f,s*.095f,w*.88f,t.muted);
        double min=DashboardWidgets.minimum(metric,value),max=DashboardWidgets.maximum(metric,value),fraction=DashboardWidgets.fraction(value,min,max);boolean known=!Double.isNaN(fraction);
        boolean round=style==DashboardWidgets.DIAL||style==DashboardWidgets.ARC;
        if(round){
            float cx=w/2,cy=h*.47f,r=s*.28f;RectF oval=new RectF(cx-r,cy-r,cx+r,cy+r);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.035f);p.setColor(t.raised);c.drawArc(oval,145,250,false,p);
            if(known){p.setColor(t.accent);c.drawArc(oval,145,(float)(250*fraction),false,p);}
            p.setStrokeWidth(Math.max(1,s*.007f));p.setColor(t.muted);
            for(int i=0;i<=10;i++){double angle=Math.toRadians(145+i*25);c.drawLine(cx+(float)Math.cos(angle)*r*.83f,cy+(float)Math.sin(angle)*r*.83f,cx+(float)Math.cos(angle)*r*.95f,cy+(float)Math.sin(angle)*r*.95f,p);}
            if(style==DashboardWidgets.DIAL&&known){double angle=Math.toRadians(145+250*fraction);p.setColor(t.accent);p.setStrokeWidth(s*.018f);c.drawLine(cx,cy,cx+(float)Math.cos(angle)*r*.75f,cy+(float)Math.sin(angle)*r*.75f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(cx,cy,s*.024f,p);}
            p.setStyle(Paint.Style.FILL);centered(c,p,String.format(Locale.ROOT,"%.0f",min),w*.16f,h*.76f,s*.06f,w*.24f,t.muted);centered(c,p,String.format(Locale.ROOT,"%.0f",max),w*.84f,h*.76f,s*.06f,w*.24f,t.muted);
        }else if(style==DashboardWidgets.SEGMENTS){
            int count=24;float left=w*.09f,gap=w*.008f,cell=(w*.82f-gap*(count-1))/count;
            for(int i=0;i<count;i++){p.setColor(known&&fraction*count>i?t.accent:t.raised);float height=h*(.09f+.15f*i/count);c.drawRect(left+i*(cell+gap),h*.66f-height,left+i*(cell+gap)+cell,h*.66f,p);}
        }else{
            p.setColor(t.raised);c.drawRoundRect(w*.09f,h*.60f,w*.91f,h*.64f,s*.015f,s*.015f,p);
            if(known&&fraction>0){p.setColor(t.accent);c.drawRoundRect(w*.09f,h*.60f,w*.09f+w*.82f*(float)fraction,h*.64f,s*.015f,s*.015f,p);}
        }
        centered(c,p,DashboardWidgets.format(value,metric),w/2,h*(round?.83f:.43f),s*(round?.18f:.28f),w*.84f,t.text);
        centered(c,p,unit,w/2,h*(round?.95f:.85f),s*.085f,w*.8f,t.muted);p.setTypeface(Typeface.DEFAULT);
    }
    private WidgetUi(){}
}
