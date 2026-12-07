package com.fensoft.c4;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Responsive instrument renderer shared by the home grid and floating overlays. */
final class DashboardTile extends View {
    final DashboardLayout.Item item;private final Paint p=new Paint(3);
    private DashboardValues values;private double value=Double.NaN,low=Double.NaN,high=Double.NaN;private long revision=-1;
    private final ArrayDeque<double[]> history=new ArrayDeque<>();private Bitmap car;private boolean editing,example;
    private DashboardVehicleRenderer vehicle;
    DashboardTile(Context c,DashboardLayout.Item item){super(c);this.item=item;setContentDescription("Configurer "+item.title);setFocusable(true);}
    void editing(boolean on){editing=on;invalidate();}
    void update(DashboardValues v){
        if(item.renderer.equals("vehicle_panel")){values=v;if(vehicle==null)vehicle=new DashboardVehicleRenderer(getResources().getDisplayMetrics().scaledDensity);vehicle.update(item,v);invalidate();return;}
        values=v;value=item.renderer.equals("led")||item.renderer.equals("condition")?v.read(item):v.displayValue(item);
        if(example!=(v.example!=null)||revision!=v.revision||!DashboardLayout.finite(value)){history.clear();low=high=Double.NaN;}revision=v.revision;example=v.example!=null;
        if(example){history.clear();low=high=value;double[] points=v.example.history;for(int n=0;n<points.length;n++){history.add(new double[]{v.now-300000+n*300000d/(points.length-1),points[n]});low=Math.min(low,points[n]);high=Math.max(high,points[n]);}invalidate();return;}
        if(DashboardLayout.finite(value)){low=DashboardLayout.finite(low)?Math.min(low,value):value;high=DashboardLayout.finite(high)?Math.max(high,value):value;if(history.isEmpty()||v.now-history.peekLast()[0]>=450)history.add(new double[]{v.now,value});}
        while(!history.isEmpty()&&v.now-history.peekFirst()[0]>300000)history.removeFirst();
        invalidate();
    }
    private float dp(float d){return d*getResources().getDisplayMetrics().density;}
    private boolean thumbnail;
    void thumbnail(boolean enabled){thumbnail=enabled;invalidate();}
    private RectF part(RectF r,float l,float t,float rr,float b){return new RectF(r.left+r.width()*l,r.top+r.height()*t,r.left+r.width()*rr,r.top+r.height()*b);}
    private final Rect ink=new Rect();
    private float fitted(String text,float desired,float width,float height){
        if(text==null||text.isEmpty()||width<=0||height<=0)return 0;
        p.setTextAlign(Paint.Align.LEFT);float size=Math.max(.1f,desired);
        for(int pass=0;pass<20;pass++){p.setTextSize(size);p.getTextBounds(text,0,text.length(),ink);float fit=Math.min(width/Math.max(1,Math.max(p.measureText(text),ink.width())),height/Math.max(1,ink.height()));if(fit>=1)break;size*=Math.min(.95f,fit*.98f);}
        p.setTextSize(size);return size;
    }
    private void label(Canvas c,String text,RectF box,float desired,int color){
        if(text==null||text.isEmpty()||box.width()<=2||box.height()<=2)return;
        RectF inside=new RectF(box);inside.inset(1,1);float size=fitted(text,desired,inside.width(),inside.height());if(size<=0)return;
        p.getTextBounds(text,0,text.length(),ink);p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawText(text,inside.centerX()-(ink.left+ink.right)/2f,inside.centerY()-(ink.top+ink.bottom)/2f,p);
    }
    private void quantity(Canvas c,String number,String unit,RectF box,float desired,int color,int unitColor){
        if(unit==null||unit.isEmpty()){label(c,number,box,desired,color);return;}
        RectF inside=new RectF(box);inside.inset(1,1);if(inside.width()<=0||inside.height()<=0)return;
        float size=fitted(number,desired,inside.width(),inside.height());p.getTextBounds(number,0,number.length(),ink);Rect main=new Rect(ink);float numberWidth=Math.max(p.measureText(number),main.right)-Math.min(0,main.left),unitSize=size*.48f,gap=Math.max(.5f,size*.12f);
        p.setTextSize(unitSize);p.getTextBounds(unit,0,unit.length(),ink);Rect tail=new Rect(ink);float unitWidth=Math.max(p.measureText(unit),tail.right)-Math.min(0,tail.left),total=numberWidth+gap+unitWidth;
        if(total<=inside.width()){
            float top=Math.min(main.top,tail.top),bottom=Math.max(main.bottom,tail.bottom),fit=Math.min(1,inside.height()/Math.max(1,bottom-top));size*=fit;unitSize*=fit;gap*=fit;numberWidth*=fit;unitWidth*=fit;
            float left=inside.centerX()-(numberWidth+gap+unitWidth)/2,baseline=inside.centerY()-(top+bottom)*fit/2;
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.LEFT);p.setTextSize(size);p.setColor(color);c.drawText(number,left-Math.min(0,main.left)*fit,baseline,p);p.setTextSize(unitSize);p.setColor(unitColor);c.drawText(unit,left+numberWidth+gap-Math.min(0,tail.left)*fit,baseline,p);
        }else{
            label(c,number,part(box,0,0,1,.72f),desired,color);label(c,unit,part(box,0,.78f,1,1),Math.min(dp(24),desired*.48f),unitColor);
        }
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);DashboardThemes.Palette t=ThemeUi.current(getContext());float w=getWidth(),h=getHeight();if(w<=2||h<=2)return;
        float pad=Math.max(2,Math.min(dp(10),Math.min(w,h)*.07f));int accent=item.color==0?t.accent:item.color,valueColor=item.color==0?t.text:accent;
        p.setShader(null);p.setTypeface(Typeface.create("sans-serif-medium",0));p.setStyle(Paint.Style.FILL);p.setColor(ThemeUi.alpha(t.surface,224));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(ThemeUi.alpha(editing?accent:t.muted,editing?200:45));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);p.setStyle(Paint.Style.FILL);
        boolean title=!item.title.isEmpty()&&!thumbnail;
        if(title)label(c,item.title,new RectF(pad,pad,w-pad,h*.21f),dp(20),t.muted);
        RectF body=new RectF(pad,title?Math.max(pad,h*.24f):pad,w-pad,h-pad);
        if(!item.enabled){label(c,"Désactivé",body,Math.min(dp(28),body.height()*.5f),t.muted);return;}
        if(item.renderer.equals("vehicle_panel")){if(vehicle==null)vehicle=new DashboardVehicleRenderer(getResources().getDisplayMetrics().scaledDensity);if(values!=null)vehicle.draw(c,item,values,w,h,t,accent);else label(c,"Données indisponibles",body,dp(16),t.muted);return;}
        int precision=values==null?item.decimals:values.precision(item);
        String kind=item.renderer,unit=values==null?DashboardLayout.unit(item,"",""):values.unit(item),display=DashboardLayout.format(value,precision);boolean known=DashboardLayout.finite(value);float fraction=known?(float)Math.max(0,Math.min(1,(value-item.min)/(item.max-item.min))):0;
        if(kind.equals("radar")){int save=c.save();c.clipRect(body);c.translate(body.left,body.top);radar(c,t,body.width(),body.height(),accent);c.restoreToCount(save);return;}
        if(kind.equals("clock")||kind.equals("date")){display=new java.text.SimpleDateFormat(kind.equals("clock")?"HH:mm:ss":"EEE d MMM yyyy",Locale.FRANCE).format(new Date());label(c,display,body,Math.min(body.height()*.75f,body.width()*.22f),valueColor);return;}
        if(kind.equals("shortcut")){label(c,item.type.equals("camera")?"▣":item.type.equals("settings")?"⚙":"↗",body,Math.min(body.width(),body.height())*.7f,accent);return;}
        if(kind.equals("connection")){label(c,known?(value==1?"CONNECTÉ":"DÉCONNECTÉ"):"Indisponible",body,Math.min(dp(30),body.height()*.55f),known&&value==1?accent:t.muted);return;}
        if(kind.equals("duration")){double started=values==null?0:new DashboardLayout.Source("tripStarted").read(values.state,values.signals,values.fingerprint);long elapsed=started>0?Math.max(0,(values.now-(long)started)/1000):0;display=started>0?String.format(Locale.FRANCE,"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60):"—";}
        if(kind.equals("led")){
            RectF lamp=part(body,0,0,1,.70f);float radius=Math.min(lamp.width(),lamp.height())*.40f;p.setColor(known?(value!=0?accent:t.raised):t.raised);c.drawCircle(lamp.centerX(),lamp.centerY(),radius,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,Math.min(dp(2),radius*.1f)));p.setColor(known&&value!=0?accent:t.muted);c.drawCircle(lamp.centerX(),lamp.centerY(),radius,p);p.setStyle(Paint.Style.FILL);label(c,known?(value!=0?item.onText:item.offText):"—",part(body,0,.76f,1,1),dp(20),t.text);return;
        }
        if(kind.equals("condition")){label(c,known?(value>item.threshold?item.onText:item.offText):"—",body,body.height()*.65f,body.width()>0&&known&&value>item.threshold?accent:t.text);return;}
        if(kind.equals("dial")||kind.equals("arc")){
            boolean wide=body.width()>body.height()*2.2f;RectF gauge=wide?part(body,0,0,.42f,1):part(body,0,0,1,.58f),numbers=wide?part(body,.47f,0,1,1):part(body,0,.64f,1,1);
            float radius=Math.min(gauge.width(),gauge.height())*.43f,cx=gauge.centerX(),cy=gauge.centerY();RectF arc=new RectF(cx-radius,cy-radius,cx+radius,cy+radius);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(Math.max(1,Math.min(dp(6),radius*.10f)));p.setColor(t.raised);c.drawArc(arc,140,260,false,p);p.setColor(accent);if(known)c.drawArc(arc,140,260*fraction,false,p);p.setStrokeCap(Paint.Cap.BUTT);
            if(kind.equals("dial")){for(int n=0;n<=10;n++){double angle=Math.toRadians(140+n*26);p.setStrokeWidth(Math.max(1,radius*.02f));p.setColor(t.muted);c.drawLine(cx+(float)Math.cos(angle)*radius*.76f,cy+(float)Math.sin(angle)*radius*.76f,cx+(float)Math.cos(angle)*radius*.90f,cy+(float)Math.sin(angle)*radius*.90f,p);}if(known){double angle=Math.toRadians(140+260*fraction);p.setStrokeWidth(Math.max(1,radius*.04f));p.setColor(accent);c.drawLine(cx,cy,cx+(float)Math.cos(angle)*radius*.70f,cy+(float)Math.sin(angle)*radius*.70f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(cx,cy,Math.max(1,radius*.06f),p);}}p.setStyle(Paint.Style.FILL);quantity(c,display,unit,numbers,Math.min(numbers.height()*.84f,numbers.width()*.3f),valueColor,t.muted);return;
        }
        if(kind.equals("history")){
            boolean caption=body.height()>dp(90);RectF numbers=part(body,0,0,1,.40f),chart=part(body,0,.47f,1,caption?.83f:1);
            quantity(c,display,unit,numbers,Math.min(numbers.height()*.9f,numbers.width()*.3f),valueColor,t.muted);p.setColor(ThemeUi.alpha(t.muted,40));p.setStrokeWidth(1);for(int n=0;n<3;n++)c.drawLine(chart.left,chart.top+n*chart.height()/2,chart.right,chart.top+n*chart.height()/2,p);
            double min=item.min,max=item.max;for(double[] point:history){min=Math.min(min,point[1]);max=Math.max(max,point[1]);}Path path=new Path();boolean first=true;for(double[] point:history){float x=chart.left+chart.width()*(float)((point[0]-(values.now-300000))/300000),y=chart.bottom-chart.height()*(float)((point[1]-min)/(max-min));if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}int save=c.save();c.clipRect(chart);p.setColor(accent);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,dp(2)));c.drawPath(path,p);c.restoreToCount(save);p.setStyle(Paint.Style.FILL);if(caption)label(c,"5 min",part(body,0,.89f,1,1),dp(14),t.muted);return;
        }
        String footer=kind.equals("minmax")?"↓ "+DashboardLayout.format(low,precision)+"  ↑ "+DashboardLayout.format(high,precision):"";
        if(item.type.equals("brightness")&&values!=null&&Boolean.FALSE.equals(values.state.get("brightnessApplied")))footer="Autorisation luminosité requise";
        else if(!known&&item.source.key.isEmpty()&&!kind.equals("duration"))footer="Choisir un signal";
        RectF data=footer.isEmpty()?body:part(body,0,0,1,.72f);if(!footer.isEmpty())label(c,footer,part(body,0,.80f,1,1),dp(16),t.muted);
        if(kind.equals("vertical")){
            quantity(c,display,unit,part(data,0,0,1,.34f),Math.min(data.width()*.40f,data.height()*.28f),valueColor,t.muted);RectF track=part(data,.30f,.42f,.70f,1);p.setColor(t.raised);c.drawRoundRect(track,dp(4),dp(4),p);if(known){p.setColor(accent);RectF fill=new RectF(track);fill.top=fill.bottom-fill.height()*fraction;c.drawRoundRect(fill,dp(4),dp(4),p);}
        }else if(kind.equals("segments")){
            quantity(c,display,unit,part(data,0,0,1,.58f),Math.min(data.height()*.48f,data.width()*.3f),valueColor,t.muted);RectF bars=part(data,0,.69f,1,1);int count=Math.min(20,Math.max(3,(int)(bars.width()/Math.max(1,dp(4)))));float gap=Math.min(dp(2),bars.width()/(count*4)),cw=(bars.width()-(count-1)*gap)/count;for(int n=0;n<count;n++){p.setColor(known&&n<count*fraction?accent:t.raised);float left=bars.left+n*(cw+gap);c.drawRect(left,bars.bottom-bars.height()*(.40f+.60f*n/Math.max(1,count-1)),left+cw,bars.bottom,p);}
        }else if(kind.equals("bar")){
            quantity(c,display,unit,part(data,0,0,1,.73f),Math.min(data.height()*.62f,data.width()*.3f),valueColor,t.muted);RectF track=part(data,0,.85f,1,.98f);p.setColor(t.raised);c.drawRoundRect(track,dp(3),dp(3),p);if(known){p.setColor(accent);RectF fill=new RectF(track);fill.right=fill.left+fill.width()*fraction;c.drawRoundRect(fill,dp(3),dp(3),p);}
        }else quantity(c,display,unit,data,Math.min(data.height()*.86f,data.width()*.38f),valueColor,t.muted);
    }
    private static Bitmap carSource;
    private void radar(Canvas c,DashboardThemes.Palette t,float w,float h,int accent){
        float sceneScale=Math.min(w/420f,h*.96f/330f),sceneLeft=(w-420*sceneScale)/2,sceneTop=(h-330*sceneScale)/2;
        float cy=sceneTop+160*sceneScale,carH=170*sceneScale,carW=carH*.46f;
        int desiredHeight=Math.max(1,(int)carH);if(car!=null&&car.getHeight()!=desiredHeight){car.recycle();car=null;}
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
