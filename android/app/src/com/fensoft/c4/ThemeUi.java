package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.*;


/** Native theme rendering and previews. No bitmap assets or global mutable palette. */
final class ThemeUi {
    // Keep the stored key for compatibility; the overlay runtime needs no vehicle controller.
    static boolean dark(Context c){return c.getSharedPreferences("rt3_cockpit",Context.MODE_PRIVATE).getBoolean("dark",false);}
    static SharedPreferences preferences(Context c){return c.getSharedPreferences("MainActivity",Context.MODE_PRIVATE);}
    static DashboardThemes.Palette current(Context c){return DashboardThemes.find(preferences(c).getString(DashboardThemes.PREFERENCE,null));}
    static int alpha(int color,int alpha){return (color&0xffffff)|(alpha<<24);}
    static void styleInput(EditText input){DashboardThemes.Palette t=current(input.getContext());input.setTextColor(t.text);input.setHintTextColor(t.muted);input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(t.accent));}
    static Drawable background(Context c,int wallpaper){
        DashboardThemes.Palette t=current(c);
        return t==DashboardThemes.LEGACY||preferences(c).getBoolean(DashboardThemes.WALLPAPER_OVERRIDE,false)?DashboardBackgrounds.drawable(c,wallpaper):new Backdrop(t);
    }
    static void select(Activity a,String id,Runnable refresh){
        preferences(a).edit().putString(DashboardThemes.PREFERENCE,id).putBoolean(DashboardThemes.WALLPAPER_OVERRIDE,false).apply();refresh.run();
    }
    static void choose(Activity a,Runnable refresh){
        DashboardThemes.Palette selected=current(a);
        ScrollView scroll=new ScrollView(a);LinearLayout grid=new LinearLayout(a);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(12,8,12,8);scroll.addView(grid);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(I18n.t("Les ")+DashboardThemes.ALL.length+I18n.t(" thèmes CANorama")).setView(scroll).setNegativeButton(I18n.t("Fermer"),null)
            .setNeutralButton(I18n.t("Style d’origine"),(d,w)->select(a,"legacy",refresh)).create();
        int columns=a.getResources().getConfiguration().orientation==2?3:2;
        for(int i=0;i<DashboardThemes.ALL.length;i+=columns){
            LinearLayout row=new LinearLayout(a);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));
            for(int j=0;j<columns;j++){
                if(i+j>=DashboardThemes.ALL.length){row.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));continue;}
                DashboardThemes.Palette t=DashboardThemes.ALL[i+j];
                LinearLayout tile=new LinearLayout(a);tile.setOrientation(LinearLayout.VERTICAL);tile.setPadding(6,6,6,6);
                android.graphics.drawable.GradientDrawable edge=new android.graphics.drawable.GradientDrawable();edge.setColor(t.surface);edge.setCornerRadius(10);edge.setStroke(SettingsUi.dp(a,t==selected?3:1),t==selected?t.accent:t.muted);tile.setBackground(edge);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(5,5,5,5);row.addView(tile,lp);
                View preview=new View(a){final Paint p=new Paint(3);final Backdrop backdrop=new Backdrop(t);protected void onDraw(Canvas c){backdrop.setBounds(0,0,getWidth(),getHeight());backdrop.draw(c);WidgetUi.drawPreview(c,p,t,WidgetUi.current(a),getWidth(),getHeight());}};
                tile.addView(preview,new LinearLayout.LayoutParams(-1,SettingsUi.dp(a,140)));
                TextView name=new TextView(a);name.setText((t==selected?"✓ ":"")+I18n.t(t.name));name.setTextColor(t.text);name.setTextSize(17);name.setPadding(8,6,8,4);tile.addView(name);
                TextView description=new TextView(a);description.setText(t.description);description.setTextColor(t.muted);description.setTextSize(13);description.setPadding(8,0,8,8);tile.addView(description);
                tile.setContentDescription(I18n.t("Thème : ")+I18n.t(t.name));tile.setSelected(t==selected);tile.setFocusable(true);tile.setOnClickListener(v->{dialog.dismiss();select(a,t.id,refresh);});
            }
        }
        dialog.show();UiNavigation.track(dialog);dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-24,SettingsUi.dp(a,1000)),-2);
    }
    /** History-style thumbnail shared by the theme and widget choosers. */
    static void drawPreview(Canvas c,Paint p,DashboardThemes.Palette t,float w,float h){
        p.setColor(t.surface);c.drawRoundRect(w*.08f,h*.08f,w*.92f,h*.92f,t.radius,t.radius,p);
        p.setTypeface(Typeface.create("sans-serif-medium",0));p.setColor(t.muted);p.setTextSize(h*.10f);c.drawText(I18n.t("VITESSE"),w*.13f,h*.23f,p);
        p.setColor(t.text);p.setTextSize(h*.22f);c.drawText("86",w*.13f,h*.48f,p);p.setColor(t.muted);p.setTextSize(h*.09f);c.drawText("km/h",w*.43f,h*.48f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(ThemeUi.alpha(t.muted,90));c.drawRect(w*.13f,h*.57f,w*.87f,h*.85f,p);
        Path path=new Path();path.moveTo(w*.13f,h*.8f);path.cubicTo(w*.3f,h*.83f,w*.35f,h*.58f,w*.52f,h*.67f);path.cubicTo(w*.68f,h*.78f,w*.72f,h*.6f,w*.87f,h*.62f);p.setColor(t.accent);p.setStrokeWidth(2);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT);
    }
    static final class Backdrop extends Drawable {
        final DashboardThemes.Palette theme;final Paint p=new Paint(3);private int alpha=255;
        Backdrop(DashboardThemes.Palette t){theme=t;}
        @Override public void draw(Canvas c){
            Rect b=getBounds();if(b.isEmpty())return;int save=c.save();c.clipRect(b);c.translate(b.left,b.top);float w=b.width(),h=b.height();
            p.setColor(ThemeUi.alpha(theme.background,alpha));p.setShader(null);p.setStyle(Paint.Style.FILL);c.drawRect(0,0,w,h,p);
            p.setColor(ThemeUi.alpha(theme.accent,Math.round(alpha*.07f)));p.setStrokeWidth(1);
            float step=Math.max(14,Math.min(w,h)/22);
            if(theme.pattern==1){for(float y=0;y<h;y+=step)for(float x=0;x<w;x+=step){if(((int)(x/step)+(int)(y/step))%2==0)c.drawRect(x,y,x+step,y+step/2,p);}}
            if(theme.pattern==2||theme.pattern==3){for(float x=0;x<w;x+=step*2)c.drawLine(x,0,x,h,p);for(float y=0;y<h;y+=step*2)c.drawLine(0,y,w,y,p);}
            if(theme.pattern==3){p.setStrokeWidth(2);c.drawLine(0,h*.8f,w,h*.2f,p);c.drawLine(0,h*.84f,w,h*.24f,p);}
            if(theme.pattern==4){for(float y=0;y<h;y+=3)c.drawLine(0,y,w,y,p);}
            if(theme.pattern==5){p.setStyle(Paint.Style.STROKE);for(float r=step;r<w+h;r+=step*2)c.drawOval(new RectF(w*.7f-r,h*.6f-r*.55f,w*.7f+r,h*.6f+r*.55f),p);p.setStyle(Paint.Style.FILL);}
            if(theme.pattern==6){p.setShader(new LinearGradient(0,h*.3f,0,h,new int[]{ThemeUi.alpha(theme.background,0),ThemeUi.alpha(theme.accent,Math.round(alpha*.27f))},null,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);}
            c.restoreToCount(save);
        }
        @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
        @SuppressWarnings("deprecation") // Abstract Drawable contract on the oldest supported Android versions.
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private ThemeUi(){}
}
