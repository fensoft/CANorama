package com.fensoft.canoramapoc;

import android.graphics.*;
import org.json.*;
import java.util.*;

/** Small retained scene. A complete packet is validated before it becomes visible. */
final class Scene {
    final LinkedHashMap<String, JSONObject> items;
    final long seq;
    final List<RemoteAction> actions;
    final String actionsSignature;
    final boolean hasCompactLayout;
    final int width,height;
    final long viewportId;
    static final class RemoteAction {
        final String id,title;
        RemoteAction(String id,String title) { this.id=id; this.title=title; }
    }
    Scene() { this(new LinkedHashMap<>(), -1, Collections.emptyList(),800,400,0); }
    private Scene(LinkedHashMap<String, JSONObject> items, long seq,List<RemoteAction> actions,int width,int height,long viewportId) {
        this.items=items; this.seq=seq; this.actions=Collections.unmodifiableList(actions);
        this.width=width;this.height=height;this.viewportId=viewportId;
        boolean compact=false; for(JSONObject o:items.values())if(o.has("compact")){compact=true;break;} hasCompactLayout=compact;
        JSONArray signature=new JSONArray();
        for(RemoteAction a:actions)signature.put(new JSONArray().put(a.id).put(a.title));
        actionsSignature=signature.toString();
    }
    private static List<RemoteAction> parseActions(JSONArray array) throws JSONException {
        // The fixed application icon occupies the fourth slot in Android Auto.
        if(array.length()>3)throw new JSONException(SecondaryI18n.t("Maximum 3 actions distantes"));
        ArrayList<RemoteAction> result=new ArrayList<>(); HashSet<String> ids=new HashSet<>();
        for(int i=0;i<array.length();i++) {
            JSONObject o=array.getJSONObject(i); String id=o.getString("id"),title=o.getString("title");
            if(!validAction(id)||title.trim().isEmpty()||title.length()>32||!ids.add(id))throw new JSONException(SecondaryI18n.t("Action invalide"));
            result.add(new RemoteAction(id,title));
        }
        return result;
    }
    static boolean validAction(String id) { return id.matches("[A-Za-z0-9_.-]{1,48}"); }
    Scene apply(String line) throws JSONException {
        JSONObject packet=new JSONObject(line);
        if(packet.getInt("v")!=1) throw new JSONException(SecondaryI18n.t("Version inconnue"));
        String op=packet.getString("op");
        boolean reset="scene".equals(op);
        if(!reset&&!"patch".equals(op)&&!"actions".equals(op)) throw new JSONException(SecondaryI18n.t("Opération inconnue"));
        long nextSeq=packet.getLong("seq");
        if(!reset && (seq<0 || nextSeq!=seq+1)) throw new JSONException(SecondaryI18n.t("Séquence interrompue : reconnecter"));
        int nextWidth=reset?packet.optInt("width",800):width,nextHeight=reset?packet.optInt("height",400):height;
        long nextViewport=packet.optLong("viewportId",reset?0:viewportId);
        try { new UiViewport(nextViewport,nextWidth,nextHeight); }catch(IllegalArgumentException e){throw new JSONException(e.getMessage());}
        if(!reset&&nextViewport!=viewportId)throw new JSONException(SecondaryI18n.t("Patch d'une autre UI"));
        if("actions".equals(op))return new Scene(items,nextSeq,parseActions(packet.getJSONArray("items")),width,height,viewportId);
        List<RemoteAction> nextActions=packet.has("actions")?parseActions(packet.getJSONArray("actions")):(reset?Collections.emptyList():actions);
        LinkedHashMap<String, JSONObject> next=new LinkedHashMap<>();
        if(!reset) for(Map.Entry<String,JSONObject> e:items.entrySet()) next.put(e.getKey(), new JSONObject(e.getValue().toString()));
        JSONArray changes=packet.getJSONArray("items");
        if(changes.length()>64) throw new JSONException(SecondaryI18n.t("Trop de primitives"));
        for(int i=0;i<changes.length();i++) {
            JSONObject change=changes.getJSONObject(i);
            String id=change.getString("id");
            if(id.length()>64) throw new JSONException(SecondaryI18n.t("ID trop long"));
            JSONObject merged=next.get(id);
            if(merged==null) {
                if(!reset) throw new JSONException(SecondaryI18n.t("Objet absent : ")+id);
                merged=new JSONObject();
            }
            Iterator<String> keys=change.keys();
            while(keys.hasNext()) {
                String key=keys.next();
                if("compact".equals(key)&&merged.has(key)) {
                    JSONObject layout=merged.getJSONObject(key),patch=change.getJSONObject(key);
                    Iterator<String> layoutKeys=patch.keys();
                    while(layoutKeys.hasNext()){String k=layoutKeys.next();layout.put(k,patch.get(k));}
                } else merged.put(key,change.get(key));
            }
            validate(merged);
            next.put(id,merged);
        }
        if(next.size()>64) throw new JSONException(SecondaryI18n.t("Scène trop grande"));
        return new Scene(next,nextSeq,nextActions,nextWidth,nextHeight,nextViewport);
    }
    private static void validate(JSONObject o) throws JSONException {
        if(o.has("compact")) {
            JSONObject compact=o.getJSONObject("compact");
            if(compact.has("compact")||compact.has("id")||compact.has("type")||compact.has("action"))throw new JSONException(SecondaryI18n.t("Disposition compacte invalide"));
            validate(withLayout(o,true));
        }
        String type=o.getString("type");
        if(o.has("action")&&(!"rect".equals(type)||!validAction(o.getString("action"))))throw new JSONException(SecondaryI18n.t("Zone cliquable invalide"));
        String[] fields;
        switch(type) {
            case "rect": fields=new String[]{"x","y","w","h"}; break;
            case "text": fields=new String[]{"x","y","size"};
                if(o.getString("text").length()>256) throw new JSONException(SecondaryI18n.t("Texte trop long")); break;
            case "line": fields=new String[]{"x","y","x2","y2","stroke"}; break;
            case "arc": fields=new String[]{"x","y","w","h","start","sweep","stroke"}; break;
            default: throw new JSONException(SecondaryI18n.t("Primitive inconnue : ")+type);
        }
        for(String key:fields) { double n=o.getDouble(key); if(Double.isNaN(n)||Double.isInfinite(n)||Math.abs(n)>10000) throw new JSONException(SecondaryI18n.t("Coordonnée invalide")); }
        if((o.has("w")&&o.getDouble("w")<0)||(o.has("h")&&o.getDouble("h")<0)||(o.has("stroke")&&o.getDouble("stroke")<=0)||(o.has("size")&&o.getDouble("size")<=0)) throw new JSONException(SecondaryI18n.t("Dimension invalide"));
        try { Color.parseColor(o.getString("color")); } catch(IllegalArgumentException e) { throw new JSONException(SecondaryI18n.t("Couleur invalide")); }
    }
    static boolean compact(Rect viewport) { return viewport.width()<viewport.height()*1.15f; }
    private static JSONObject withLayout(JSONObject original,boolean compact) throws JSONException {
        if(!compact||!original.has("compact"))return original;
        JSONObject merged=new JSONObject(original.toString()); JSONObject layout=merged.getJSONObject("compact"); merged.remove("compact");
        Iterator<String> keys=layout.keys(); while(keys.hasNext()){String k=keys.next();merged.put(k,layout.get(k));}
        return merged;
    }
    private JSONObject displayItem(JSONObject original,boolean compact) {
        try { return withLayout(original,compact); } catch(JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    String hitTest(float screenX,float screenY,Rect viewport) {
        return hitTest(screenX,screenY,viewport,false);
    }
    String hitTest(float screenX,float screenY,Rect viewport,boolean fill) {
        if(viewport.width()<=0||viewport.height()<=0||!viewport.contains((int)screenX,(int)screenY))return null;
        boolean narrow=hasCompactLayout&&compact(viewport); float worldW=narrow?400:width,worldH=narrow?600:height;
        float scale=Math.min(viewport.width()/worldW,viewport.height()/worldH);
        float sx=scale, sy=scale; // Preserve geometry while a replacement UI is pending.
        float x=(screenX-viewport.left-(viewport.width()-worldW*sx)/2)/sx;
        float y=(screenY-viewport.top-(viewport.height()-worldH*sy)/2)/sy;
        ArrayList<JSONObject> reverse=new ArrayList<>(items.values()); Collections.reverse(reverse);
        for(JSONObject original:reverse){JSONObject o=displayItem(original,narrow);if(o.has("action")&&x>=o.optDouble("x")&&x<o.optDouble("x")+o.optDouble("w")&&y>=o.optDouble("y")&&y<o.optDouble("y")+o.optDouble("h"))return o.optString("action");}
        return null;
    }
    void draw(Canvas canvas, Rect viewport, String status, boolean stale) {
        draw(canvas,viewport,status,stale,false);
    }
    void draw(Canvas canvas, Rect viewport, String status, boolean stale,boolean fill) {
        canvas.drawColor(Color.rgb(12,18,28));
        if(viewport.width()<=0||viewport.height()<=0) return;
        boolean narrow=hasCompactLayout&&compact(viewport); float worldW=narrow?400:width,worldH=narrow?600:height;
        float scale=Math.min(viewport.width()/worldW,viewport.height()/worldH);
        float sx=scale, sy=scale;
        int save=canvas.save();
        canvas.clipRect(viewport);
        canvas.translate(viewport.left+(viewport.width()-worldW*sx)/2,viewport.top+(viewport.height()-worldH*sy)/2);
        canvas.scale(sx,sy);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        for(JSONObject original:items.values()) {
            JSONObject o=displayItem(original,narrow);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.parseColor(o.optString("color")));
            float x=(float)o.optDouble("x"),y=(float)o.optDouble("y");
            switch(o.optString("type")) {
                case "rect": canvas.drawRect(x,y,x+(float)o.optDouble("w"),y+(float)o.optDouble("h"),p); break;
                case "text": p.setTypeface(Typeface.MONOSPACE); p.setTextSize((float)o.optDouble("size")); canvas.drawText(o.optString("text"),x,y,p); break;
                case "line": p.setStrokeWidth((float)o.optDouble("stroke")); canvas.drawLine(x,y,(float)o.optDouble("x2"),(float)o.optDouble("y2"),p); break;
                case "arc": p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((float)o.optDouble("stroke")); canvas.drawArc(new RectF(x,y,x+(float)o.optDouble("w"),y+(float)o.optDouble("h")),(float)o.optDouble("start"),(float)o.optDouble("sweep"),false,p); break;
            }
        }
        p.setStyle(Paint.Style.FILL); p.setTextSize(15); p.setColor(stale?Color.rgb(255,130,100):Color.LTGRAY);
        canvas.drawText((stale?SecondaryI18n.t("PERIME / "):"")+(narrow?"COMPACT / seq "+seq:status),20,worldH-12,p);
        canvas.restoreToCount(save);
    }
}
