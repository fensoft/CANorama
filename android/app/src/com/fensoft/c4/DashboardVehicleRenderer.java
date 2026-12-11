package com.fensoft.c4;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Read-only vector instruments for the C4's composite CAN channels. */
final class DashboardVehicleRenderer {
    private static final int ALERT=0xffef6268;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float fontDensity;
    private float drawingScale=1;
    private final Map<String,ArrayDeque<Point>> history=new HashMap<>();
    private long revision=Long.MIN_VALUE;
    private boolean demo;
    private String identity="";
    private Canvas c;
    private DashboardLayout.Item item;
    private DashboardValues snapshot;
    private C4Widgets.Panel data;
    private DashboardThemes.Palette theme;
    private int accent;
    private static final class Point { final long time; final double value; Point(long t,double v){time=t;value=v;} }

    DashboardVehicleRenderer(){this(1);}
    DashboardVehicleRenderer(float fontDensity){this.fontDensity=fontDensity>0&&!Float.isNaN(fontDensity)&&!Float.isInfinite(fontDensity)?fontDensity:1;}

    void clear(){history.clear();identity="";revision=Long.MIN_VALUE;}

    void update(DashboardLayout.Item i,DashboardValues values){
        if(i==null||values==null){clear();return;}
        String id=i.id+":"+i.type;
        boolean example=values.example!=null;
        if(revision!=values.revision||demo!=example||!identity.equals(id))history.clear();
        revision=values.revision;demo=example;identity=id;
        C4Widgets.Panel panel=values.panel(i);
        if(i.type.equals("engineTemperatures")){channel("coolant",panel.value("coolant"),values.now);channel("oil",panel.value("oil"),values.now);}
        else if(i.type.equals("ecuVoltage"))channel("voltage",panel.value("voltage"),values.now);
    }
    private void channel(String key,double value,long now){
        if(!demo){sample(key,value,now);return;}
        if(!finite(value)){history.remove(key);return;}ArrayDeque<Point> points=new ArrayDeque<>();double[] shape={-.9,-.7,-.8,-.4,-.3,-.45,-.1,.1,-.05,0};double span=key.equals("voltage")?.8:8;
        for(int n=0;n<shape.length;n++)points.add(new Point(now-300000+n*300000L/(shape.length-1),value+span*shape[n]));history.put(key,points);
    }

    private void sample(String key,double value,long now){
        if(!finite(value)){history.remove(key);return;}
        ArrayDeque<Point> points=history.get(key);
        if(points==null){points=new ArrayDeque<>();history.put(key,points);}
        while(!points.isEmpty()&&now-points.peekFirst().time>300000)points.removeFirst();
        if(points.isEmpty()||now-points.peekLast().time>=450)points.addLast(new Point(now,value));
        while(points.size()>600)points.removeFirst();
    }

    void draw(Canvas canvas,DashboardLayout.Item i,DashboardValues values,float w,float h,DashboardThemes.Palette palette,int color){
        if(canvas==null||i==null||w<=0||h<=0)return;
        c=canvas;item=i;snapshot=values;data=values==null?null:values.panel(i);theme=palette==null?DashboardThemes.LEGACY:palette;accent=color;
        drawingScale=1;
        // The shared tile now supplies its measured content rectangle below the title.
        float pad=Math.min(12,Math.min(w,h)*.04f),top=pad,bottom=h-pad;
        // Catalogue miniatures and small grid cells cannot carry a full schematic.
        // Lay their essential readings into independent physical slots instead.
        boolean climateFits=i.type.equals("dualClimate")&&w>=350*fontDensity&&h>=140*fontDensity;
        if(!climateFits&&(w<300*fontDensity||h<220*fontDensity)||i.title==null||i.title.isEmpty()){
            compact(pad,top,w-pad,bottom);return;
        }
        float scale=Math.min((w-2*pad)/1000f,(bottom-top)/600f);
        if(scale<=0)return;
        drawingScale=scale;
        int save=c.save();
        c.clipRect(pad,top,w-pad,bottom);
        c.translate((w-1000*scale)/2,top+(bottom-top-600*scale)/2);c.scale(scale,scale);
        if(data==null||!data.available())text(I18n.t("Données indisponibles"),500,320,58,940,theme.muted);
        else switch(i.type){
            case "openings":openings();break;
            case "exteriorLights":lights();break;
            case "dualClimate":climate();break;
            case "cruiseControl":cruise();break;
            case "tyres":tyres();break;
            case "maintenance":maintenance();break;
            case "engineTemperatures":temperatures();break;
            case "fuelRange":fuel();break;
            case "seatbelts":belts();break;
            case "gearbox":gearbox();break;
            case "ecuVoltage":voltage();break;
            case "acDiagnostics":airConditioning();break;
            default:text(I18n.t("Données indisponibles"),500,320,58,940,theme.muted);
        }
        c.restoreToCount(save);
    }

