package com.fensoft.canoramapoc;

import org.json.*;

/** Sender-side UI generation. Receiver only executes the resulting primitives. */
final class Demo {
    static final UiViewport DEFAULT=new UiViewport(0,800,400);
    static final class Layout {
        final float w,h,m,font,buttonH,buttonsY,d,cx,cy,infoX,valueY,valueSize,hintY,barY,barW;
        final boolean tall;
        Layout(UiViewport v) {
            w=v.width;h=v.height;tall=w<h*1.25f;
            m=Math.min(w,h)*.035f;font=Math.max(14,Math.min(48,Math.min(w/30,h/18)));
            buttonH=Math.max(28,Math.min(64,h*.11f));
            buttonsY=h-font*1.4f-m-(tall?3*buttonH+2*m*.6f:buttonH);
            float header=m+font*2.7f;
            d=Math.max(12,Math.min(w*(tall?.72f:.40f),(buttonsY-header-2*m)*(tall?.5f:1)));
            cx=tall?w/2:m+d/2;cy=header+d/2;
            infoX=tall?m:w*.45f;
            valueSize=Math.max(12,Math.min(96,Math.min((w-infoX-m)/5,h*(tall?.09f:.14f))));
            valueY=tall?header+d+valueSize*1.05f:header+d*.64f;
            hintY=valueY+font*1.5f;barY=hintY+font*.8f;barW=w-infoX-m;
        }
        float bx(int i) { return tall?m:m+i*((w-2*m)/3); }
        float by(int i) { return tall?buttonsY+i*(buttonH+m*.6f):buttonsY; }
        float bw() { return tall?w-2*m:(w-4*m)/3; }
    }
    private static JSONObject primitive(String id,String type,String color) throws JSONException { return new JSONObject().put("id",id).put("type",type).put("color",color); }
    private static JSONObject rect(String id,float x,float y,float w,float h,String color) throws JSONException { return primitive(id,"rect",color).put("x",x).put("y",y).put("w",w).put("h",h); }
    private static JSONObject text(String id,float x,float y,float size,String value,String color) throws JSONException { return primitive(id,"text",color).put("x",x).put("y",y).put("size",size).put("text",value); }
    private static JSONObject arc(String id,Layout l,float sweep,String color) throws JSONException { return primitive(id,"arc",color).put("x",l.cx-l.d/2).put("y",l.cy-l.d/2).put("w",l.d).put("h",l.d).put("start",135).put("sweep",sweep).put("stroke",Math.max(3,l.d*.06f)); }
    static JSONArray actions(boolean paused,boolean extra) throws JSONException {
        JSONArray a=new JSONArray().put(new JSONObject().put("id","pause").put("title",paused?SecondaryI18n.t("Reprendre"):SecondaryI18n.t("Pause")))
            .put(new JSONObject().put("id","more").put("title",extra?SecondaryI18n.t("Retirer Reset"):SecondaryI18n.t("Ajouter Reset")));
        if(extra)a.put(new JSONObject().put("id","reset").put("title",SecondaryI18n.t("Reset"))); return a;
    }
    static String scene() throws JSONException { return scene(DEFAULT,0,false,false,SecondaryI18n.t("Choisir un bouton")); }
    static String scene(UiViewport v,int tick,boolean paused,boolean extra,String lastEvent) throws JSONException {
        Layout l=new Layout(v); JSONArray items=new JSONArray();
        items.put(rect("bg",0,0,l.w,l.h,"#182536"));
        items.put(text("title",l.m,l.m+l.font,l.font,"CANorama 0.7 / "+v.width+"x"+v.height,"#FFFFFF"));
        items.put(text("demo",l.infoX,l.m+l.font*2.2f,l.font*.8f,SecondaryI18n.t("DONNEES SIMULEES"),"#FFCC66"));
        double value=value(tick),angle=angle(value);
        items.put(arc("track",l,270,"#34465C"));items.put(arc("gauge",l,(float)(270*value/130),"#53DBAD"));
        items.put(primitive("needle","line","#FFFFFF").put("x",l.cx).put("y",l.cy).put("x2",l.cx+l.d*.425*Math.cos(angle)).put("y2",l.cy+l.d*.425*Math.sin(angle)).put("stroke",Math.max(2,l.d*.02f)));
        items.put(text("value",l.infoX,l.valueY,l.valueSize,Math.round(value)+" km/h","#53DBAD"));
        items.put(text("hint",l.infoX,l.hintY,l.font*.7f,(paused?SecondaryI18n.t("PAUSE / "):"")+SecondaryI18n.event(lastEvent),"#B3C5DA"));
        items.put(rect("bar",l.infoX,l.barY,(float)(l.barW*value/130),Math.max(4,l.font*.5f),"#53DBAD"));
        String[] ids={"pause","reset","more"},labels={paused?SecondaryI18n.t("Reprise"):SecondaryI18n.t("Pause"),SecondaryI18n.t("Reset"),extra?SecondaryI18n.t("- Reset"):SecondaryI18n.t("+ Reset")},colors={"#236D59","#304D77","#63467A"};
        for(int i=0;i<3;i++) {
            items.put(rect(ids[i]+"Button",l.bx(i),l.by(i),l.bw(),l.buttonH,colors[i]).put("action",ids[i]));
            items.put(text(ids[i]+"Label",l.bx(i)+l.m,l.by(i)+l.buttonH*.68f,Math.min(l.font*1.15f,(l.bw()-2*l.m)/Math.max(7,labels[i].length()*.65f)),labels[i],"#FFFFFF"));
        }
        return new JSONObject().put("v",1).put("seq",0).put("op","scene").put("width",v.width).put("height",v.height).put("viewportId",v.id).put("items",items).put("actions",actions(paused,extra)).toString();
    }
    private static double value(int tick) { return 65+55*Math.sin(tick/22.0); }
    private static double angle(double value) { return Math.toRadians(135+270*value/130); }
    static String patch(long seq,int tick,boolean paused) throws JSONException { return patch(seq,tick,paused,false,""); }
    static String patch(long seq,int tick,boolean paused,boolean extra,String event) throws JSONException { return patch(seq,tick,paused,extra,event,DEFAULT); }
    static String patch(long seq,int tick,boolean paused,boolean extra,String event,UiViewport v) throws JSONException {
        Layout l=new Layout(v);double value=value(tick),angle=angle(value);JSONArray items=new JSONArray();
        items.put(new JSONObject().put("id","value").put("text",Math.round(value)+" km/h"));
        items.put(new JSONObject().put("id","gauge").put("sweep",270*value/130));
        items.put(new JSONObject().put("id","needle").put("x2",l.cx+l.d*.425*Math.cos(angle)).put("y2",l.cy+l.d*.425*Math.sin(angle)));
        items.put(new JSONObject().put("id","bar").put("w",l.barW*value/130));
        items.put(new JSONObject().put("id","hint").put("text",(paused?SecondaryI18n.t("PAUSE / "):"")+SecondaryI18n.event(event)));
        items.put(new JSONObject().put("id","pauseLabel").put("text",paused?SecondaryI18n.t("Reprise"):SecondaryI18n.t("Pause")));
        items.put(new JSONObject().put("id","moreLabel").put("text",extra?SecondaryI18n.t("- Reset"):SecondaryI18n.t("+ Reset")));
        return new JSONObject().put("v",1).put("seq",seq).put("viewportId",v.id).put("op","patch").put("items",items).put("actions",actions(paused,extra)).toString();
    }
}
