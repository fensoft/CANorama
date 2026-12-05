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
        final SignalAssociation.ParkingZeroDelay zeroDelay=new SignalAssociation.ParkingZeroDelay();boolean dragging;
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
        if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(context)){for(Slot s:slots.values())remove(s);return;}
        DashboardValues values=new DashboardValues(context);long now=SystemClock.elapsedRealtime();String preview=p.getLong("preview_until",0)>now?p.getString("preview",""):"";
        for(Slot slot:slots.values()){
            DashboardLayout.Item i=slot.item;DashboardLayout.Source trigger=i.inputs.get("trigger");double value=trigger==null||trigger.key.isEmpty()?values.read(i):values.read(trigger);
            boolean show=slot.rule.visible(i,value,values.reverse(i),now);
            if(i.type.equals("radar")){
                DashboardLayout.Source visibility=i.inputs.get("parkingVisible");
                if(visibility!=null&&!visibility.key.isEmpty()){double v=values.read(visibility);show=i.enabled&&DashboardLayout.finite(v)&&v!=0;}
                else if(i.trigger.equals("reverse")&&"hide".equals(values.state.get("parkingVisibility")))show=false;
                else if(i.enabled&&i.trigger.equals("reverse")&&"show".equals(values.state.get("parkingVisibility")))show=true;
                if(!i.trigger.equals("always"))show&=Boolean.TRUE.equals(values.state.get("esp"));
                boolean allZero=true;for(String sensor:DashboardEditor.SENSOR_KEYS){DashboardLayout.Source s=i.inputs.get(sensor);double bars=values.read(s==null?new DashboardLayout.Source(sensor):s);allZero&=DashboardLayout.finite(bars)&&bars==(s==null?0:s.min);}
                if(slot.zeroDelay.hidden(show,allZero&&!slot.dragging,now))show=false;
            }
            show|=i.id.equals(preview);
            if(!show){remove(slot);continue;}
            try{if(slot.view==null)add(slot);slot.view.update(values);}catch(RuntimeException e){android.util.Log.w("Dashboard","Overlay indisponible",e);remove(slot);}
        }
    }
    private void add(Slot slot){
        DashboardLayout.Item i=slot.item;Point screen=new Point();windows.getDefaultDisplay().getSize(screen);float density=context.getResources().getDisplayMetrics().density;
        int width=Math.min(screen.x,Math.round((i.type.equals("radar")?220:280)*density*i.size/100));
        int height=Math.min(screen.y,Math.max(Math.round(60*density),i.type.equals("radar")?Math.round(width*1.5f):Math.round(width*i.h/(float)i.w)));
        int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(width,height,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);lp.gravity=Gravity.TOP|Gravity.LEFT;
        org.json.JSONObject positions=DashboardConfig.positions(context).optJSONObject(i.id);String anchor=positions==null?"":positions.optString("anchor","");
        float fx=i.position.endsWith("left")?0:i.position.endsWith("right")?1:.5f,fy=i.position.startsWith("top")?0:i.position.startsWith("bottom")?1:.5f;
        if(anchor.equals(i.position)){fx=(float)positions.optDouble("x",fx);fy=(float)positions.optDouble("y",fy);}
        lp.x=Math.round(Math.max(0,Math.min(1,fx))*Math.max(0,screen.x-width));lp.y=Math.round(Math.max(0,Math.min(1,fy))*Math.max(0,screen.y-height));
        DashboardTile view=new DashboardTile(context,i);view.setContentDescription("Overlay "+i.title+", maintenir et glisser pour déplacer");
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