    private static boolean finite(double v){return DashboardLayout.finite(v);}
    private double v(String key){return data.value(key);}
    private int precision(String key){return item.autoPrecision&&snapshot!=null?snapshot.precision(item.inputs.get(key),item.decimals):item.decimals;}
    private String number(String key){return I18n.number(v(key),precision(key));}
    private int textColor(String key,int known){return "—".equals(data.text(key))?theme.muted:known;}
    private String quantity(String key){String unit=C4Widgets.unit(item.type,key);return number(key)+(finite(v(key))&&!unit.isEmpty()?" "+unit:"");}
    private int stateColor(String key,boolean alert){double value=v(key);return !finite(value)?theme.muted:value==1?(alert?ALERT:accent):theme.muted;}
    private void compact(float l,float t,float r,float b){
        String[] rows;int[] colors;
        if(data==null||!data.available()){rows=new String[]{I18n.t("Données"),"indisponibles"};colors=new int[]{theme.muted,theme.muted};}
        else{
            colors=new int[]{accent,accent,theme.muted};
            switch(item.type){
                case "openings":
                    rows=countRows(I18n.t("Ouverts"),item.doors==3?new String[]{"frontLeft","frontRight","trunk","bonnet","fuelCap"}:new String[]{"frontLeft","frontRight","rearLeft","rearRight","trunk","bonnet","fuelCap"});colors[0]=countActive(item.doors==3?new String[]{"frontLeft","frontRight","trunk","bonnet","fuelCap"}:new String[]{"frontLeft","frontRight","rearLeft","rearRight","trunk","bonnet","fuelCap"})>0?ALERT:accent;colors[1]=theme.muted;break;
                case "exteriorLights":rows=countRows(I18n.t("Allumés"),new String[]{"sidelights","lowBeam","fullBeam","frontFog","rearFog","leftTurn","rightTurn","warnings"});colors[1]=theme.muted;break;
                case "dualClimate":rows=new String[]{"G "+temperatureText("leftTemp","left"),"D "+temperatureText("rightTemp","right"),"Vent. "+number("fanLevel")};break;
                case "cruiseControl":rows=new String[]{quantity("speed"),I18n.t(data.text("function")),I18n.t(data.text("state"))};break;
                case "tyres":rows=new String[]{"AV "+number("frontLeft")+" / "+number("frontRight"),"AR "+number("rearLeft")+" / "+number("rearRight"),"bar · alerte "+(finite(v("alert"))?(v("alert")==1?"oui":"non"):"—")};if(v("alert")==1)colors[0]=colors[1]=ALERT;break;
                case "maintenance":rows=new String[]{quantity("signedDistance"),quantity("signedDays"),I18n.t(data.text("status"))};if(v("distanceSign")==1||v("daysSign")==1)colors[0]=colors[1]=colors[2]=ALERT;break;
                case "engineTemperatures":rows=new String[]{"Eau "+quantity("coolant"),"Huile "+quantity("oil")};break;
                case "fuelRange":rows=new String[]{quantity("level"),quantity("range"),I18n.t("Réserve ")+(finite(v("reserve"))?(v("reserve")==1?"oui":"non"):"—")};if(v("reserve")==1)colors[2]=ALERT;break;
                case "seatbelts":{String[] keys={"frontLeft","frontRight","rearLeft","rearCenter","rearRight"};rows=countRows(I18n.t("Alertes"),keys);if(countActive(keys)>0)colors[0]=ALERT;colors[1]=theme.muted;break;}
                case "gearbox":rows=new String[]{I18n.t(data.text("gear")),I18n.t(data.text("mode")),I18n.t(data.text("kind"))};break;
                case "ecuVoltage":rows=new String[]{quantity("voltage"),I18n.t("Calculateur freinage")};break;
                case "acDiagnostics":rows=new String[]{quantity("pressure"),quantity("evaporator"),"A/C "+(finite(v("compressorOn"))?(v("compressorOn")==1?"ON":"OFF"):"—")};break;
                default:rows=new String[]{I18n.t("Données"),"indisponibles"};colors=new int[]{theme.muted,theme.muted};
            }
        }
        float slot=(b-t)/rows.length;
        for(int j=0;j<rows.length;j++){
            String s=rows[j];int color=s==null||s.equals("—")||s.contains("—")?theme.muted:colors[Math.min(j,colors.length-1)];
            slotText(s,l,t+j*slot,r,t+(j+1)*slot,j==0?22:17,color);
        }
    }
    private int countActive(String[] keys){int count=0;for(String key:keys)if(v(key)==1)count++;return count;}
    private String[] countRows(String label,String[] keys){int unknown=0;for(String key:keys)if(!finite(v(key)))unknown++;return new String[]{label+" "+countActive(keys),"Inconnus "+unknown};}
    private void slotText(String s,float l,float t,float r,float b,float preferredSp,int color){
        if(s==null||s.isEmpty())s="—";
        float inset=Math.min(2*fontDensity,Math.min(r-l,b-t)*.08f),width=Math.max(.1f,r-l-2*inset),height=Math.max(.1f,b-t-2*inset);
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTypeface(android.graphics.Typeface.DEFAULT);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(preferredSp*fontDensity);
        int separator=s.lastIndexOf(' ');
        if(separator>0&&s.substring(0,separator).matches("-?[0-9]+(?:,[0-9]+)?")&&java.util.Arrays.asList("°C","V","bar","kPa","km","km/h","%","j").contains(s.substring(separator+1))){
            quantityText(s.substring(0,separator),s.substring(separator+1),(l+r)/2,(t+b)/2,width,height,p.getTextSize(),color);return;
        }
        Paint.FontMetrics fm=p.getFontMetrics();float measured=p.measureText(s),fit=Math.min(1,Math.min(width/Math.max(.1f,measured),height/Math.max(.1f,fm.bottom-fm.top)));
        p.setTextSize(p.getTextSize()*fit);fm=p.getFontMetrics();
        c.drawText(s,(l+r)/2,(t+b-fm.top-fm.bottom)/2,p);
    }
    private void text(String s,float x,float y,float size,float width,int color){
        if(s==null||s.isEmpty())s="—";
        // Fixed schematic slots scale together; never inject physical font floors here.
        // Small/short layouts use compact(), whose rows fit both FontMetrics and width.
        float readable=size;
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTypeface(android.graphics.Typeface.DEFAULT);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(readable);
        int separator=s.lastIndexOf(' ');
        if(separator>0&&s.substring(0,separator).matches("-?[0-9]+(?:,[0-9]+)?")&&java.util.Arrays.asList("°C","V","bar","kPa","km","km/h","%","j").contains(s.substring(separator+1))){
            Paint.FontMetrics fm=p.getFontMetrics();quantityText(s.substring(0,separator),s.substring(separator+1),x,y,width,fm.bottom-fm.top,readable,color);return;
        }
        float measured=p.measureText(s);if(measured>width&&measured>0)p.setTextSize(readable*width/measured);
        c.drawText(s,x,y-(p.ascent()+p.descent())/2,p);
    }
    /** Fit final hinted ink, not pre-scale advances; units have a physical two-pixel gutter. */
    private void quantityText(String number,String unit,float x,float y,float width,float height,float size,int color){
        Rect numeric=new Rect(),suffix=new Rect();float gap=2/Math.max(.0001f,drawingScale),groupWidth=0,inkTop=0,inkBottom=0;
        p.setTextAlign(Paint.Align.LEFT);
        for(int pass=0;pass<16;pass++){
            p.setTextSize(size);p.getTextBounds(number,0,number.length(),numeric);
            p.setTextSize(size*.58f);p.getTextBounds(unit,0,unit.length(),suffix);
            groupWidth=numeric.width()+gap+suffix.width();inkTop=Math.min(numeric.top,suffix.top);inkBottom=Math.max(numeric.bottom,suffix.bottom);
            float fit=Math.min(width/Math.max(.1f,groupWidth),height/Math.max(.1f,inkBottom-inkTop));
            if(fit>=1||pass==15)break;
            size*=Math.min(.95f,fit*.98f);
        }
        float left=x-groupWidth/2,baseline=y-(inkTop+inkBottom)/2;
        p.setTextSize(size);p.setColor(color);c.drawText(number,left-numeric.left,baseline,p);
        p.setTextSize(size*.58f);p.setColor(theme.muted);c.drawText(unit,left+numeric.width()+gap-suffix.left,baseline,p);
    }
    private void line(float x,float y,float xx,float yy,int color,float stroke){p.setColor(color);p.setStrokeWidth(stroke);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(x,y,xx,yy,p);}
    private void box(float l,float t,float r,float b,float radius,int color,boolean fill){p.setColor(color);p.setStrokeWidth(6);p.setStyle(fill?Paint.Style.FILL:Paint.Style.STROKE);c.drawRoundRect(new RectF(l,t,r,b),radius,radius,p);}
    private void circle(float x,float y,float r,int color,boolean fill){p.setColor(color);p.setStrokeWidth(6);p.setStyle(fill?Paint.Style.FILL:Paint.Style.STROKE);c.drawCircle(x,y,r,p);}
    private void chip(String label,String key,float x,float y,float width,boolean alarm){
        float halfHeight=35;
        box(x-width/2,y-halfHeight,x+width/2,y+halfHeight,17,theme.raised,true);
        circle(x-width/2+27,y,8,stateColor(key,alarm),true);
        String suffix=!finite(v(key))?" —":"";
        text(label+suffix,x+10,y,31,width-58,stateColor(key,alarm));
    }
    private void field(String label,String key,float x,float y,float width,float size){text(label,x,y,32,width,theme.muted);text(quantity(key),x,y+110,size,width,finite(v(key))?accent:theme.muted);}
    private void car(float x,float y,float width,float height){
        box(x-width/2,y-height/2,x+width/2,y+height/2,width*.28f,theme.raised,true);
        box(x-width/2,y-height/2,x+width/2,y+height/2,width*.28f,theme.muted,false);
        box(x-width*.34f,y-height*.28f,x+width*.34f,y+height*.24f,22,theme.surface,true);
        line(x-width*.29f,y-height*.22f,x+width*.29f,y-height*.22f,theme.muted,5);
        line(x-width*.29f,y+height*.19f,x+width*.29f,y+height*.19f,theme.muted,5);
        for(int side:new int[]{-1,1})for(int end:new int[]{-1,1})box(x+side*width*.52f-12,y+end*height*.28f-34,x+side*width*.52f+12,y+end*height*.28f+34,8,theme.muted,true);
    }

