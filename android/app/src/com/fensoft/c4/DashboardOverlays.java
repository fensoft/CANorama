package com.fensoft.c4;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import java.util.*;

/** Service-owned windows, one independent trigger and movable view per configured overlay. */
final class DashboardOverlays {
    private final Context context;private final WindowManager windows;
    private final Map<String,Slot> slots=new LinkedHashMap<>();private String encoded="";
    private long restored=-1;
    private static final class Slot {
        DashboardLayout.Item item;final OverlayRule rule=new OverlayRule();DashboardTile view;WindowManager.LayoutParams params;
        final SignalAssociation.ParkingZeroDelay zeroDelay=new SignalAssociation.ParkingZeroDelay();boolean dragging,dismissed;
        Slot(DashboardLayout.Item i){item=i;}
    }
    DashboardOverlays(Context c){context=c;windows=(WindowManager)c.getSystemService(Context.WINDOW_SERVICE);}
    void update(){
        DashboardConfig.initialize(context);SharedPreferences p=DashboardConfig.prefs(context);String current=p.getString(DashboardConfig.OVERLAYS,"[]");
        long revision=p.getLong("restore_revision",0);boolean restoreChanged=restored!=revision;
        if(!encoded.equals(current)||restoreChanged){
            // Reset changed instances only; unrelated editing must not flash a change-triggered overlay.
            Map<String,Slot> next=new LinkedHashMap<>();for(DashboardLayout.Item i:DashboardConfig.decode(current,true)){
                Slot old=slots.remove(i.id);boolean same=false;try{same=old!=null&&DashboardConfig.json(old.item).toString().equals(DashboardConfig.json(i).toString());}catch(org.json.JSONException ignored){}
                same&=!restoreChanged;if(old!=null&&!same)remove(old);next.put(i.id,same?old:new Slot(i));
            }for(Slot removed:slots.values())remove(removed);slots.clear();slots.putAll(next);encoded=current;restored=revision;
        }
        if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(context)||ThemeUi.dark(context)){for(Slot s:slots.values())remove(s);return;}
        DashboardValues values=new DashboardValues(context);long now=SystemClock.elapsedRealtime();
        long previewUntil=p.getLong("preview_until",0);
        // elapsedRealtime restarts at boot; a persisted deadline must never become an hours-long preview.
        boolean previewActive=previewUntil>now&&previewUntil-now<=5000;
        String preview=previewActive?p.getString("preview",""):"";
        if(!previewActive&&(p.contains("preview")||p.contains("preview_until")))p.edit().remove("preview").remove("preview_until").apply();
        Map<Slot,Boolean> requested=new LinkedHashMap<>();List<OverlayPolicy.Candidate> candidates=new ArrayList<>();
        for(Slot slot:slots.values()){
            DashboardLayout.Item i=slot.item;DashboardLayout.Source trigger=i.inputs.get("trigger");double value=trigger==null||trigger.key.isEmpty()?values.read(i):values.read(trigger);
            if(i.type.equals("radar")&&i.trigger.equals("reverse"))value=values.radarActivity(i);
            if(PortablePanels.isPanel(i.type)){
                if(trigger==null||trigger.key.isEmpty())value=values.portable(i).trigger(i.trigger);
                else {String text=values.readText(trigger);try{value=text==null?Double.NaN:Double.parseDouble(text);}catch(NumberFormatException e){value=i.trigger.equals("change")?text.hashCode():text.isEmpty()?Double.NaN:1;}}
            }
            boolean gate=OverlayConditions.matches(i.condition,new OverlayConditions.Reader(){
                private boolean excluded(DashboardLayout.Source source){return i.type.equals("portableOpenings")&&i.doors==3&&(source.same(i.inputs.get("rearLeft"))||source.same(i.inputs.get("rearRight")));}
                public double read(DashboardLayout.Source source){return excluded(source)?Double.NaN:values.read(source);}
                public boolean known(DashboardLayout.Source source){return !excluded(source)&&values.readText(source)!=null;}
            });
            // A missing gate resets change baselines; reconnecting never creates a false popup.
            Map<String,String> fields=trigger!=null&&i.trigger.equals("change")?values.changeValues(trigger):Collections.emptyMap();
            if(i.trigger.equals("change")&&PortablePanels.isPanel(i.type)&&(trigger==null||trigger.key.isEmpty()))fields=values.portable(i).changeValues();
            boolean show=!fields.isEmpty()?slot.rule.visibleChanges(i,gate?fields:Collections.emptyMap(),now)&&gate:slot.rule.visible(i,gate?value:Double.NaN,gate&&values.reverse(i),now)&&gate;
            if(i.trigger.equals("always")&&PortablePanels.isPanel(i.type))show&=values.portable(i).available();
            else if(i.trigger.equals("always")&&!i.source.key.isEmpty())show&=values.available(i);
            if(i.type.equals("radar")){
                DashboardLayout.Source visibility=i.inputs.get("parkingVisible");
                if(visibility!=null&&!visibility.key.isEmpty()){double v=values.read(visibility);show=i.enabled&&gate&&DashboardLayout.finite(v)&&v!=0;}
                else if(i.trigger.equals("reverse")&&"hide".equals(values.state.get("parkingVisibility")))show=false;
                else if(i.enabled&&gate&&i.trigger.equals("reverse")&&"show".equals(values.state.get("parkingVisibility")))show=true;
                if(!i.trigger.equals("always"))show&=Boolean.TRUE.equals(values.state.get("esp"));
                boolean allZero=true;for(String sensor:DashboardEditor.SENSOR_KEYS){DashboardLayout.Source s=i.inputs.get(sensor);double bars=values.read(s==null?new DashboardLayout.Source(sensor):s);allZero&=DashboardLayout.finite(bars)&&bars==(s==null?0:s.min);}
                if(slot.zeroDelay.hidden(show,allZero&&!slot.dragging,now))show=false;
            }
            if(!show)slot.dismissed=false;
            show&=!slot.dismissed;
            if(i.id.equals(preview)){slot.dismissed=false;show=true;}
            requested.put(slot,show);if(show){WindowManager.LayoutParams lp=slot.params==null?layout(i):slot.params;candidates.add(new OverlayPolicy.Candidate(i.id,i.id.equals(preview)?101:i.priority,lp.x,lp.y,lp.width,lp.height));}
        }
        Set<String> visible=OverlayPolicy.visibleIds(candidates);
        for(Slot slot:slots.values()){
            if(!Boolean.TRUE.equals(requested.get(slot))||!visible.contains(slot.item.id)){remove(slot);continue;}
            try{if(slot.view==null)add(slot);slot.view.update(values);}catch(RuntimeException e){android.util.Log.w("Dashboard","Overlay indisponible",e);remove(slot);}
        }
    }
    private WindowManager.LayoutParams layout(DashboardLayout.Item i){
        Point screen=new Point();windows.getDefaultDisplay().getSize(screen);float density=context.getResources().getDisplayMetrics().density;
        int width=Math.min(screen.x,Math.round((i.type.equals("radar")?220:280)*density*i.size/100));
        int height=Math.min(screen.y,Math.max(Math.round(60*density),i.type.equals("radar")?Math.round(width*1.5f):Math.round(width*i.h/(float)i.w)));
        int type=AndroidCompat.overlayType();
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(width,height,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.LEFT;
        org.json.JSONObject positions=DashboardConfig.positions(context).optJSONObject(i.id);String anchor=positions==null?"":positions.optString("anchor","");
        float fx=i.position.endsWith("left")?0:i.position.endsWith("right")?1:.5f,fy=i.position.startsWith("top")?0:i.position.startsWith("bottom")?1:.5f;
        if(anchor.equals(i.position)){fx=(float)positions.optDouble("x",fx);fy=(float)positions.optDouble("y",fy);}
        lp.x=Math.round(Math.max(0,Math.min(1,fx))*Math.max(0,screen.x-width));lp.y=Math.round(Math.max(0,Math.min(1,fy))*Math.max(0,screen.y-height));
        return lp;
    }
    private void add(Slot slot){
        DashboardLayout.Item i=slot.item;WindowManager.LayoutParams lp=layout(i);Point screen=new Point();windows.getDefaultDisplay().getSize(screen);
        DashboardTile view=new DashboardTile(context,i);view.overlay(true);view.setContentDescription(I18n.t("Overlay ")+i.title+I18n.t(", toucher pour masquer, maintenir et glisser pour déplacer"));
        view.setOnClickListener(v->{slot.dismissed=true;remove(slot);});
        view.setOnTouchListener(new View.OnTouchListener(){float downX,downY;int x,y;boolean dragging;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();x=lp.x;y=lp.y;dragging=false;slot.dragging=true;return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE){float dx=e.getRawX()-downX,dy=e.getRawY()-downY;if(!dragging&&Math.hypot(dx,dy)>ViewConfiguration.get(context).getScaledTouchSlop())dragging=true;if(dragging){lp.x=Math.max(0,Math.min(Math.max(0,screen.x-lp.width),x+Math.round(dx)));lp.y=Math.max(0,Math.min(Math.max(0,screen.y-lp.height),y+Math.round(dy)));try{windows.updateViewLayout(v,lp);}catch(IllegalArgumentException ignored){}}return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_UP){slot.dragging=false;if(dragging)DashboardConfig.position(context,i.id,i.position,lp.x/(float)Math.max(1,screen.x-lp.width),lp.y/(float)Math.max(1,screen.y-lp.height));else v.performClick();return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){slot.dragging=false;lp.x=x;lp.y=y;if(v.isAttachedToWindow())windows.updateViewLayout(v,lp);return true;}return false;
            }
        });
        windows.addView(view,lp);slot.view=view;slot.params=lp;
    }
    private void remove(Slot s){DashboardTile view=s.view;s.view=null;s.params=null;s.dragging=false;if(view!=null)try{windows.removeView(view);}catch(IllegalArgumentException ignored){}}
    void configurationChanged(){for(Slot s:slots.values())remove(s);update();}
    void close(){for(Slot s:slots.values())remove(s);slots.clear();}
}
