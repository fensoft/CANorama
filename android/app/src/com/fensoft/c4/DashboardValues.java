package com.fensoft.c4;

import android.content.Context;
import org.json.JSONObject;
import java.util.*;

/** One coherent cache read shared by every tile in a refresh. */
final class DashboardValues {
    final Map<String,Object> state=new HashMap<>();final Map<String,String> signals;
    final DbcCatalogue catalogue;final String fingerprint;final long revision,now=System.currentTimeMillis();
    DashboardValues(Context c){
        JSONObject snapshot=SimulationService.snapshot();Iterator<String> keys=snapshot.keys();while(keys.hasNext()){String key=keys.next();state.put(key,snapshot.opt(key));}
        double d=snapshot.optDouble("tripDistance",0);if(d>0)state.put("tripAverage",snapshot.optDouble("tripLitres",0)/d*100);
        VehicleDbc dbc=VehicleDbc.getInstance(c);catalogue=dbc.catalogue();revision=dbc.selectionRevision();fingerprint=catalogue==null?"":catalogue.fingerprint;
        signals=catalogue==null?Collections.emptyMap():SimulationService.signalValues(catalogue,revision);
    }
    String unit(DashboardLayout.Item i){return DashboardLayout.unit(i,fingerprint,catalogue==null?"":catalogue.signalUnit(i.source.signal));}
    double read(DashboardLayout.Source s){return s.read(state,signals,fingerprint);}
    double read(DashboardLayout.Item i){double value=read(i.source);return (i.type.equals("volume")||i.type.equals("brightness"))&&DashboardLayout.finite(value)?Math.max(0,Math.min(100,Math.round(value))):value;}
    boolean reverse(DashboardLayout.Item i){DashboardLayout.Source custom=i.inputs.get("reverse");return custom==null?Boolean.TRUE.equals(state.get("reverse")):read(custom)!=0&&DashboardLayout.finite(read(custom));}
}