    private void openings(){
        car(500,290,240,450);
        door("frontLeft",true,205);door("frontRight",false,205);
        if(item.doors!=3){door("rearLeft",true,335);door("rearRight",false,335);}
        flap("bonnet",70,true);flap("trunk",510,false);
        circle(650,417,13,stateColor("fuelCap",true),finite(v("fuelCap"))&&v("fuelCap")==1);
        text(I18n.t("Trappe · ")+openingState("fuelCap"),790,422,30,260,stateColor("fuelCap",true));
        text(I18n.t("Rouge : ouvert · — : inconnu"),500,574,30,940,theme.muted);
    }
    private String openingState(String key){return !finite(v(key))?"—":v(key)==1?I18n.t("Ouvert"):I18n.t("Fermé");}
    private void door(String key,boolean left,float y){
        float hinge=left?380:620,tip=left?292:708;boolean open=finite(v(key))&&v(key)==1;
        line(hinge,y-48,open?tip:hinge,y+42,stateColor(key,true),11);
        text(openingState(key),left?175:825,y,32,260,stateColor(key,true));
    }
    private void flap(String key,float y,boolean front){
        int color=stateColor(key,true);boolean open=finite(v(key))&&v(key)==1;
        line(426,y,574,y,color,10);if(open){line(426,y,450,y+(front?-32:32),color,6);line(574,y,550,y+(front?-32:32),color,6);}
        text((front?I18n.t("Capot"):I18n.t("Coffre"))+" · "+openingState(key),front?205:790,y,30,300,color);
    }

