package com.fensoft.c4;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.*;

/** Responsive instrument renderer shared by the home grid and floating overlays. */
final class DashboardTile extends View {
    final DashboardLayout.Item item;private final Paint p=new Paint(3);
    private DashboardValues values;private double value=Double.NaN,low=Double.NaN,high=Double.NaN;private long revision=-1;private boolean overlay;
    private final ArrayDeque<double[]> history=new ArrayDeque<>();private Bitmap car;private boolean editing,example;
    private DashboardVehicleRenderer vehicle;
    private PortablePanelRenderer portableRenderer;
    DashboardTile(Context c,DashboardLayout.Item item){super(c);this.item=item;setContentDescription(I18n.t("Configurer ")+I18n.widgetTitle(item));setFocusable(true);}
    void editing(boolean on){editing=on;invalidate();}
    void overlay(boolean enabled){overlay=enabled;invalidate();}
    DashboardLayout.GaugeRange gaugeRange(){return values==null?DashboardLayout.gaugeRange(item,overlay,"",Double.NaN,Double.NaN):values.gaugeRange(item,overlay);}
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
        if(ThemeUi.current(getContext()).id.equals("rt3-high-contrast"))desired*=1.25f;
        RectF inside=new RectF(box);inside.inset(1,1);float size=fitted(text,desired,inside.width(),inside.height());if(size<=0)return;
        p.getTextBounds(text,0,text.length(),ink);p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawText(text,inside.centerX()-(ink.left+ink.right)/2f,inside.centerY()-(ink.top+ink.bottom)/2f,p);
    }
    private String[] titleLines(String text,float width,int lines){
        android.text.TextPaint paint=new android.text.TextPaint(p);
        if(p.measureText(text)<=width)return new String[]{text};
        if(lines==1)return new String[]{android.text.TextUtils.ellipsize(text,paint,width,android.text.TextUtils.TruncateAt.END).toString()};
        int fit=Math.max(1,p.breakText(text,true,width,null)),split=text.lastIndexOf(' ',fit);
        if(split<=0)split=Math.min(fit,text.length());
        String first=text.substring(0,split).trim(),last=text.substring(split).trim();
        return new String[]{android.text.TextUtils.ellipsize(first,paint,width,android.text.TextUtils.TruncateAt.END).toString(),android.text.TextUtils.ellipsize(last,paint,width,android.text.TextUtils.TruncateAt.END).toString()};
    }
    /** Titles get real line height, not a squeezed percentage of a tiny tile. */
    private float title(Canvas c,float w,float h,float pad,int color){
        String text=I18n.widgetTitle(item).replace('\n',' ').trim();if(text.isEmpty())return pad;
        float width=w-2*pad-2,available=Math.min(h*.50f,dp(56))-pad-2;if(width<=1||available<=1)return pad;
        int maxLines=h<dp(70)?1:2;float size=(h<dp(140)?18:20)*getResources().getDisplayMetrics().scaledDensity;
        String[] lines=null;float height=0,gap=0;Rect bounds=new Rect();
        for(int pass=0;pass<20;pass++){
            p.setTextSize(size);lines=titleLines(text,width,maxLines);height=0;gap=lines.length>1?Math.max(1,size*.12f):0;float widest=0;
            for(String line:lines){p.getTextBounds(line,0,line.length(),bounds);height+=bounds.height();widest=Math.max(widest,bounds.width());}height+=gap*(lines.length-1);
            float fit=Math.min(available/Math.max(1,height),width/Math.max(1,widest));if(fit>=1)break;size*=Math.min(.97f,fit*.98f);
        }
        p.setTextAlign(Paint.Align.LEFT);p.setStyle(Paint.Style.FILL);p.setColor(color);float y=pad+1;
        for(String line:lines){p.getTextBounds(line,0,line.length(),bounds);c.drawText(line,(w-bounds.left-bounds.right)/2,y-bounds.top,p);y+=bounds.height()+gap;}
        return y-gap+Math.min(dp(4),h*.05f);
    }
    /** Fit the complete number/unit group; stacking is chosen only if it grows the value. */
    private void quantity(Canvas c,String number,String unit,RectF box,float desired,int color,int unitColor){
        desired=Math.min(desired,box.height()*.90f);
        if(unit==null||unit.isEmpty()){label(c,number,box,desired,color);return;}
        RectF inside=new RectF(box);inside.inset(1,1);if(inside.width()<=0||inside.height()<=0)return;
        Rect main=new Rect(),tail=new Rect();float inline=desired,gap=0;
        for(int pass=0;pass<20;pass++){
            p.setTextSize(inline);p.getTextBounds(number,0,number.length(),main);
            p.setTextSize(inline*.42f);p.getTextBounds(unit,0,unit.length(),tail);gap=Math.max(.5f,inline*.10f);
            float total=main.width()+gap+tail.width(),height=Math.max(main.bottom,tail.bottom)-Math.min(main.top,tail.top);
            float fit=Math.min(inside.width()/Math.max(.1f,total),inside.height()/Math.max(.1f,height));
            if(fit>=1)break;inline*=Math.min(.97f,fit*.98f);
        }
        float verticalGap=Math.min(dp(2),inside.height()*.06f),unitHeight=inside.height()*.23f;
        RectF numberBox=new RectF(inside.left,inside.top,inside.right,inside.bottom-unitHeight-verticalGap);
        RectF unitBox=new RectF(inside.left,numberBox.bottom+verticalGap,inside.right,inside.bottom);
        float stacked=fitted(number,desired,Math.max(.1f,numberBox.width()-2),Math.max(.1f,numberBox.height()-2));
        if(stacked>inline*1.10f){
            label(c,number,numberBox,stacked,color);
            label(c,unit,unitBox,Math.min(dp(18),stacked*.42f),unitColor);return;
        }
        p.setTextAlign(Paint.Align.LEFT);p.setStyle(Paint.Style.FILL);p.setTextSize(inline);p.getTextBounds(number,0,number.length(),main);
        p.setTextSize(inline*.42f);p.getTextBounds(unit,0,unit.length(),tail);gap=Math.max(.5f,inline*.10f);
        float left=inside.centerX()-(main.width()+gap+tail.width())/2,baseline=inside.centerY()-(Math.min(main.top,tail.top)+Math.max(main.bottom,tail.bottom))/2f;
        p.setTextSize(inline);p.setColor(color);c.drawText(number,left-main.left,baseline,p);
        p.setTextSize(inline*.42f);p.setColor(unitColor);c.drawText(unit,left+main.width()+gap-tail.left,baseline,p);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);DashboardThemes.Palette t=ThemeUi.current(getContext());float w=getWidth(),h=getHeight();if(w<=2||h<=2)return;
        float pad=Math.max(2,Math.min(dp(10),Math.min(w,h)*.07f));int accent=item.color==0?t.accent:item.color,valueColor=item.color==0?t.text:accent;
        p.setShader(null);p.setTypeface(Typeface.create("sans-serif-medium",0));p.setStyle(Paint.Style.FILL);p.setColor(ThemeUi.alpha(t.surface,224));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(ThemeUi.alpha(editing?accent:t.muted,editing?200:45));c.drawRoundRect(1,1,w-1,h-1,dp(12),dp(12),p);p.setStyle(Paint.Style.FILL);
        boolean title=!item.title.isEmpty()&&!thumbnail;
        float bodyTop=title?title(c,w,h,pad,t.text):pad;
        RectF body=new RectF(pad,Math.max(pad,bodyTop),w-pad,h-pad);
        if(!item.enabled){label(c,I18n.t("Désactivé"),body,Math.min(dp(28),body.height()*.5f),t.muted);return;}
        if(PortablePanels.isPanel(item.type)){
            if(portableRenderer==null)portableRenderer=new PortablePanelRenderer();
            PortablePanels.Panel panel=values==null?PortablePanels.read(item,source->null):values.portable(item);
            if(thumbnail||values!=null&&values.example!=null){DashboardLayout.Item sample=item.copy();for(DashboardLayout.Source s:sample.inputs.values())s.key="preview";panel=PortablePanels.read(sample,source->{for(String key:PortablePanels.keys(sample.type))if(sample.inputs.get(key)==source)return key.toLowerCase(java.util.Locale.ROOT).contains("temp")?"21.5":key.equals("title")?"Titre d’exemple":key.equals("artist")?"Artiste d’exemple":"1";return null;});}
            int save=c.save();c.clipRect(body);c.translate(body.left,body.top);portableRenderer.draw(c,item,panel,body.width(),body.height(),t,accent,getResources().getDisplayMetrics().scaledDensity);c.restoreToCount(save);return;
        }
        if(item.renderer.equals("vehicle_panel")){if(vehicle==null)vehicle=new DashboardVehicleRenderer(getResources().getDisplayMetrics().scaledDensity);if(values!=null){int save=c.save();c.clipRect(body);c.translate(body.left,body.top);vehicle.draw(c,item,values,body.width(),body.height(),t,accent);c.restoreToCount(save);}else label(c,I18n.t("Données indisponibles"),body,dp(16),t.muted);return;}
        int precision=values==null?item.decimals:values.precision(item);
        DashboardLayout.GaugeRange scale=gaugeRange();
        String kind=item.renderer,unit=values==null?DashboardLayout.unit(item,"",""):values.unit(item),display=I18n.number(value,precision);boolean known=DashboardLayout.finite(value);float fraction=known&&scale.valid?(float)Math.max(0,Math.min(1,(value-scale.min)/(scale.max-scale.min))):0;
        // A decoded enum is a first-class instrument value, not a missing number.
        String decoded=!known&&values!=null&&!item.source.recipe.isEmpty()?values.readText(item.source):null;
        if(decoded!=null&&!kind.equals("led")&&!kind.equals("condition")){
            RectF pill=new RectF(body);pill.inset(Math.min(dp(10),body.width()*.04f),Math.min(dp(10),body.height()*.08f));
            p.setStyle(Paint.Style.FILL);p.setColor(ThemeUi.alpha(accent,24));c.drawRoundRect(pill,dp(12),dp(12),p);
            p.setTextSize(Math.min(dp(28),Math.max(dp(14),pill.height()*.34f)));String[] lines=titleLines(decoded,Math.max(1,pill.width()-dp(14)),pill.height()>dp(60)?2:1);
            float slot=pill.height()/lines.length;for(int n=0;n<lines.length;n++)label(c,lines[n],new RectF(pill.left+dp(6),pill.top+n*slot,pill.right-dp(6),pill.top+(n+1)*slot),Math.min(dp(28),slot*.7f),t.text);return;
        }
        if(kind.equals("radar")){int save=c.save();c.clipRect(body);c.translate(body.left,body.top);radar(c,t,body.width(),body.height(),accent);c.restoreToCount(save);return;}
        if(kind.equals("clock")||kind.equals("date")){display=new java.text.SimpleDateFormat(kind.equals("clock")?"HH:mm:ss":"EEE d MMM yyyy",I18n.locale()).format(new Date());label(c,display,body,body.height()*1.35f,valueColor);return;}
        if(kind.equals("shortcut")){label(c,item.type.equals("camera")?"▣":item.type.equals("settings")?"⚙":"↗",body,Math.min(body.width(),body.height())*.7f,accent);return;}
        if(kind.equals("connection")){label(c,known?(value==1?I18n.t("Connecté"):I18n.t("Déconnecté")):I18n.t("Indisponible"),body,body.height()*1.25f,known&&value==1?accent:t.muted);return;}
        if(kind.equals("duration")){double started=values==null?0:new DashboardLayout.Source("tripStarted").read(values.state,values.signals,values.fingerprint);long elapsed=started>0?Math.max(0,(values.now-(long)started)/1000):0;display=started>0?String.format(I18n.locale(),"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60):"—";}
        if(kind.equals("led")){
            RectF lamp=part(body,0,0,1,.52f);float radius=Math.min(lamp.width(),lamp.height())*.40f;p.setColor(known?(value!=0?accent:t.raised):t.raised);c.drawCircle(lamp.centerX(),lamp.centerY(),radius,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,Math.min(dp(2),radius*.1f)));p.setColor(known&&value!=0?accent:t.muted);c.drawCircle(lamp.centerX(),lamp.centerY(),radius,p);p.setStyle(Paint.Style.FILL);label(c,known?(value!=0?I18n.widgetStateText(item,true):I18n.widgetStateText(item,false)):"—",part(body,0,.59f,1,1),dp(20),t.text);return;
        }
        if(kind.equals("condition")){label(c,known?(value>item.threshold?I18n.widgetStateText(item,true):I18n.widgetStateText(item,false)):"—",body,body.height()*.65f,body.width()>0&&known&&value>item.threshold?accent:t.text);return;}
        if(scale.dbc&&!scale.valid&&Arrays.asList("dial","arc","segments","bar","vertical","history").contains(kind)){quantity(c,display,unit,part(body,0,0,1,.7f),Math.min(body.height()*.5f,body.width()*.3f),valueColor,t.muted);label(c,I18n.t("Plage DBC indisponible"),part(body,0,.78f,1,1),dp(14),t.muted);return;}
        if(kind.equals("dial")||kind.equals("arc")){
            boolean compact=body.height()<dp(100),wide=compact||body.width()>body.height()*2.2f;RectF gauge=wide?part(body,0,0,compact?.30f:.42f,1):part(body,0,0,1,.58f),numbers=wide?part(body,compact?.34f:.47f,0,1,1):part(body,0,.64f,1,1);
            float radius=Math.min(gauge.width(),gauge.height())*.43f,cx=gauge.centerX(),cy=gauge.centerY();RectF arc=new RectF(cx-radius,cy-radius,cx+radius,cy+radius);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(Math.max(1,Math.min(dp(6),radius*.10f)));p.setColor(t.raised);c.drawArc(arc,140,260,false,p);p.setColor(accent);if(known)c.drawArc(arc,140,260*fraction,false,p);p.setStrokeCap(Paint.Cap.BUTT);
            if(kind.equals("dial")){for(int n=0;n<=10;n++){double angle=Math.toRadians(140+n*26);p.setStrokeWidth(Math.max(1,radius*.02f));p.setColor(t.muted);c.drawLine(cx+(float)Math.cos(angle)*radius*.76f,cy+(float)Math.sin(angle)*radius*.76f,cx+(float)Math.cos(angle)*radius*.90f,cy+(float)Math.sin(angle)*radius*.90f,p);}if(known){double angle=Math.toRadians(140+260*fraction);p.setStrokeWidth(Math.max(1,radius*.04f));p.setColor(accent);c.drawLine(cx,cy,cx+(float)Math.cos(angle)*radius*.70f,cy+(float)Math.sin(angle)*radius*.70f,p);p.setStyle(Paint.Style.FILL);c.drawCircle(cx,cy,Math.max(1,radius*.06f),p);}}p.setStyle(Paint.Style.FILL);quantity(c,display,unit,numbers,numbers.height()*1.35f,valueColor,t.muted);return;
        }
        if(kind.equals("history")){
            boolean caption=body.height()>dp(90);RectF numbers=part(body,0,0,1,caption?.40f:.56f),chart=part(body,0,caption?.47f:.66f,1,caption?.83f:1);
            quantity(c,display,unit,numbers,numbers.height()*1.35f,valueColor,t.muted);p.setColor(ThemeUi.alpha(t.muted,40));p.setStrokeWidth(1);for(int n=0;n<3;n++)c.drawLine(chart.left,chart.top+n*chart.height()/2,chart.right,chart.top+n*chart.height()/2,p);
            double min=scale.min,max=scale.max;if(!scale.dbc)for(double[] point:history){min=Math.min(min,point[1]);max=Math.max(max,point[1]);}if(scale.valid){Path path=new Path();boolean first=true;for(double[] point:history){float x=chart.left+chart.width()*(float)((point[0]-(values.now-300000))/300000),y=chart.bottom-chart.height()*(float)((point[1]-min)/(max-min));if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}int save=c.save();c.clipRect(chart);p.setColor(accent);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,dp(2)));c.drawPath(path,p);c.restoreToCount(save);}p.setStyle(Paint.Style.FILL);if(caption)label(c,scale.dbc&&!scale.valid?I18n.t("Plage DBC indisponible"):I18n.t("5 min"),part(body,0,.89f,1,1),dp(14),t.muted);return;
        }
        String footer=kind.equals("minmax")?"↓ "+I18n.number(low,precision)+"  ↑ "+I18n.number(high,precision):"";
        if(item.type.equals("brightness")&&values!=null&&Boolean.FALSE.equals(values.state.get("brightnessApplied")))footer="Autorisation luminosité requise";
        else if(!known&&item.source.key.isEmpty()&&!kind.equals("duration"))footer="Choisir un signal";
        RectF data=footer.isEmpty()?body:part(body,0,0,1,.72f);if(!footer.isEmpty())label(c,footer,part(body,0,.80f,1,1),dp(16),t.muted);
        if(kind.equals("vertical")){
            quantity(c,display,unit,(data.height()<dp(100)?part(data,0,0,.78f,1):part(data,0,0,1,.34f)),(data.height()<dp(100)?data.height():data.height()*.34f)*1.35f,valueColor,t.muted);RectF track=data.height()<dp(100)?part(data,.85f,.05f,.98f,.95f):part(data,.30f,.42f,.70f,1);p.setColor(t.raised);c.drawRoundRect(track,dp(4),dp(4),p);if(known){p.setColor(accent);RectF fill=new RectF(track);fill.top=fill.bottom-fill.height()*fraction;c.drawRoundRect(fill,dp(4),dp(4),p);}
        }else if(kind.equals("segments")){
            quantity(c,display,unit,part(data,0,0,1,data.height()<dp(100)?.72f:.58f),data.height()*(data.height()<dp(100)?.72f:.58f)*1.35f,valueColor,t.muted);RectF bars=part(data,0,data.height()<dp(100)?.83f:.69f,1,1);int count=Math.min(20,Math.max(3,(int)(bars.width()/Math.max(1,dp(4)))));float gap=Math.min(dp(2),bars.width()/(count*4)),cw=(bars.width()-(count-1)*gap)/count;for(int n=0;n<count;n++){p.setColor(known&&n<count*fraction?accent:t.raised);float left=bars.left+n*(cw+gap);c.drawRect(left,bars.bottom-bars.height()*(.40f+.60f*n/Math.max(1,count-1)),left+cw,bars.bottom,p);}
        }else if(kind.equals("bar")){
            quantity(c,display,unit,part(data,0,0,1,.73f),data.height()*.73f*1.35f,valueColor,t.muted);RectF track=part(data,0,.85f,1,.98f);p.setColor(t.raised);c.drawRoundRect(track,dp(3),dp(3),p);if(known){p.setColor(accent);RectF fill=new RectF(track);fill.right=fill.left+fill.width()*fraction;c.drawRoundRect(fill,dp(3),dp(3),p);}
        }else quantity(c,display,unit,data,data.height()*1.35f,valueColor,t.muted);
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
