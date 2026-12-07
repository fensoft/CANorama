package com.fensoft.c4;

import android.content.Context;
import org.json.JSONObject;
import java.util.*;

/** One coherent cache read shared by every tile in a refresh. */
final class DashboardValues {
    final Map<String,Object> state=new HashMap<>();final Map<String,String> signals;
    final DbcCatalogue catalogue;final String fingerprint;final long revision,now=System.currentTimeMillis();
    final DashboardExamples.Sample example;
    DashboardValues(Context c){
        example=null;
        JSONObject snapshot=SimulationService.snapshot();Iterator<String> keys=snapshot.keys();while(keys.hasNext()){String key=keys.next();state.put(key,snapshot.opt(key));}
        double d=snapshot.optDouble("tripDistance",0);if(d>0)state.put("tripAverage",snapshot.optDouble("tripLitres",0)/d*100);
        VehicleDbc dbc=VehicleDbc.getInstance(c);catalogue=dbc.catalogue();revision=dbc.selectionRevision();fingerprint=catalogue==null?"":catalogue.fingerprint;
        signals=catalogue==null?Collections.emptyMap():SimulationService.signalValues(catalogue,revision);
    }
    private DashboardValues(DashboardValues live,DashboardLayout.Item item){example=DashboardExamples.create(item,now);catalogue=live.catalogue;fingerprint=live.fingerprint;revision=live.revision;signals=live.signals;state.putAll(live.state);state.putAll(example.state);}
    static DashboardValues example(DashboardValues live,DashboardLayout.Item item){return new DashboardValues(live,item);}
    String unit(DashboardLayout.Item i){String unit=DashboardLayout.unit(i,fingerprint,catalogue==null?"":catalogue.signalUnit(i.source.signal));return example!=null&&i.unit.trim().equalsIgnoreCase("auto")&&unit.isEmpty()&&!i.source.key.equals("dbc")?example.unit:unit;}
    double read(DashboardLayout.Source s){Double preview=example==null?null:example.sources.get(s);return preview!=null?preview:s.read(state,signals,fingerprint);}
    int precision(DashboardLayout.Item item){return item.autoPrecision?precision(item.source,item.decimals):item.decimals;}
    int precision(DashboardLayout.Source source,int fallback){if(source==null||catalogue==null||!source.key.equals("dbc")||!source.dbc.equals(fingerprint))return fallback;DbcCatalogue.SignalInfo info=catalogue.signalInfo(source.signal);return info==null?fallback:DbcPrecision.decimals(info.factor,info.offset,source.factor,source.offset);}
    double displayValue(DashboardLayout.Item i){double value=read(i.source);return (i.type.equals("volume")||i.type.equals("brightness"))&&DashboardLayout.finite(value)?Math.max(0,Math.min(100,value)):value;}
    double read(DashboardLayout.Item i){double value=displayValue(i);return (i.type.equals("volume")||i.type.equals("brightness"))&&DashboardLayout.finite(value)?Math.round(value):value;}
    C4Widgets.Panel panel(DashboardLayout.Item item){return C4Widgets.read(item,this::read);}
    boolean available(DashboardLayout.Item item){
        if(C4Widgets.isPanel(item.type))return panel(item).available();
        if(item.renderer.equals("clock")||item.renderer.equals("date")||item.renderer.equals("shortcut"))return true;
        if(item.renderer.equals("duration")){Object start=state.get("tripStarted");return start instanceof Number&&((Number)start).doubleValue()>0;}
        if(item.renderer.equals("radar")){for(String key:DashboardExamples.SENSORS){DashboardLayout.Source source=item.inputs.get(key);double value=source==null?new DashboardLayout.Source(key).read(state,signals,fingerprint):read(source);Object max=state.get(key+"MaxBars");if(DashboardLayout.finite(value)&&value>=0&&(source!=null&&source.max>source.min||max instanceof Number&&((Number)max).intValue()>0))return true;}return false;}
        return DashboardLayout.finite(displayValue(item));
    }
    boolean reverse(DashboardLayout.Item i){DashboardLayout.Source custom=i.inputs.get("reverse");return custom==null?Boolean.TRUE.equals(state.get("reverse")):read(custom)!=0&&DashboardLayout.finite(read(custom));}
}