    private void lights(){
        car(500,230,190,340);
        beam("lowBeam",382,74,-1);beam("lowBeam",618,74,1);
        beam("rearFog",382,390,-1);beam("rearFog",618,390,1);
        String[] keys={"sidelights","lowBeam","fullBeam","frontFog","rearFog","leftTurn","rightTurn","warnings"};
        String[] labels={I18n.t("Position"),I18n.t("Croisement"),I18n.t("Route"),I18n.t("AB avant"),I18n.t("AB arrière"),I18n.t("Cligno G"),I18n.t("Cligno D"),I18n.t("Warnings")};
        for(int j=0;j<keys.length;j++)chip(labels[j],keys[j],j%2==0?207:793,65+(j/2)*139,375,keys[j].equals("warnings"));
    }
    private void beam(String key,float x,float y,int direction){int color=stateColor(key,false);for(int j=0;j<3;j++)line(x,y+j*20,x+direction*55,y-15+j*20,color,5);}

    private String temperatureText(String key,String textKey){String s=data.text(textKey);return "LO".equals(s)||"HI".equals(s)||"Local".equals(s)?s:quantity(key);}
    private int temperatureColor(String key,String textKey){return "—".equals(temperatureText(key,textKey))?theme.muted:accent;}
    private void climate(){
        text(I18n.t("GAUCHE"),245,43,34,400,theme.muted);text(I18n.t("DROITE"),755,43,34,400,theme.muted);
        text(temperatureText("leftTemp","left"),245,144,106,450,temperatureColor("leftTemp","left"));
        text(temperatureText("rightTemp","right"),755,144,106,450,temperatureColor("rightTemp","right"));
        line(500,35,500,206,theme.raised,4);
        double fan=v("fanLevel");text(I18n.t("Ventilation")+(!finite(fan)?" —":""),150,263,31,280,theme.muted);
        for(int j=0;j<8;j++)box(315+j*78,245,371+j*78,286,9,finite(fan)&&fan>j?accent:theme.raised,true);
        String[] keys={"auto","dual","recirc","visibility","rearHeated","compressorOn"};String[] labels={"AUTO","DUAL",I18n.t("Recyclage"),I18n.t("Désemb."),I18n.t("Lunette"),"A/C"};
        for(int j=0;j<6;j++)chip(labels[j],keys[j],175+(j%3)*325,375+(j/3)*117,300,false);
    }

