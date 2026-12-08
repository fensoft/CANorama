package com.fensoft.c4;

import android.content.*;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Portable, versioned dashboard data. Validate the entire document before any write. */
final class DashboardBackup {
    static final int MAX_BYTES=32*1024*1024;
    static final String FORMAT="CANorama.dashboard";
    static final class Document {
        final String name,description;final List<DashboardLayout.Item> widgets,overlays;final JSONObject positions;final JSONArray pages,favorites;final String selectedPage;final boolean hasPages,hasOverlays,hasFavorites;
        final Set<String> references=new HashSet<>();private final JSONObject root;
        Document(JSONObject root,List<DashboardLayout.Item> widgets,List<DashboardLayout.Item> overlays,JSONObject positions,boolean hasPages,boolean hasOverlays,boolean hasFavorites){this.hasPages=hasPages;this.hasOverlays=hasOverlays;this.hasFavorites=hasFavorites;favorites=hasFavorites?root.optJSONArray("favoriteSignals"):new JSONArray();this.root=root;this.widgets=widgets;this.overlays=overlays;this.positions=positions;pages=hasPages?root.optJSONArray("pages"):DashboardPages.defaults();selectedPage=hasPages?root.optString("selectedPage"):DashboardLayout.HOME_PAGE;name=root.optString("name","Tableau de bord");description=root.optString("description","");for(DashboardLayout.Item i:widgets)references(i);for(DashboardLayout.Item i:overlays)references(i);for(int n=0;n<favorites.length();n++)references.add(favorites.optJSONObject(n).optString("dbc"));}
        private void references(DashboardLayout.Item i){if(i.source.key.equals("dbc"))references.add(i.source.dbc);for(DashboardLayout.Source s:i.inputs.values())if(s.key.equals("dbc"))references.add(s.dbc);for(DashboardLayout.Source s:OverlayConditions.sources(i.condition))if(s.key.equals("dbc"))references.add(s.dbc);}
        String encode(){return root.toString();}
        int incompatible(String fingerprint){int count=0;for(String hash:references)if(!hash.equals(fingerprint))count++;return count;}
    }
    static Document parse(String text){
        require(text!=null&&text.getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES,"Fichier trop volumineux (32 Mio maximum)");
        try{
            if(text.startsWith("\ufeff"))text=text.substring(1);JSONTokener tokener=new JSONTokener(text);Object value=tokener.nextValue();require(value instanceof JSONObject&&tokener.nextClean()==0,"Le fichier doit contenir un seul objet JSON");JSONObject root=(JSONObject)value;
            require(FORMAT.equals(root.optString("format")),"Ce fichier n’est pas une sauvegarde CANorama");integer(root,"version",1,1,3);integer(root,"columns",8,8,8);integer(root,"rows",5,5,5);
            require(root.has("version")&&root.has("columns")&&root.has("rows"),"Version ou dimensions absentes");
            require(root.optJSONArray("widgets")!=null&&root.optJSONArray("overlays")!=null,"Widgets ou overlays absents");
            boolean hasPages=true,hasOverlays=true,hasFavorites=root.has("favoriteSignals");
            require(!hasFavorites||root.getInt("version")==3,"Favoris non pris en charge par cette version");
            if(root.has("sections")){
                JSONArray sections=root.getJSONArray("sections");require(sections.length()>0&&sections.length()<=3,"Sélection de sections invalide");Set<String> seen=new HashSet<>();
                for(int n=0;n<sections.length();n++){Object section=sections.get(n);require(section instanceof String&&(section.equals("pages")||section.equals("overlays")||section.equals("favorites")&&root.getInt("version")==3)&&seen.add((String)section),"Section inconnue ou en double");}
                require(!seen.contains("favorites")||hasFavorites,"Favoris absents du fichier");
                require(!hasFavorites||seen.contains("favorites"),"Favoris présents dans une section exclue");
                hasPages=seen.contains("pages");hasOverlays=seen.contains("overlays");hasFavorites=seen.contains("favorites");
            }
            require(hasPages||root.getJSONArray("widgets").length()==0,"Widgets présents dans une section exclue");require(hasOverlays||root.getJSONArray("overlays").length()==0,"Overlays présents dans une section exclue");
            boolean legacy=root.getInt("version")==1;
            JSONArray pages=legacy||!hasPages?DashboardPages.defaults():root.getJSONArray("pages");DashboardPages.validate(pages);
            String selected=legacy||!hasPages?DashboardLayout.HOME_PAGE:string(root,"selectedPage",DashboardPages.id(pages,0),128);require(DashboardPages.index(pages,selected)>=0,"Page sélectionnée absente");
            Set<String> ids=new HashSet<>();List<DashboardLayout.Item> widgets=items(root.getJSONArray("widgets"),false,ids,legacy?1:pages.length()),overlays=items(root.getJSONArray("overlays"),true,ids,pages.length());
            for(DashboardLayout.Item i:widgets)require(DashboardPages.index(pages,i.page)>=0,"Widget lié à une page absente");
            root.put("version",3);if(hasFavorites)root.put("favoriteSignals",FavoriteSignals.validate(root.getJSONArray("favoriteSignals")));if(hasPages)root.put("pages",pages).put("selectedPage",selected);else{root.remove("pages");root.remove("selectedPage");}
            JSONObject positions=root.has("overlayPositions")?root.getJSONObject("overlayPositions"):new JSONObject();Set<String> overlayIds=new HashSet<>();for(DashboardLayout.Item i:overlays)overlayIds.add(i.id);
            require(hasOverlays||positions.length()==0,"Positions présentes dans une section exclue");Iterator<String> keys=positions.keys();while(keys.hasNext()){String id=keys.next();require(overlayIds.contains(id),"Position liée à un overlay absent");JSONObject p=positions.getJSONObject(id);require(Arrays.asList(DashboardEditor.POSITIONS).contains(p.optString("anchor")),"Ancrage invalide");double x=number(p,"x",0),y=number(p,"y",0);require(x>=0&&x<=1&&y>=0&&y<=1,"Position d’overlay hors écran");}
            root.put("widgets",new JSONArray(DashboardConfig.encode(widgets))).put("overlays",new JSONArray(DashboardConfig.encode(overlays))).put("overlayPositions",positions);
            require(root.toString().getBytes(StandardCharsets.UTF_8).length<=MAX_BYTES,"Configuration normalisée trop volumineuse (32 Mio maximum)");
            return new Document(root,widgets,overlays,positions,hasPages,hasOverlays,hasFavorites);
        }catch(JSONException|ClassCastException e){throw new IllegalArgumentException("Sauvegarde JSON invalide : "+e.getMessage(),e);}
    }
    private static List<DashboardLayout.Item> items(JSONArray a,boolean overlay,Set<String> ids,int pageCount)throws JSONException{
        require(a.length()<=(overlay?64:Math.min(40*pageCount,DashboardLayout.MAX_WIDGETS)),"Trop d’éléments dans la sauvegarde");List<DashboardLayout.Item> result=new ArrayList<>();
        for(int n=0;n<a.length();n++){
            JSONObject o=a.getJSONObject(n);String id=string(o,"id","",128),type=string(o,"type","",64);require(!id.isEmpty()&&ids.add(id),"Identifiant d’élément absent ou en double");
            boolean obsolete=LegacyDashboardMigration.isObsoleteType(type);
            require(obsolete||DashboardLayout.type(type).id.equals(type),"Type de widget inconnu : "+type);String renderer=string(o,"renderer",obsolete?(type.equals("vehicleCentre")?"shortcut":"cockpit_panel"):DashboardLayout.type(type).renderer,64);boolean known=obsolete&&(renderer.equals("cockpit_panel")||renderer.equals("shortcut"));for(DashboardLayout.Type t:DashboardLayout.TYPES)known|=t.renderer.equals(renderer);require(known,"Présentation inconnue");require(C4Widgets.isPanel(type)==renderer.equals("vehicle_panel"),"Présentation incompatible avec le type de widget");
            string(o,"title",DashboardLayout.type(type).name,512);string(o,"unit","",128);string(o,"onText","",512);string(o,"offText","",512);
            String levelMode=string(o,"levelMode","direct",16);require(levelMode.equals("direct")||levelMode.equals("percent"),"Mode d’affichage de niveau inconnu");
            integer(o,"doors",5,3,5);require(o.optInt("doors",5)!=4,"Carrosserie inconnue");string(o,"page",DashboardLayout.HOME_PAGE,128);integer(o,"w",DashboardLayout.type(type).w,1,8);integer(o,"h",DashboardLayout.type(type).h,1,5);integer(o,"x",0,0,7);integer(o,"y",0,0,4);integer(o,"decimals",1,DashboardLayout.MIN_PRECISION,DashboardLayout.MAX_PRECISION);integer(o,"seconds",3,1,120);integer(o,"size",100,50,200);integer(o,"priority",50,0,100);integer(o,"color",0,Integer.MIN_VALUE,Integer.MAX_VALUE);
            double min=number(o,"min",DashboardLayout.type(type).min),max=number(o,"max",DashboardLayout.type(type).max);require(max>min,"Échelle de jauge invalide");number(o,"threshold",0);bool(o,"enabled");bool(o,"autoPrecision");
            OverlayConditions.validate(string(o,"condition","",16384));require(number(o,"hysteresis",0)>=0,"Hystérésis invalide");
            require(PortablePanels.isPanel(type)==renderer.equals("portable_panel"),"Présentation de panneau incompatible");
            require(obsolete?renderer.equals("cockpit_panel")||renderer.equals("shortcut"):!renderer.equals("cockpit_panel"),"Présentation cockpit incompatible");
            require(Arrays.asList(DashboardEditor.TRIGGERS).contains(o.optString("trigger",DashboardLayout.create(type).trigger)),"Déclencheur inconnu");require(Arrays.asList(DashboardEditor.POSITIONS).contains(o.optString("position","top_right")),"Position inconnue");
            if(o.has("source"))source(o.getJSONObject("source"));JSONObject inputs=o.has("inputs")?o.getJSONObject("inputs"):new JSONObject();require(inputs.length()<=16,"Trop de sources");Iterator<String> names=inputs.keys();while(names.hasNext()){String key=names.next();require(key.length()<=64,"Nom de source trop long");if(PortablePanels.isPanel(type))require(key.equals("trigger")||Arrays.asList(PortablePanels.keys(type)).contains(key),"Entrée du panneau inconnue");if(C4Widgets.isPanel(type))require(Arrays.asList(C4Widgets.keys(type)).contains(key),"Entrée du widget inconnue");source(inputs.getJSONObject(key));}
            List<DashboardLayout.Item> decoded=DashboardConfig.decode(new JSONArray().put(o).toString(),true);require(decoded.size()==1,"Élément illisible");DashboardLayout.Item item=decoded.get(0);
            if(!overlay)require(DashboardLayout.fits(result,item.id,item.page,item.x,item.y,item.w,item.h),"Widgets superposés ou hors de la grille 8 × 5");result.add(item);
        }return result;
    }
    static void source(JSONObject s)throws JSONException{
        String key=string(s,"key","",128);string(s,"label","",512);string(s,"unit","auto",128);String signal=string(s,"signal","",256),guard=string(s,"guardSignal","",256);string(s,"dbc","",128);string(s,"bus","Confort",64);
        if(key.equals("dbc")){require(s.optString("dbc").matches("[0-9a-f]{64}"),"Référence DBC invalide");require(!signal.isEmpty(),"Signal DBC absent");require(s.optString("bus","Confort").equals("Confort")||s.optString("bus").equals("Chargeur CD"),"Bus CAN inconnu");}
        require(guard.isEmpty()||key.equals("dbc"),"Validité DBC sans source DBC");for(String name:new String[]{"factor","offset","min","max","guardValue"})number(s,name,name.equals("factor")?1:0);bool(s,"bounded");
        if(s.optBoolean("bounded"))require(number(s,"max",7)>=number(s,"min",0),"Plage de signal invalide");
        VehicleModelSources.validate(string(s,"recipe","",8192));
    }
    private static void bool(JSONObject o,String key)throws JSONException{if(o.has(key))require(o.get(key) instanceof Boolean,"Booléen invalide : "+key);}
    private static String string(JSONObject o,String key,String fallback,int max)throws JSONException{if(!o.has(key))return fallback;Object v=o.get(key);require(v instanceof String&&((String)v).length()<=max,"Texte invalide : "+key);return (String)v;}
    private static double number(JSONObject o,String key,double fallback)throws JSONException{if(!o.has(key))return fallback;Object v=o.get(key);require(v instanceof Number,"Nombre invalide : "+key);double d=((Number)v).doubleValue();require(DashboardLayout.finite(d),"Nombre non fini : "+key);return d;}
    private static void integer(JSONObject o,String key,int fallback,int min,int max)throws JSONException{double value=number(o,key,fallback);require(value==Math.rint(value)&&value>=min&&value<=max,"Valeur hors limites : "+key);}
    private static void require(boolean value,String why){if(!value)throw new IllegalArgumentException(why);}
    static Document capture(Context c){
        try{
            DashboardConfig.initialize(c);DashboardConfig.positions(c);Map<String,?> saved=DashboardConfig.prefs(c).getAll();List<DashboardLayout.Item> widgets=DashboardConfig.decode((String)saved.get(DashboardConfig.WIDGETS),false),overlays=DashboardConfig.decode((String)saved.get(DashboardConfig.OVERLAYS),true);JSONObject all=new JSONObject((String)saved.get("overlay_positions")),positions=new JSONObject();for(DashboardLayout.Item i:overlays)if(all.has(i.id))positions.put(i.id,all.getJSONObject(i.id));
            DbcCatalogue active=VehicleDbc.getInstance(c).catalogue();SharedPreferences selection=c.getSharedPreferences("vehicle_dbc",0);String label=selection.getString("bridge_hash","").isEmpty()?selection.getString("label","DBC active"):"DBC ESP / Windows";JSONObject dbc=new JSONObject().put("sha256",active==null?"":active.fingerprint).put("label",label);
            JSONObject root=new JSONObject().put("format",FORMAT).put("version",2).put("pages",new JSONArray((String)saved.get("pages"))).put("selectedPage",saved.containsKey("selected_page")?saved.get("selected_page"):DashboardPages.id(new JSONArray((String)saved.get("pages")),0)).put("columns",8).put("rows",5).put("name","Mon tableau de bord").put("createdAt",System.currentTimeMillis()).put("dbc",dbc).put("widgets",new JSONArray(DashboardConfig.encode(widgets))).put("overlays",new JSONArray(DashboardConfig.encode(overlays))).put("overlayPositions",positions);
            root.put("version",3).put("favoriteSignals",FavoriteSignals.load(c));return parse(root.toString());
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    static void restore(Context c,Document doc)throws IOException{
        restore(c,doc,doc.hasPages,doc.hasOverlays,false,doc.hasFavorites,false);
    }
    static void restore(Context c,Document incoming,boolean pages,boolean overlays,boolean append)throws IOException{
        restore(c,incoming,pages,overlays,append,false,false);
    }
    static void restore(Context c,Document incoming,boolean pages,boolean overlays,boolean append,boolean favorites,boolean mergeFavorites)throws IOException{
        restoreState(c,incoming,pages,overlays,append,favorites,mergeFavorites,false);
    }
    static void restoreSnapshot(Context c,Document incoming)throws IOException{
        restoreState(c,incoming,incoming.hasPages,incoming.hasOverlays,false,incoming.hasFavorites,false,true);
    }
    private static void restoreState(Context c,Document incoming,boolean pages,boolean overlays,boolean append,boolean favorites,boolean mergeFavorites,boolean snapshot)throws IOException{
        // Capture once under the same lock as the single atomic restore commit.
        incoming=parse(incoming.encode());synchronized(DashboardConfig.class){Document current=capture(c);Document doc=compose(current,incoming,pages,overlays,append,favorites,mergeFavorites);String previous=current.encode();SharedPreferences p=DashboardConfig.prefs(c);Map<String,?> before=new HashMap<>(p.getAll());DbcCatalogue active=VehicleDbc.getInstance(c).catalogue();
            SharedPreferences.Editor editor=p.edit();
            if(favorites)editor.putString(FavoriteSignals.STORE,doc.favorites.toString());
            if(pages)editor.putString("pages",doc.pages.toString()).putString("selected_page",snapshot?incoming.selectedPage:doc.selectedPage).putString(DashboardConfig.WIDGETS,DashboardConfig.encode(doc.widgets));
            if(overlays)editor.putString(DashboardConfig.OVERLAYS,DashboardConfig.encode(doc.overlays)).putString("overlay_positions",doc.positions.toString());
            // Only replacement invalidates existing floating windows/history. Appended IDs
            // create their own slots while retained overlays keep their epoch and preview.
            if(overlays&&!append)editor.putLong("restore_revision",p.getLong("restore_revision",0)+1).remove("preview").remove("preview_until");
            boolean saved=editor.putString("previous_backup",previous).putString("migrated_dbc",active==null?"":active.fingerprint).commit();
            if(!saved){SharedPreferences.Editor rollback=p.edit();for(String key:new String[]{FavoriteSignals.STORE,"pages","selected_page",DashboardConfig.WIDGETS,DashboardConfig.OVERLAYS,"overlay_positions","previous_backup","migrated_dbc","restore_revision","preview","preview_until"}){Object old=before.get(key);if(old instanceof String)rollback.putString(key,(String)old);else if(old instanceof Long)rollback.putLong(key,(Long)old);else rollback.remove(key);}rollback.commit();throw new IOException("Impossible d’enregistrer la restauration ; configuration précédente conservée");}
        }
    }
    /** Return a detached export containing only explicitly selected, available sections. */
    static Document select(Document doc,boolean pages,boolean overlays){
        return select(doc,pages,overlays,false);
    }
    static Document select(Document doc,boolean pages,boolean overlays,boolean favorites){
        doc=parse(doc.encode());selection(doc,pages,overlays,favorites);
        try{
            JSONObject root=new JSONObject(doc.encode());JSONArray sections=new JSONArray();if(pages)sections.put("pages");if(overlays)sections.put("overlays");if(favorites)sections.put("favorites");else root.remove("favoriteSignals");root.put("sections",sections);
            if(!pages){root.put("widgets",new JSONArray());root.remove("pages");root.remove("selectedPage");}
            if(!overlays)root.put("overlays",new JSONArray()).put("overlayPositions",new JSONObject());
            return parse(root.toString());
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    /** Select whole pages and individual overlays, preserving source ordering and no hidden sections. */
    static Document select(Document doc,Set<String> pageIds,Set<String> overlayIds,boolean favorites){
        return select(doc,pageIds,overlayIds,favorites,false);
    }
    static Document select(Document doc,Set<String> pageIds,Set<String> overlayIds,boolean favorites,boolean emptyOverlays){
        require(pageIds!=null&&overlayIds!=null,"Sélection invalide");
        doc=parse(doc.encode());require(!emptyOverlays||doc.hasOverlays&&doc.overlays.isEmpty(),"La section overlays n’est pas vide");selection(doc,!pageIds.isEmpty(),!overlayIds.isEmpty()||emptyOverlays,favorites);
        try{
            JSONObject root=new JSONObject(doc.encode());JSONArray pages=new JSONArray(),widgets=new JSONArray(),overlays=new JSONArray();JSONObject positions=new JSONObject();
            Set<String> foundPages=new HashSet<>(),foundOverlays=new HashSet<>();
            for(int n=0;n<doc.pages.length()&&doc.hasPages;n++){JSONObject page=doc.pages.getJSONObject(n);if(pageIds.contains(page.getString("id"))){pages.put(page);foundPages.add(page.getString("id"));}}
            for(DashboardLayout.Item item:doc.widgets)if(pageIds.contains(item.page))widgets.put(DashboardConfig.json(item));
            for(DashboardLayout.Item item:doc.overlays)if(overlayIds.contains(item.id)){overlays.put(DashboardConfig.json(item));foundOverlays.add(item.id);if(doc.positions.has(item.id))positions.put(item.id,doc.positions.getJSONObject(item.id));}
            require(foundPages.equals(pageIds)&&foundOverlays.equals(overlayIds),"Page ou overlay sélectionné absent");
            JSONArray sections=new JSONArray();if(!pageIds.isEmpty()){sections.put("pages");root.put("pages",pages).put("selectedPage",DashboardPages.id(pages,0));}else{root.remove("pages");root.remove("selectedPage");}
            if(!overlayIds.isEmpty()||emptyOverlays)sections.put("overlays");if(favorites)sections.put("favorites");else root.remove("favoriteSignals");
            root.put("sections",sections).put("widgets",widgets).put("overlays",overlays).put("overlayPositions",positions);return parse(root.toString());
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    static int obsoleteCount(Document doc){int count=0;for(DashboardLayout.Item item:doc.widgets)if(LegacyDashboardMigration.isObsoleteType(item.type))count++;for(DashboardLayout.Item item:doc.overlays)if(LegacyDashboardMigration.isObsoleteType(item.type))count++;return count;}
    /** A detached import migration; call only for preview/application, never mutate its source. */
    static Document withoutObsolete(Document doc){
        try{JSONObject root=new JSONObject(doc.encode());JSONArray widgets=new JSONArray(),overlays=new JSONArray();JSONObject positions=new JSONObject();
            for(DashboardLayout.Item item:doc.widgets)if(!LegacyDashboardMigration.isObsoleteType(item.type))widgets.put(DashboardConfig.json(item));
            for(DashboardLayout.Item item:doc.overlays)if(!LegacyDashboardMigration.isObsoleteType(item.type)){overlays.put(DashboardConfig.json(item));if(doc.positions.has(item.id))positions.put(item.id,doc.positions.getJSONObject(item.id));}
            root.put("widgets",widgets).put("overlays",overlays).put("overlayPositions",positions);return parse(root.toString());
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    private static void selection(Document doc,boolean pages,boolean overlays,boolean favorites){require(pages||overlays||favorites,"Sélectionnez au moins une section");require(!pages||doc.hasPages,"Pages absentes du fichier");require(!overlays||doc.hasOverlays,"Overlays absents du fichier");require(!favorites||doc.hasFavorites,"Favoris absents du fichier");}
    /** Pure merge: validate a detached complete result before opening any preference editor. */
    static Document compose(Document current,Document incoming,boolean pages,boolean overlays,boolean append){
        return compose(current,incoming,pages,overlays,append,false,false);
    }
    static Document compose(Document current,Document incoming,boolean pages,boolean overlays,boolean append,boolean favorites,boolean mergeFavorites){
        current=parse(current.encode());incoming=withoutObsolete(parse(incoming.encode()));selection(incoming,pages,overlays,favorites);require(current.hasPages&&current.hasOverlays,"Configuration actuelle incomplète");
        try{
            JSONObject root=new JSONObject(current.encode()),source=new JSONObject(incoming.encode());root.remove("sections");
            if(favorites)root.put("favoriteSignals",append||mergeFavorites?FavoriteSignals.merge(current.favorites,incoming.favorites):FavoriteSignals.validate(incoming.favorites));
            JSONArray destinationPages=root.getJSONArray("pages"),destinationWidgets=root.getJSONArray("widgets"),destinationOverlays=root.getJSONArray("overlays");JSONObject destinationPositions=root.getJSONObject("overlayPositions");
            if(pages&&!append){destinationPages=new JSONArray();destinationWidgets=new JSONArray();}
            if(overlays&&!append){destinationOverlays=new JSONArray();destinationPositions=new JSONObject();}
            Set<String> used=new HashSet<>(),reserved=new HashSet<>();
            collectIds(destinationPages,used);collectIds(destinationWidgets,used);collectIds(destinationOverlays,used);reserved.addAll(used);
            collectIds(source.optJSONArray("pages"),reserved);collectIds(source.getJSONArray("widgets"),reserved);collectIds(source.getJSONArray("overlays"),reserved);
            Map<String,String> pageIds=new HashMap<>();
            if(pages){JSONArray imported=source.getJSONArray("pages");require(!append||destinationPages.length()+imported.length()<=DashboardLayout.MAX_PAGES,"Limite de "+DashboardLayout.MAX_PAGES+" pages : retirez "+Math.max(0,destinationPages.length()+imported.length()-DashboardLayout.MAX_PAGES)+" page(s) ou choisissez Tout remplacer");Set<String> titles=new HashSet<>();for(int n=0;n<destinationPages.length();n++)titles.add(DashboardPages.title(destinationPages,n));for(int n=0;n<imported.length();n++){JSONObject page=imported.getJSONObject(n);String old=page.getString("id"),id=identity(old,append,used,reserved);pageIds.put(old,id);page.put("id",id);if(append){String title=page.getString("title"),candidate=title;int suffix=2;while(titles.contains(candidate)){String tail=" ("+(suffix++)+")";candidate=title.substring(0,Math.min(title.length(),60-tail.length()))+tail;}page.put("title",candidate);titles.add(candidate);}destinationPages.put(page);}if(!append)root.put("selectedPage",DashboardPages.id(destinationPages,0));
                JSONArray widgets=source.getJSONArray("widgets");for(int n=0;n<widgets.length();n++){JSONObject widget=widgets.getJSONObject(n);widget.put("id",identity(widget.getString("id"),append,used,reserved));widget.put("page",pageIds.get(widget.getString("page")));destinationWidgets.put(widget);}}
            if(overlays){JSONArray imported=source.getJSONArray("overlays");int total=destinationOverlays.length()+imported.length();require(total<=64,"Limite de 64 overlays : "+total+" demandés. Retirez "+Math.max(0,total-64)+" overlay(s) ou choisissez Tout remplacer");JSONObject positions=source.getJSONObject("overlayPositions");for(int n=0;n<imported.length();n++){JSONObject overlay=imported.getJSONObject(n);String old=overlay.getString("id"),id=identity(old,append,used,reserved);overlay.put("id",id);destinationOverlays.put(overlay);if(positions.has(old))destinationPositions.put(id,positions.getJSONObject(old));}}
            root.put("pages",destinationPages).put("widgets",destinationWidgets).put("overlays",destinationOverlays).put("overlayPositions",destinationPositions);
            return parse(root.toString());
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    private static void collectIds(JSONArray values,Set<String> ids)throws JSONException{if(values!=null)for(int n=0;n<values.length();n++)ids.add(values.getJSONObject(n).getString("id"));}
    private static String identity(String old,boolean regenerate,Set<String> used,Set<String> reserved){String id=old;if(regenerate||used.contains(id)){do{id=UUID.randomUUID().toString();}while(reserved.contains(id));}used.add(id);reserved.add(id);return id;}
    static Document read(InputStream input)throws IOException{if(input==null)throw new IOException("Fichier indisponible");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;while((count=input.read(buffer))!=-1){if(bytes.size()+count>MAX_BYTES)throw new IOException("Sauvegarde limitée à 32 Mio");bytes.write(buffer,0,count);}try{return parse(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString());}catch(CharacterCodingException e){throw new IOException("Le fichier n’est pas en UTF-8",e);}}
    private DashboardBackup(){}
}
