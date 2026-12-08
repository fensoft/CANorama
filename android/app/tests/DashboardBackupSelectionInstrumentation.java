package com.fensoft.c4.backupselectiontest;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import org.json.*;
import java.lang.reflect.*;
import java.util.*;

/** Engine-only regression; all preference writes use an isolated namespace. */
public final class DashboardBackupSelectionInstrumentation extends Instrumentation {
    Class<?> backup,document;
    void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    Object call(String name,Class<?>[] types,Object... args)throws Exception{Method m=backup.getDeclaredMethod(name,types);m.setAccessible(true);try{return m.invoke(null,args);}catch(InvocationTargetException e){Throwable t=e.getCause();if(t instanceof Exception)throw (Exception)t;throw e;}}
    Object parse(JSONObject json)throws Exception{return call("parse",new Class<?>[]{String.class},json.toString());}
    String encode(Object doc)throws Exception{Method m=document.getDeclaredMethod("encode");m.setAccessible(true);return (String)m.invoke(doc);}
    JSONObject json(Object doc)throws Exception{return new JSONObject(encode(doc));}
    boolean flag(Object doc,String name)throws Exception{Field f=document.getDeclaredField(name);f.setAccessible(true);return f.getBoolean(doc);}
    Object select(Object doc,boolean pages,boolean overlays)throws Exception{return call("select",new Class<?>[]{document,boolean.class,boolean.class},doc,pages,overlays);}
    Object compose(Object current,Object incoming,boolean pages,boolean overlays,boolean append)throws Exception{return call("compose",new Class<?>[]{document,document,boolean.class,boolean.class,boolean.class},current,incoming,pages,overlays,append);}
    void restore(Context c,Object doc,boolean pages,boolean overlays,boolean append)throws Exception{call("restore",new Class<?>[]{Context.class,document,boolean.class,boolean.class,boolean.class},c,doc,pages,overlays,append);}
    JSONObject fixture(String suffix)throws Exception{
        JSONObject source=new JSONObject().put("key","dbc").put("dbc",String.join("",Collections.nCopies(64,"a"))).put("signal","182:SPEED").put("bus","Confort").put("bounded",true).put("min",0).put("max",200);
        JSONObject widget=new JSONObject().put("id","widget-"+suffix).put("type","speed").put("page","page-"+suffix).put("x",0).put("y",0).put("w",2).put("h",2).put("source",source).put("inputs",new JSONObject().put("other",source));
        JSONObject overlay=new JSONObject().put("id","overlay-"+suffix).put("type","volume").put("source",source);
        return new JSONObject().put("format","CANorama.dashboard").put("version",2).put("columns",8).put("rows",5).put("pages",new JSONArray().put(new JSONObject().put("id","page-"+suffix).put("title",suffix))).put("selectedPage","page-"+suffix).put("widgets",new JSONArray().put(widget)).put("overlays",new JSONArray().put(overlay)).put("overlayPositions",new JSONObject().put("overlay-"+suffix,new JSONObject().put("anchor","top_right").put("x",.25).put("y",.75)));
    }
    void invalid(JSONObject root)throws Exception{try{parse(root);throw new AssertionError("Accepted invalid sections/content");}catch(IllegalArgumentException expected){}}
    void unique(JSONObject root)throws Exception{Set<String> ids=new HashSet<>();JSONArray pages=root.getJSONArray("pages");Set<String> pageIds=new HashSet<>();for(int n=0;n<pages.length();n++){String id=pages.getJSONObject(n).getString("id");check(ids.add(id),"Page IDs unique");pageIds.add(id);}for(String domain:new String[]{"widgets","overlays"}){JSONArray items=root.getJSONArray(domain);for(int n=0;n<items.length();n++){JSONObject item=items.getJSONObject(n);check(ids.add(item.getString("id")),"All imported identities globally unique");if(domain.equals("widgets"))check(pageIds.contains(item.getString("page")),"Widget page remapped");else check(root.getJSONObject("overlayPositions").getJSONObject(item.getString("id")).getDouble("x")==.25,"Overlay position key remapped");}}}
    void runCases(Context c)throws Exception{
        largeConfigurationRoundTrip();
        individualSelectionAndCapacity();
        favorites(c);
        Object old=parse(fixture("old")),incoming=parse(fixture("new"));String original=encode(incoming),oldOriginal=encode(old);
        Object pages=select(incoming,true,false),overlays=select(incoming,false,true);
        check(flag(pages,"hasPages")&&!flag(pages,"hasOverlays")&&!flag(overlays,"hasPages")&&flag(overlays,"hasOverlays"),"Selection flags");
        check(flag(parse(json(pages)),"hasPages")&&!flag(parse(json(pages)),"hasOverlays"),"Partial roundtrip flags");
        JSONObject legacy=fixture("legacy");legacy.put("version",1).remove("pages");legacy.remove("selectedPage");legacy.getJSONArray("widgets").getJSONObject(0).remove("page");Object v1=parse(legacy);check(flag(v1,"hasPages")&&flag(v1,"hasOverlays"),"v1 defaults both sections");
        JSONObject bad=fixture("new");bad.put("sections",new JSONArray());invalid(bad);bad=fixture("new");bad.put("sections",new JSONArray().put("pages").put("pages"));invalid(bad);bad=fixture("new");bad.put("sections",new JSONArray().put("unknown"));invalid(bad);bad=fixture("new");bad.put("sections",new JSONArray().put("pages"));invalid(bad);bad=fixture("new");bad.put("sections",new JSONArray().put("overlays"));invalid(bad);
        JSONObject replaced=json(compose(old,pages,true,false,false));check(replaced.getJSONArray("overlays").toString().equals(json(old).getJSONArray("overlays").toString())&&replaced.getJSONObject("overlayPositions").toString().equals(json(old).getJSONObject("overlayPositions").toString()),"Pages replace preserves overlays exactly");
        replaced=json(compose(old,overlays,false,true,false));for(String key:new String[]{"widgets","pages","selectedPage"})check(replaced.get(key).toString().equals(json(old).get(key).toString()),"Overlay replace preserves "+key);
        Object merged=compose(old,incoming,true,true,true);merged=compose(merged,incoming,true,true,true);JSONObject result=json(merged);unique(result);check(result.getJSONArray("pages").length()==3&&result.getJSONArray("widgets").length()==3&&result.getJSONArray("overlays").length()==3,"Repeated append concatenates");check(result.getString("selectedPage").equals("page-old"),"Append preserves active page");check(result.getJSONArray("widgets").getJSONObject(1).getJSONObject("inputs").toString().equals(json(incoming).getJSONArray("widgets").getJSONObject(0).getJSONObject("inputs").toString()),"Append preserves source inputs");
        check(original.equals(encode(incoming))&&oldOriginal.equals(encode(old)),"Composition never mutates inputs");JSONObject mutated=json(pages);mutated.put("name","Changed");check(original.equals(encode(incoming)),"Selection is independent");
        JSONObject collision=fixture("new");collision.getJSONArray("widgets").getJSONObject(0).put("id","overlay-old");replaced=json(compose(old,parse(collision),true,false,false));check(!replaced.getJSONArray("widgets").getJSONObject(0).getString("id").equals("overlay-old"),"Replace resolves opposite-domain IDs");
        collision=fixture("new");collision.getJSONArray("overlays").getJSONObject(0).put("id","widget-old");collision.put("overlayPositions",new JSONObject().put("widget-old",new JSONObject().put("anchor","top_right").put("x",.25).put("y",.75)));replaced=json(compose(old,parse(collision),false,true,false));String remapped=replaced.getJSONArray("overlays").getJSONObject(0).getString("id");check(!remapped.equals("widget-old")&&replaced.getJSONObject("overlayPositions").has(remapped),"Overlay collision also remaps position");
        try{select(pages,false,true);throw new AssertionError("Selected unavailable section");}catch(IllegalArgumentException expected){}try{select(incoming,false,false);throw new AssertionError("Selected no sections");}catch(IllegalArgumentException expected){}
        restore(c,old,true,true,false);SharedPreferences p=c.getSharedPreferences("dashboard_layout",0);String beforeOverlays=p.getString("overlays","");restore(c,pages,true,false,false);check(beforeOverlays.equals(p.getString("overlays","")),"Partial preference restore keeps opposite domain");check(flag(parse(new JSONObject(p.getString("previous_backup",""))),"hasOverlays"),"Undo is full snapshot");
        String beforeWidgets=p.getString("widgets","");call("restore",new Class<?>[]{Context.class,document},c,overlays);check(beforeWidgets.equals(p.getString("widgets","")),"Legacy restore signature respects excluded sections");
        p.edit().putLong("restore_revision",41).putString("preview","overlay-new").putLong("preview_until",123456789L).commit();
        restore(c,pages,true,false,false);check(p.getLong("restore_revision",0)==41&&p.getString("preview","").equals("overlay-new")&&p.getLong("preview_until",0)==123456789L,"Pages-only replacement preserves live overlay epoch and preview");
        restore(c,incoming,true,true,true);check(p.getLong("restore_revision",0)==41&&p.getString("preview","").equals("overlay-new")&&p.getLong("preview_until",0)==123456789L,"Append preserves retained overlay epoch and preview");
        restore(c,overlays,false,true,false);check(p.getLong("restore_revision",0)==42&&!p.contains("preview")&&!p.contains("preview_until"),"Overlay replacement increments epoch and clears preview");
        JSONObject full=fixture("full");JSONArray many=new JSONArray();JSONObject positions=new JSONObject();for(int n=0;n<64;n++){String id="full-"+n;many.put(new JSONObject().put("id",id).put("type","volume"));}full.put("overlays",many).put("overlayPositions",positions);restore(c,parse(full),true,true,false);Map<String,?> before=new HashMap<>(p.getAll());try{restore(c,incoming,true,true,true);throw new AssertionError("Accepted overlay overflow");}catch(IllegalArgumentException expected){}check(before.equals(p.getAll()),"Capacity failure makes no writes");
        SharedPreferences broken=(SharedPreferences)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SharedPreferences.class},(proxy,m,args)->{if(!m.getName().equals("edit"))return m.invoke(p,args);SharedPreferences.Editor real=p.edit();return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SharedPreferences.Editor.class},(editor,operation,values)->{Object value=operation.invoke(real,values);if(operation.getName().equals("commit"))return false;return value instanceof SharedPreferences.Editor?editor:value;});});
        Context failing=new ContextWrapper(c){@Override public SharedPreferences getSharedPreferences(String name,int mode){return name.equals("dashboard_layout")?broken:super.getSharedPreferences(name,mode);}};try{restore(failing,incoming,true,true,false);throw new AssertionError("Failed commit reported success");}catch(java.io.IOException expected){}check(before.equals(p.getAll()),"Failed commit rolls back full snapshot");
    }
    void largeConfigurationRoundTrip()throws Exception{
        JSONObject root=fixture("large");JSONArray pages=new JSONArray(),widgets=new JSONArray();String hash=String.join("",Collections.nCopies(64,"a"));
        for(int p=0;p<64;p++){String id=p==0?"page-large":"large-"+p;pages.put(new JSONObject().put("id",id).put("title","Page "+p));for(int cell=0;cell<40;cell++)widgets.put(new JSONObject().put("id","large-widget-"+p+"-"+cell).put("type","digital").put("page",id).put("title","Valeur du véhicule "+cell).put("x",cell%8).put("y",cell/8).put("w",1).put("h",1).put("source",new JSONObject().put("key","dbc").put("dbc",hash).put("bus","Confort").put("signal","182:SPEED").put("label","Vitesse du véhicule").put("unit","km/h")));}
        for(int n=0;n<widgets.length();n++){JSONObject item=widgets.getJSONObject(n);item.put("inputs",new JSONObject().put("trigger",new JSONObject(item.getJSONObject("source").toString())));}
        root.put("pages",pages).put("widgets",widgets);Object full=parse(root);String encoded=encode(full);check(encoded.getBytes("UTF-8").length>2*1024*1024,"Full ordinary dashboard exercises export above former two MiB limit");
        Object round=call("read",new Class<?>[]{java.io.InputStream.class},new java.io.ByteArrayInputStream(encoded.getBytes("UTF-8")));check(json(round).getJSONArray("pages").length()==64&&json(round).getJSONArray("widgets").length()==2560,"64 full pages remain importable and exportable without truncation");
    }
    void individualSelectionAndCapacity()throws Exception{
        JSONObject source=fixture("same");source.getJSONArray("pages").put(new JSONObject().put("id","discarded").put("title","Discarded"));
        JSONObject discarded=new JSONObject(source.getJSONArray("widgets").getJSONObject(0).toString()).put("id","discarded-widget").put("page","discarded");
        discarded.getJSONObject("source").put("dbc",String.join("",Collections.nCopies(64,"b")));source.getJSONArray("widgets").put(discarded);source.put("selectedPage","discarded");
        Object incoming=parse(source);String unchanged=encode(incoming);
        Object selected=call("select",new Class<?>[]{document,Set.class,Set.class,boolean.class},incoming,new HashSet<>(Arrays.asList("page-same")),Collections.emptySet(),false);
        JSONObject partial=json(selected);check(partial.getJSONArray("pages").length()==1&&partial.getJSONArray("widgets").length()==1&&!flag(selected,"hasOverlays"),"Individual selection imports only complete selected pages; no implicit overlays");
        Method incompatible=document.getDeclaredMethod("incompatible",String.class);incompatible.setAccessible(true);check(((Integer)incompatible.invoke(selected,String.join("",Collections.nCopies(64,"a"))))==0,"Unselected references do not affect compatibility");
        check(unchanged.equals(encode(incoming)),"Individual selection is detached");
        Object old=parse(fixture("same"));JSONObject appended=json(compose(old,selected,true,false,true));check(appended.getJSONArray("pages").getJSONObject(1).getString("title").equals("same (2)"),"Append suffix prevents duplicate titles");
        appended=json(compose(parse(appended),selected,true,false,true));check(appended.getJSONArray("pages").getJSONObject(2).getString("title").equals("same (3)"),"Repeated append assigns next free suffix");
        JSONObject replacement=json(compose(old,incoming,true,false,false));check(replacement.getString("selectedPage").equals("page-same"),"Replace opens first imported page, not source active page");
        JSONObject full=fixture("many");JSONArray many=new JSONArray();for(int n=0;n<64;n++)many.put(new JSONObject().put("id",n==0?"page-many":"many-"+n).put("title","Page "+n));full.put("pages",many);Object capacity=parse(full);
        try{compose(capacity,selected,true,false,true);throw new AssertionError("Accepted append beyond 64 active pages");}catch(IllegalArgumentException expected){}
        many.put(new JSONObject().put("id","recovered").put("title","Recovered"));Object recovered=parse(full);check(json(recovered).getJSONArray("pages").length()==65,"Recovered oversize document remains readable without truncation");
        check(json(compose(recovered,select(incoming,false,true),false,true,false)).getJSONArray("pages").length()==65,"Overlay restore preserves existing recovered pages above cap");
        JSONObject legacy=fixture("legacy");legacy.getJSONArray("widgets").getJSONObject(0).put("type","rt3Odb").put("renderer","cockpit_panel");Object obsolete=parse(legacy);String before=encode(obsolete);
        check(((Integer)call("obsoleteCount",new Class<?>[]{document},obsolete))==1,"Legacy centre item remains visible to migration preview");
        Object sanitized=call("withoutObsolete",new Class<?>[]{document},obsolete);check(json(sanitized).getJSONArray("widgets").length()==0&&json(sanitized).getJSONArray("pages").length()==1,"Selected obsolete widget removed without deleting its personal page");check(before.equals(encode(obsolete)),"Preview sanitization never mutates loaded file");
        legacy.getJSONArray("widgets").getJSONObject(0).put("type","vehicleCentre").put("renderer","shortcut");Object shortcut=parse(legacy);check(json(shortcut).getJSONArray("widgets").getJSONObject(0).getString("type").equals("vehicleCentre")&&json(shortcut).getJSONArray("widgets").getJSONObject(0).getString("renderer").equals("shortcut"),"Real legacy centre shortcut keeps type and renderer for explicit removal preview");
        JSONObject empty=fixture("empty").put("overlays",new JSONArray()).put("overlayPositions",new JSONObject());Object emptyDoc=parse(empty);
        Object explicitEmpty=call("select",new Class<?>[]{document,Set.class,Set.class,boolean.class,boolean.class},emptyDoc,Collections.emptySet(),Collections.emptySet(),false,true);check(flag(explicitEmpty,"hasOverlays")&&!flag(explicitEmpty,"hasPages"),"Explicit empty overlay selection can clear overlays without changing pages");
    }
    void favorites(Context c)throws Exception{
        String hash=String.join("",Collections.nCopies(64,"a"));
        JSONObject entry=new JSONObject().put("dbc",hash).put("bus","Confort").put("signal","182:SPEED").put("name","Ma vitesse");
        JSONObject root=fixture("favorites").put("version",3).put("favoriteSignals",new JSONArray().put(entry));
        Object full=parse(root);check(flag(full,"hasFavorites"),"v3 favorites section available");
        Class<?>[] selection={document,boolean.class,boolean.class,boolean.class};
        Object only=call("select",selection,full,false,false,true);JSONObject selected=json(only);
        check(selected.getJSONArray("sections").toString().equals("[\"favorites\"]")&&selected.getJSONArray("widgets").length()==0&&selected.getJSONArray("overlays").length()==0,"Export only favorites");
        Class<?>[] restoration={Context.class,document,boolean.class,boolean.class,boolean.class,boolean.class,boolean.class};
        SharedPreferences p=c.getSharedPreferences("dashboard_layout",0);
        call("restore",restoration,c,only,false,false,false,true,false);
        check(new JSONArray(p.getString("favorite_signals","[]")).getJSONObject(0).getString("name").equals("Ma vitesse"),"Favorite persisted");
        JSONObject other=new JSONObject(entry.toString()).put("bus","Chargeur CD").put("name","Bus CD");
        root.put("favoriteSignals",new JSONArray().put(new JSONObject(entry.toString()).put("name","Nom distant")).put(other));
        call("restore",restoration,c,parse(root),false,false,false,true,true);
        JSONArray merged=new JSONArray(p.getString("favorite_signals","[]"));
        check(merged.length()==2&&merged.getJSONObject(0).getString("name").equals("Ma vitesse")&&merged.getJSONObject(1).getString("bus").equals("Chargeur CD"),"Merge retains local name and distinct buses");
        Object old=parse(fixture("old"));check(!flag(old,"hasFavorites"),"Old file has no favorites section");
        call("restore",new Class<?>[]{Context.class,document},c,old);
        check(new JSONArray(p.getString("favorite_signals","[]")).length()==2,"Old restore preserves favorites");
        root.put("favoriteSignals",new JSONArray());call("restore",restoration,c,parse(root),false,false,false,true,false);
        check(new JSONArray(p.getString("favorite_signals","[]")).length()==0,"Explicit empty replacement clears favorites");
        Object undo=parse(new JSONObject(p.getString("previous_backup","{}")));call("restore",new Class<?>[]{Context.class,document},c,undo);
        check(new JSONArray(p.getString("favorite_signals","[]")).length()==2,"Undo restores favorites");
        String before=p.getString("favorite_signals","");root.put("favoriteSignals",new JSONArray().put(entry).put(entry));invalid(root);
        root.put("favoriteSignals",new JSONArray().put(new JSONObject(entry.toString()).put("bus","unknown")));invalid(root);
        root.put("favoriteSignals",new JSONArray().put(new JSONObject(entry.toString()).put("name"," ")));invalid(root);
        check(before.equals(p.getString("favorite_signals","")),"Rejected imports do not mutate favorites");
        p.edit().remove("favorite_signals").commit();
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    @Override public void onStart(){Bundle result=new Bundle();Context target=getTargetContext();Context isolated=new ContextWrapper(target){@Override public SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences("dashboard_selection_test_"+name,mode);}};try{backup=target.getClassLoader().loadClass("com.fensoft.c4.DashboardBackup");document=target.getClassLoader().loadClass("com.fensoft.c4.DashboardBackup$Document");isolated.getSharedPreferences("dashboard_layout",0).edit().clear().putString("widgets","[]").putString("overlays","[]").putString("overlay_positions","{}").commit();runCases(isolated);result.putString("stream","PASS dashboard backup selection / append engine\n");finish(Activity.RESULT_OK,result);}catch(Throwable e){result.putString("stream","FAIL "+e+"\n");finish(Activity.RESULT_CANCELED,result);}finally{for(String store:new String[]{"dashboard_layout","dashboard_overlay_positions","rt3_associations","rt3_association_names","MainActivity","vehicle_dbc"})isolated.getSharedPreferences(store,0).edit().clear().commit();}}
}