    private void cruise(){
        text(I18n.t(data.text("function")),500,52,48,940,textColor("function",theme.text));
        text(quantity("speed"),500,270,190,900,finite(v("speed"))?accent:theme.muted);
        box(105,438,895,550,28,theme.raised,true);text(I18n.t(data.text("state")),500,494,51,740,textColor("state",v("state")==7?ALERT:theme.text));
    }

    private void tyres(){
        car(500,268,220,400);
        String[] keys={"frontLeft","frontRight","rearLeft","rearRight"};String[] labels={I18n.t("Avant G"),I18n.t("Avant D"),I18n.t("Arrière G"),I18n.t("Arrière D")};
        boolean alert=finite(v("alert"))&&v("alert")==1;
        for(int j=0;j<4;j++){float x=j%2==0?185:815,y=j<2?135:363;text(labels[j],x,y-68,29,310,theme.muted);text(quantity(keys[j]),x,y+24,61,320,!finite(v(keys[j]))?theme.muted:alert?ALERT:accent);}
        chip(I18n.t("Alerte au démarrage"),"alert",500,551,650,true);
    }

    private void maintenance(){
        String status=I18n.t(data.text("status"));boolean overdue=v("distanceSign")==1||v("daysSign")==1;
        int color=overdue?ALERT:accent;
        circle(115,100,54,overdue?ALERT:theme.muted,false);text(overdue?"!":"↗",115,100,72,80,color);
        text(status,585,100,51,740,textColor("status",overdue?ALERT:theme.text));
        text(I18n.t("Distance"),270,237,33,430,theme.muted);text(quantity("signedDistance"),270,322,76,460,finite(v("signedDistance"))?color:theme.muted);
        text(I18n.t("Échéance"),755,237,33,430,theme.muted);text(quantity("signedDays"),755,322,76,440,finite(v("signedDays"))?color:theme.muted);
        text(I18n.t("Échéance d’entretien"),500,502,36,900,theme.muted);
    }

