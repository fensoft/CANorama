package com.fensoft.c4;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Checks real bundled C4 definitions and physical decoder outputs, not guessed names. */
public final class C4DashboardPresetsTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    @SuppressWarnings("unchecked") static Map<String,Object> map(Object o){return (Map<String,Object>)o;}
    static double n(Map<String,Object> m,String key,double fallback){Object v=m.get(key);return v instanceof Number?((Number)v).doubleValue():fallback;}
    static DashboardLayout.Source source(Map<String,Object> m){DashboardLayout.Source s=new DashboardLayout.Source(String.valueOf(m.get("key")));s.dbc=String.valueOf(m.get("dbc"));s.bus=String.valueOf(m.get("bus"));s.signal=String.valueOf(m.get("signal"));s.factor=n(m,"factor",1);s.offset=n(m,"offset",0);s.min=n(m,"min",0);s.max=n(m,"max",7);s.bounded=Boolean.TRUE.equals(m.get("bounded"));s.guardSignal=m.containsKey("guardSignal")?String.valueOf(m.get("guardSignal")):"";s.guardValue=n(m,"guardValue",0);return s;}
    static void binding(Map<String,Object> raw,Map<String,DbcCatalogue.SignalInfo> definitions,String hash){if(!"dbc".equals(raw.get("key")))return;DashboardLayout.Source s=source(raw);check(hash.equals(s.dbc),"Exact C4 fingerprint");check(definitions.containsKey(s.signal),"Actual C4 signal exists: "+s.signal);check(s.bounded,"Curated values mask out-of-range sentinels");if(!s.guardSignal.isEmpty())check(definitions.containsKey(s.guardSignal),"Actual validity signal exists");}
    @SuppressWarnings("unchecked") public static void main(String[] args)throws Exception{
        String text;try(PsaDbcConverter.ZipRepository repository=new PsaDbcConverter.ZipRepository(new File(args[0]))){text=new PsaDbcConverter(repository,"67f7581e7622410efdbb29c7eda3b86982b9b450").generate("B5","c4","LS.CONF").dbc;}
        Files.write(Paths.get(args[2]),text.getBytes(StandardCharsets.UTF_8));DbcCatalogue dbc=new DbcCatalogue(text);check(dbc.fingerprint.equals("8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf"),"Audited B5/c4 reference");Map<String,DbcCatalogue.SignalInfo> definitions=new HashMap<>();for(DbcCatalogue.SignalInfo s:dbc.signalDefinitions())definitions.put(s.key,s);
        Map<String,String> values=new HashMap<>();for(String frame:new String[]{"0x0B6 · 8 · 3E 80 23 28 00 00 00 00","0x0F6 · 8 · 08 82 00 00 00 00 6E 80","0x161 · 7 · 00 00 8C 32 00 00 00","0x221 · 7 · 00 00 41 01 F4 00 00","0x2A1 · 7 · 00 00 00 00 3E 00 00","0x1A5 · 1 · 0F","0x036 · 8 · 00 00 00 0C 00 00 00 00","0x0E1 · 7 · 00 00 00 04 5C D6 00"})for(DbcCatalogue.DecodedSignal s:dbc.decode("Confort",frame))values.put("Confort;"+s.info.key,s.exactValue);
        int profiles=0;Yaml yaml=new Yaml(new SafeConstructor(new LoaderOptions()));for(String id:new String[]{"c4-i-conduite","c4-i-economie","c4-i-diagnostic","c4-i-confort"}){
            Map<String,Object> root=map(yaml.load(new String(Files.readAllBytes(Paths.get(args[1],id+".json")),StandardCharsets.UTF_8)));List<Map<String,Object>> widgets=(List<Map<String,Object>>)root.get("widgets"),overlays=(List<Map<String,Object>>)root.get("overlays");List<DashboardLayout.Item> placed=new ArrayList<>();Set<String> ids=new HashSet<>();
            for(Map<String,Object> item:widgets){check(ids.add(String.valueOf(item.get("id"))),"Unique widget ID");DashboardLayout.Item i=DashboardLayout.create(String.valueOf(item.get("type")));i.id=String.valueOf(item.get("id"));i.x=(int)n(item,"x",0);i.y=(int)n(item,"y",0);i.w=(int)n(item,"w",1);i.h=(int)n(item,"h",1);check(DashboardLayout.fits(placed,i.id,i.x,i.y,i.w,i.h),"No overlap or overflow in "+id);placed.add(i);}
            List<Map<String,Object>> all=new ArrayList<>(widgets);all.addAll(overlays);for(Map<String,Object> item:all){Map<String,Object> raw=map(item.get("source"));binding(raw,definitions,dbc.fingerprint);Map<String,Object> inputs=map(item.get("inputs"));for(Object s:inputs.values())binding(map(s),definitions,dbc.fingerprint);
                if("dbc".equals(raw.get("key"))){DashboardLayout.Source s=source(raw);double actual=s.read(Collections.emptyMap(),values,dbc.fingerprint);if(s.signal.equals("182:SPEED"))check(actual==90,"C4 speed in km/h");if(s.signal.equals("182:RPM"))check(actual==2000,"C4 RPM scale applied once");if(s.signal.equals("545:TRIP_INSTANT_FUEL_CONSUMPTION")){check(actual==6.5,"Actual L/100km signal, not mm3");Map<String,String> invalid=new HashMap<>(values);invalid.put("Confort;545:CHECK_CONSUMPTION","1");check(Double.isNaN(s.read(Collections.emptyMap(),invalid,dbc.fingerprint)),"Invalid consumption hidden");}if(s.signal.equals("421:VOLUME"))check(Math.abs(actual-50)<.0001,"Volume 15/30 to 50 percent");if(s.signal.equals("54:BRIGHTNESS"))check(Math.abs(actual-80)<.0001,"Brightness 12/15 to 80 percent");check(!s.signal.contains("FRONT_LEFT_TEMPERATURE_SETPOINT"),"No false Celsius from nonlinear climate codes");}
                if(item.get("type").equals("radar")){DashboardLayout.Source rear=source(map(inputs.get("rearLeft"))),front=source(map(inputs.get("frontLeft")));check(rear.read(Collections.emptyMap(),values,dbc.fingerprint)==7,"Nearest radar obstacle is seven proximity bars");check(front.read(Collections.emptyMap(),values,dbc.fingerprint)==0,"Farthest radar obstacle is zero proximity bars");}
            }check(overlays.size()>=3,"Each preset includes configured overlays");profiles++;
        }
        System.out.println("PASS "+profiles+" C4 I profiles, real DBC bindings, placement, validity flags, volume/brightness scales and radar inversion");
    }
}
