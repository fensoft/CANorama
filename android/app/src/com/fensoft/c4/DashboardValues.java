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
        for(Map.Entry<String,String> e:CockpitAndroidEvents.get(c).snapshot(android.os.SystemClock.elapsedRealtime()).entrySet())state.put("android."+e.getKey(),e.getValue());
    }
    private DashboardValues(DashboardValues live,DashboardLayout.Item item){example=DashboardExamples.create(item,now);catalogue=live.catalogue;fingerprint=live.fingerprint;revision=live.revision;signals=live.signals;state.putAll(live.state);state.putAll(example.state);}
    static DashboardValues example(DashboardValues live,DashboardLayout.Item item){return new DashboardValues(live,item);}
    String unit(DashboardLayout.Item i){String unit=DashboardLayout.unit(i,fingerprint,catalogue==null?"":catalogue.signalUnit(i.source.signal));return example!=null&&i.unit.trim().equalsIgnoreCase("auto")&&unit.isEmpty()&&!i.source.key.equals("dbc")?example.unit:unit;}
    double read(DashboardLayout.Source s){Double preview=example==null?null:example.sources.get(s);if(preview!=null)return preview;
        if(s.key.startsWith("local.")){
            DashboardLayout.Source local=s.copy();local.key=s.key.substring(6);
            if(local.key.equals("tripDuration")){Object start=state.get("tripStarted");if(!(start instanceof Number)||((Number)start).doubleValue()<=0)return Double.NaN;return local.read(Collections.singletonMap(local.key,Math.max(0,now-((Number)start).longValue())/1000d),signals,fingerprint);}
            return local.read(state,signals,fingerprint);
        }
        if(s.recipe.isEmpty())return s.read(state,signals,fingerprint);
        DashboardLayout.Source raw=s.copy();raw.factor=1;raw.offset=0;double value=raw.read(state,signals,fingerprint);
        if(!DashboardLayout.finite(value))return Double.NaN;
        value=VehicleModelSources.number(s.recipe,value,signals,s.bus);return DashboardLayout.finite(value)?value*s.factor+s.offset:Double.NaN;}
    String readText(DashboardLayout.Source s){
        String text=readSourceText(s);return PortablePanels.knownText(text)?text:null;
    }
    private String readSourceText(DashboardLayout.Source s){
        if(s==null||s.key.isEmpty())return null;
        if(s.key.startsWith("android.")){Object raw=state.get(s.key);return raw==null?null:raw.toString();}
        if(s.key.startsWith("local.")){
            String key=s.key.substring(6);
            if(key.equals("clock")||key.equals("date"))return new java.text.SimpleDateFormat(key.equals("clock")?"HH:mm:ss":"dd/MM/yyyy",Locale.FRANCE).format(new java.util.Date(now));
            if(key.equals("tripDuration")){Object start=state.get("tripStarted");if(!(start instanceof Number)||((Number)start).doubleValue()<=0)return null;DashboardLayout.Source local=s.copy();local.key=key;double n=local.read(Collections.singletonMap(key,Math.max(0,now-((Number)start).longValue())/1000),signals,fingerprint);return DashboardLayout.finite(n)?java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString():null;}
            DashboardLayout.Source local=s.copy();local.key=key;double n=local.read(state,signals,fingerprint);return DashboardLayout.finite(n)?java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString():null;
        }
        if(!s.recipe.isEmpty()&&VehicleModelSources.textual(s.recipe)){
            DashboardLayout.Source raw=s.copy();raw.factor=1;raw.offset=0;double value=raw.read(state,signals,fingerprint);
            if(!DashboardLayout.finite(value))return null;
            Object result=VehicleModelSources.result(s.recipe,value,signals,s.bus);
            if(result instanceof Number){double converted=((Number)result).doubleValue()*s.factor+s.offset;return DashboardLayout.finite(converted)?java.math.BigDecimal.valueOf(converted).stripTrailingZeros().toPlainString():null;}
            return result==null?null:result.toString();
        }
        double n=read(s);return DashboardLayout.finite(n)?java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString():null;
    }
    Map<String,String> changeValues(DashboardLayout.Source source){
        if(source.recipe.isEmpty())return Collections.emptyMap();
        Map<String,String> missing=VehicleModelSources.changeValues(source.recipe,Double.NaN,Collections.emptyMap(),source.bus);missing.replaceAll((key,value)->null);
        if(!source.key.equals("dbc")||!source.dbc.equals(fingerprint))return missing;
        if(!source.guardSignal.isEmpty()){String guard=signals.get(source.bus+";"+source.guardSignal);try{if(guard==null||Double.parseDouble(guard)!=source.guardValue)return missing;}catch(NumberFormatException e){return missing;}}
        DashboardLayout.Source raw=source.copy();raw.factor=1;raw.offset=0;
        return VehicleModelSources.changeValues(source.recipe,raw.read(state,signals,fingerprint),signals,source.bus);
    }
    PortablePanels.Panel portable(DashboardLayout.Item i){return PortablePanels.read(i,new PortablePanels.Reader(){public String read(DashboardLayout.Source s){return readText(s);}public int precision(DashboardLayout.Source s,int fallback){return DashboardValues.this.precision(s,fallback);}});}
    int precision(DashboardLayout.Item item){return item.autoPrecision?(DashboardLayout.percentLevel(item)?1:precision(item.source,item.decimals)):item.decimals;}
    static DashboardLayout.GaugeRange gaugeRange(DashboardLayout.Item item,boolean overlay,DbcCatalogue catalogue){
        DbcCatalogue.SignalInfo info=catalogue==null?null:catalogue.signalInfo(item.source.signal);
        return DashboardLayout.gaugeRange(item,overlay,catalogue==null?"":catalogue.fingerprint,info==null?Double.NaN:info.min,info==null?Double.NaN:info.max);
    }
    DashboardLayout.GaugeRange gaugeRange(DashboardLayout.Item item,boolean overlay){return gaugeRange(item,overlay,catalogue);}
    int precision(DashboardLayout.Source source,int fallback){if(source==null||catalogue==null||!source.key.equals("dbc")||!source.dbc.equals(fingerprint))return fallback;if(!source.recipe.isEmpty()){double value=read(source);if(DashboardLayout.finite(value))return Math.min(6,Math.max(0,java.math.BigDecimal.valueOf(value).stripTrailingZeros().scale()));}DbcCatalogue.SignalInfo info=catalogue.signalInfo(source.signal);return info==null?fallback:DbcPrecision.decimals(info.factor,info.offset,source.factor,source.offset);}
    double displayValue(DashboardLayout.Item i){
        double value=read(i.source);
        if(!DashboardLayout.percentLevel(i))return value;
        DbcCatalogue.SignalInfo info=catalogue==null?null:catalogue.signalInfo(i.source.signal);
        return DashboardLayout.levelValue(i,value,fingerprint,info==null?Double.NaN:info.min,info==null?Double.NaN:info.max);
    }
    double read(DashboardLayout.Item i){if(i.type.equals("radar")&&i.trigger.equals("nonzero"))return radarActivity(i);double value=displayValue(i);return DashboardLayout.level(i)&&DashboardLayout.finite(value)?Math.round(value):value;}
    C4Widgets.Panel panel(DashboardLayout.Item item){return C4Widgets.read(item,this::read);}
    boolean available(DashboardLayout.Item item){
        if(PortablePanels.isPanel(item.type))return portable(item).available();
        if(C4Widgets.isPanel(item.type))return panel(item).available();
        if(item.renderer.equals("clock")||item.renderer.equals("date")||item.renderer.equals("shortcut"))return true;
        if(item.renderer.equals("duration")){Object start=state.get("tripStarted");return start instanceof Number&&((Number)start).doubleValue()>0;}
        if(item.renderer.equals("radar")){for(String key:DashboardExamples.SENSORS){DashboardLayout.Source source=item.inputs.get(key);double value=source==null?new DashboardLayout.Source(key).read(state,signals,fingerprint):read(source);Object max=state.get(key+"MaxBars");if(DashboardLayout.finite(value)&&value>=0&&(source!=null&&source.max>source.min||max instanceof Number&&((Number)max).intValue()>0))return true;}return false;}
        return DashboardLayout.finite(displayValue(item))||!item.source.recipe.isEmpty()&&readText(item.source)!=null;
    }
    boolean reverse(DashboardLayout.Item i){DashboardLayout.Source custom=i.inputs.get("reverse");return custom==null?Boolean.TRUE.equals(state.get("reverse")):read(custom)!=0&&DashboardLayout.finite(read(custom));}
    double radarActivity(DashboardLayout.Item item){
        double activity=Double.NaN;
        for(String key:DashboardExamples.SENSORS){
            DashboardLayout.Source source=item.inputs.get(key);double value=read(source==null?new DashboardLayout.Source(key):source);
            if(DashboardLayout.finite(value)&&value>=0){if(value!=0)return value;activity=0;}
        }
        return activity;
    }
}
