package com.fensoft.c4;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Responsive instrument renderer shared by the home grid and floating overlays. */
final class DashboardTile extends View {
    final DashboardLayout.Item item;private final Paint p=new Paint(3);
    private DashboardValues values;private double value=Double.NaN,low=Double.NaN,high=Double.NaN;private long revision=-1;
    private final ArrayDeque<double[]> history=new ArrayDeque<>();private Bitmap car;private boolean editing;
    DashboardTile(Context c,DashboardLayout.Item item){super(c);this.item=item;setContentDescription("Configurer "+item.title);setFocusable(true);}
    void editing(boolean on){editing=on;invalidate();}
    void update(DashboardValues v){
        values=v;value=v.read(item);
        if(revision!=v.revision||!DashboardLayout.finite(value)){history.clear();low=high=Double.NaN;}revision=v.revision;
        if(DashboardLayout.finite(value)){low=DashboardLayout.finite(low)?Math.min(low,value):value;high=DashboardLayout.finite(high)?Math.max(high,value):value;if(history.isEmpty()||v.now-history.peekLast()[0]>=450)history.add(new double[]{v.now,value});}
        while(!history.isEmpty()&&v.now-history.peekFirst()[0]>300000)history.removeFirst();
        invalidate();
    }
    private float dp(float d){return d*getResources().getDisplayMetrics().density;}
    private void text(Canvas c,String s,float x,float baseline,float size,float maxWidth,int color){p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextSize(size);float measured=p.measureText(s);if(measured>maxWidth&&measured>0)p.setTextSize(size*maxWidth/measured);c.drawText(s,x-p.measureText(s)/2,baseline,p);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);DashboardThemes.Palette t=ThemeUi.current(getContext());float w=getWidth(),h=getHeight(),s=Math.min(w,h),pad=Math.min(dp(10),s*.1f);int accent=item.color==0?t.accent:item.color,valueColor=item.color==0?t.text:accent;
        boolean compact=h<dp(110);String unit=values==null?DashboardLayout.unit(item,"",""):values.unit(item);
        p.setShader(null);p.setTypeface(Typeface.create("sans-serif-medium",0));p.setStyle(Paint.Style.FILL);p.setColor(ThemeUi.alpha(t.surface,224));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(ThemeUi.alpha(editing?accent:t.muted,editing?200:45));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);p.setStyle(Paint.Style.FILL);
        text(c,item.title,w/2,pad+Math.min(dp(20),h*.20f),Math.min(dp(20),h*.22f),w-pad*2,t.muted);
        if(!item.enabled){text(c,"Désactivé",w/2,h*.68f,s*.23f,w-pad*2,t.muted);return;}
        String kind=item.renderer,display=DashboardLayout.format(value,item.decimals);boolean known=DashboardLayout.finite(value);float fraction=known?(float)Math.max(0,Math.min(1,(value-item.min)/(item.max-item.min))):0;
        float top=h*.28f,bottom=h*.80f;
        if(kind.equals("radar")){radar(c,t,w,h,accent);return;}
        if(kind.equals("clock")||kind.equals("date")){
            display=new java.text.SimpleDateFormat(kind.equals("clock")?"HH:mm:ss":"EEE d MMM yyyy",Locale.FRANCE).format(new Date());
            text(c,display,w/2,h*.75f,Math.min(h*.44f,w*.24f),w-pad*2,valueColor);return;
        }
        if(kind.equals("shortcut")){text(c,item.type.equals("camera")?"▣":item.type.equals("settings")?"⚙":"↗",w/2,h*.78f,h*.48f,w-pad*2,accent);return;}
        if(kind.equals("connection")){text(c,value==1?"CONNECTÉ":"DÉCONNECTÉ",w/2,h*.75f,h*.32f,w-pad*2,value==1?accent:t.muted);return;}
        if(kind.equals("duration")){double started=values==null?0:new DashboardLayout.Source("tripStarted").read(values.state,values.signals,values.fingerprint);long elapsed=started>0?Math.max(0,(values.now-(long)started)/1000):0;display=started>0?String.format(Locale.FRANCE,"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60):"—";}
        if(kind.equals("led")){
            p.setColor(known?(value!=0?accent:t.raised):t.raised);float cy=h*.56f,r=Math.min(w*.18f,h*.20f);c.drawCircle(w/2,cy,r,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(known&&value!=0?accent:t.muted);c.drawCircle(w/2,cy,r,p);p.setStyle(Paint.Style.FILL);
            text(c,known?(value!=0?item.onText:item.offText):"—",w/2,h*.93f,Math.min(dp(18),h*.20f),w-pad*2,t.text);return;
        }
        if(kind.equals("condition")){text(c,known?(value>item.threshold?item.onText:item.offText):"—",w/2,h*.73f,h*.40f,w-pad*2,known&&value>item.threshold?accent:t.text);return;}
        if(kind.equals("dial")||kind.equals("arc")){
            float cx=w/2,cy=h*.50f,r=Math.min(w*.37f,h*.26f);RectF arc=new RectF(cx-r,cy-r,cx+r,cy+r);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(Math.max(dp(3),r*.09f));p.setColor(t.raised);c.drawArc(arc,140,260,false,p);
            p.setColor(accent);if(known)c.drawArc(arc,140,260*fraction,false,p);p.setStrokeCap(Paint.Cap.BUTT);
            if(kind.equals("dial")){for(int n=0;n<=10;n++){double angle=Math.toRadians(140+n*26);p.setStrokeWidth(dp(1));p.setColor(t.muted);c.drawLine(cx+(float)Math.cos(angle)*r*.77f,cy+(float)Math.sin(angle)*r*.77f,cx+(float)Math.cos(angle)*r*.9f,cy+(float)Math.sin(angle)*r*.9f,p);}if(known){double angle=Math.toRadians(140+260*fraction);p.setStrokeWidth(dp(2));p.setColor(accent);c.drawLine(cx,cy,cx+(float)Math.cos(angle)*r*.72f,cy+(float)Math.sin(angle)*r*.72f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(cx,cy,dp(3),p);}}
            p.setStyle(Paint.Style.FILL);text(c,display,w/2,h*.82f,s*.26f,w-pad*2,valueColor);text(c,unit,w/2,h*.96f,Math.min(dp(17),s*.115f),w-pad*2,t.muted);return;
        }
        if(kind.equals("history")){
            float left=pad,right=w-pad,chartTop=h*(compact?.65f:.59f),chartBottom=h*(compact?.79f:.82f);
            p.setColor(ThemeUi.alpha(t.muted,40));p.setStrokeWidth(dp(1));for(int n=0;n<3;n++)c.drawLine(left,chartTop+n*(chartBottom-chartTop)/2,right,chartTop+n*(chartBottom-chartTop)/2,p);
            Path path=new Path();boolean first=true;double min=item.min,max=item.max;for(double[] point:history){min=Math.min(min,point[1]);max=Math.max(max,point[1]);}
            for(double[] point:history){float x=left+(right-left)*(float)((point[0]-(values.now-300000))/300000);float y=chartBottom-(chartBottom-chartTop)*(float)((point[1]-min)/(max-min));if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}
            p.setColor(accent);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));c.drawPath(path,p);p.setStyle(Paint.Style.FILL);text(c,display,w/2,h*(compact?.55f:.47f),h*(compact?.26f:.30f),w-pad*2,valueColor);text(c,unit+"  ·  5 min",w/2,h*.96f,Math.min(dp(16),h*.14f),w-pad*2,t.muted);return;
        }
        if(kind.equals("vertical")){
            float l=w*.30f,r=w*.70f,y=h*(compact?.58f:.46f),b=h*(compact?.76f:.78f);p.setColor(t.raised);c.drawRoundRect(l,y,r,b,dp(4),dp(4),p);p.setColor(accent);if(known)c.drawRoundRect(l,b-(b-y)*fraction,r,b,dp(4),dp(4),p);
            text(c,display,w/2,h*(compact?.51f:.37f),Math.min(w*.42f,h*(compact?.20f:.17f)),w-pad*2,valueColor);
        }else if(kind.equals("segments")){
            int count=20;float gap=dp(2),cw=(w-pad*2-(count-1)*gap)/count;for(int n=0;n<count;n++){p.setColor(known&&n<count*fraction?accent:t.raised);c.drawRect(pad+n*(cw+gap),h*.80f-h*(compact?.06f+n*.0045f:.10f+n*.008f),pad+n*(cw+gap)+cw,h*.80f,p);}text(c,display,w/2,h*(compact?.55f:.48f),h*(compact?.26f:.30f),w-pad*2,valueColor);
        }else{
            text(c,display,w/2,h*(kind.equals("bar")?(compact?.66f:.64f):(compact?.70f:.68f)),Math.min(h*(kind.equals("bar")?(compact?.40f:.43f):(compact?.43f:.47f)),w*.34f),w-pad*2,valueColor);
            if(kind.equals("bar")){float y=h*(compact?.74f:.72f);p.setColor(t.raised);c.drawRoundRect(pad,y,w-pad,y+dp(4),dp(2),dp(2),p);p.setColor(accent);if(known)c.drawRoundRect(pad,y,pad+(w-pad*2)*fraction,y+dp(4),dp(2),dp(2),p);}
        }
        String footnote=kind.equals("minmax")?unit+"  ↓ "+DashboardLayout.format(low,item.decimals)+"  ↑ "+DashboardLayout.format(high,item.decimals):unit;
        if(item.type.equals("brightness")&&values!=null&&Boolean.FALSE.equals(values.state.get("brightnessApplied")))footnote="Autorisation luminosité requise";
        text(c,footnote,w/2,h*.95f,Math.min(dp(18),h*.18f),w-pad*2,t.muted);
        if(!known&&item.source.key.isEmpty()&&!kind.equals("duration"))text(c,"Choisir un signal",w/2,h*.79f,Math.min(dp(15),h*.16f),w-pad*2,accent);
    }
    private static Bitmap carSource;
    private void radar(Canvas c,DashboardThemes.Palette t,float w,float h,int accent){
        boolean compact=h<dp(110);float sceneScale=Math.min(w/420f,h*(compact?.62f:.80f)/330f),sceneLeft=(w-420*sceneScale)/2,sceneTop=h*(compact?.34f:.20f);
        float cy=sceneTop+160*sceneScale,carH=170*sceneScale,carW=carH*.46f;
        if(car==null){try{if(carSource==null){try(java.io.InputStream in=getContext().getAssets().open("car-transparent.png")){Bitmap original=BitmapFactory.decodeStream(in);Matrix rotation=new Matrix();rotation.postRotate(90);carSource=Bitmap.createBitmap(original,0,0,original.getWidth(),original.getHeight(),rotation,true);carSource.setDensity(Bitmap.DENSITY_NONE);if(original!=carSource)original.recycle();}}int rh=Math.max(1,(int)carH);car=ArtworkBitmaps.resize(carSource,Math.max(1,(int)(rh*carSource.getWidth()/(float)carSource.getHeight())),rh);}catch(java.io.IOException e){android.util.Log.w("Dashboard","Image radar",e);}}
        if(car!=null){p.setColor(Color.WHITE);p.setFilterBitmap(false);c.drawBitmap(car,Math.round((w-car.getWidth())/2),Math.round(cy-car.getHeight()/2),p);}else{p.setColor(t.raised);c.drawRoundRect(w/2-carW/2,cy-carH/2,w/2+carW/2,cy+carH/2,carW*.25f,carW*.25f,p);}
        for(int n=0;n<6;n++){
            String key=DashboardEditor.SENSOR_KEYS[n];DashboardLayout.Source custom=item.inputs.get(key);double bars=values==null?Double.NaN:custom==null?new DashboardLayout.Source(key).read(values.state,values.signals,values.fingerprint):values.read(custom);
            int max=values==null?0:(values.state.get(key+"MaxBars") instanceof Number?((Number)values.state.get(key+"MaxBars")).intValue():0);if(custom!=null)max=(int)Math.round(custom.max-custom.min);
            max=Math.max(1,Math.min(32,max));float fraction=Double.isNaN(bars)||bars<0?0:(float)(custom==null?bars/max:(bars-custom.min)/(custom.max-custom.min));
            boolean front=n<3;int col=n%3;float step=max>1?46f/(max-1):0;
            c.save();c.translate(sceneLeft,sceneTop);c.scale(sceneScale,sceneScale);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(max>1?Math.max(.5f,Math.min(7f,step*.65f)):7f);
            for(int j=0;j<max;j++){float depth=max>1?j/(float)(max-1):1,gap=54-depth*46,radius=14+gap,cornerY=front?89:231;p.setColor(j<max*fraction?(fraction>.66?0xfff87171:fraction>.33?0xfffbbf24:accent):t.raised);
                if(col==1){float y=front?75-gap:245+gap;c.drawLine(192,y,228,y,p);}
                else{float x=col==0?184:236;RectF corner=new RectF(x-radius,cornerY-radius,x+radius,cornerY+radius);float angle=front?(col==0?180:270):(col==0?90:0);c.drawArc(corner,angle,90,false,p);}
            }c.restore();
        }p.setStrokeCap(Paint.Cap.BUTT);p.setStyle(Paint.Style.FILL);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){if(car!=null){car.recycle();car=null;}}
    @Override protected void onDetachedFromWindow(){if(car!=null){car.recycle();car=null;}super.onDetachedFromWindow();}
}