    private void temperatures(){
        gauge(I18n.t("Eau"),"coolant",255,accent);gauge(I18n.t("Huile"),"oil",745,theme.text);
        spark("coolant",40,390,480,500,accent);spark("oil",520,390,960,500,theme.text);
        minmax("coolant",255,557,450,accent);minmax("oil",745,557,450,theme.text);
    }
    private void gauge(String label,String key,float x,int color){
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(19);p.setStrokeCap(Paint.Cap.ROUND);p.setColor(theme.raised);RectF arc=new RectF(x-175,45,x+175,395);c.drawArc(arc,150,240,false,p);
        double value=v(key);if(finite(value)){p.setColor(color);c.drawArc(arc,150,(float)(240*Math.max(0,Math.min(1,(value+40)/200))),false,p);}
        text(label,x,158,39,340,theme.muted);text(quantity(key),x,246,73,390,finite(value)?color:theme.muted);
    }
    private void spark(String key,float l,float t,float r,float b,int color){
        box(l,t,r,b,12,theme.raised,true);ArrayDeque<Point> points=history.get(key);
        if(points==null||points.isEmpty()){text("—",(l+r)/2,(t+b)/2,35,r-l,theme.muted);return;}
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;for(Point point:points){min=Math.min(min,point.value);max=Math.max(max,point.value);}
        double span=max-min;if(span==0)span=1;
        long start=points.peekFirst().time,end=points.peekLast().time;Path path=new Path();boolean first=true;
        for(Point point:points){float x=end==start?(l+r)/2:l+12+(r-l-24)*(point.time-start)/(float)(end-start);float y=(float)(b-12-(b-t-24)*(point.value-min)/span);if(max==min)y=(t+b)/2;if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(color);c.drawPath(path,p);
        if(points.size()==1)circle((l+r)/2,(t+b)/2,5,color,true);
    }
    private void minmax(String key,float x,float y,float width,int color){
        ArrayDeque<Point> points=history.get(key);double min=Double.NaN,max=Double.NaN;
        if(points!=null)for(Point point:points){min=!finite(min)?point.value:Math.min(min,point.value);max=!finite(max)?point.value:Math.max(max,point.value);}
        String unit=C4Widgets.unit(item.type,key);text(I18n.t("Min ")+I18n.number(min,precision(key))+I18n.t(" · Max ")+I18n.number(max,precision(key))+(finite(min)?" "+unit:""),x,y,30,width,finite(min)?color:theme.muted);
    }

    private void fuel(){
        double level=v("level");text(I18n.t("Carburant"),230,60,37,390,theme.muted);text(quantity("level"),230,173,85,420,finite(level)?accent:theme.muted);
        box(65,274,395,330,16,theme.raised,true);if(finite(level))box(65,274,65+(float)Math.max(0,Math.min(100,level))*3.3f,330,16,accent,true);
        text(I18n.t("Autonomie"),730,60,37,470,theme.muted);text(quantity("range"),730,224,112,470,finite(v("range"))?accent:theme.muted);
        chip(I18n.t("Réserve"),"reserve",500,490,800,true);
    }

    private void belts(){
        String[] keys={"frontLeft","frontRight","rearLeft","rearCenter","rearRight"};String[] labels={I18n.t("Avant G"),I18n.t("Avant D"),I18n.t("Arrière G"),I18n.t("Centre"),I18n.t("Arrière D")};
        for(int j=0;j<5;j++){
            float x=j<2?315+j*370:190+(j-2)*310,y=j<2?90:365;String key=keys[j];int color=stateColor(key,true);
            box(x-66,y-55,x+66,y+58,24,theme.raised,true);box(x-43,y-92,x+43,y-50,18,color,false);line(x-48,y-37,x+48,y+42,color,9);
            double blink=v(key+I18n.t("Blink"));if(finite(blink)&&blink==1)box(x-78,y-104,x+78,y+70,28,ALERT,false);
            text(labels[j],x,y+98,28,280,theme.muted);text(!finite(v(key))?"—":v(key)==1?I18n.t("ALERTE"):I18n.t("Sans alerte"),x,y+150,29,280,color);
        }
        text(I18n.t("État d’alerte · occupation non déduite"),500,575,27,940,theme.muted);
    }

    private void gearbox(){
        text(I18n.t(data.text("kind")),500,53,40,940,theme.muted);
        text(I18n.t(data.text("gear")),500,257,220,900,textColor("gear",theme.text));
        text(I18n.t(data.text("mode")),500,457,53,920,textColor("mode",accent));
        if(finite(v("blink"))&&v("blink")==1){line(260,405,740,405,accent,7);text(I18n.t("Clignotement signalé"),500,557,29,900,theme.muted);}
    }

    private void voltage(){
        text(quantity("voltage"),500,151,154,940,finite(v("voltage"))?accent:theme.muted);
        text(I18n.t("Mesure calculateur de freinage"),500,281,34,920,theme.muted);
        spark("voltage",35,355,965,495,accent);minmax("voltage",500,557,930,accent);
    }

    private void airConditioning(){
        field(I18n.t("Pression réfrigérant"),"pressure",250,85,455,84);field(I18n.t("Évaporateur"),"evaporator",750,85,455,84);
        line(500,45,500,281,theme.raised,4);
        chip(I18n.t("Compresseur"),"compressorOn",255,400,455,false);chip(I18n.t("Lunette chauff."),"rearHeated",745,400,455,false);
        text(I18n.t("Diagnostic climatisation"),500,550,34,940,theme.muted);
    }
}
