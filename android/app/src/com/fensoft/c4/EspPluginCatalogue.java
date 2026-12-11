package com.fensoft.c4;
import java.util.*;

/** Local plugin identities are independent of their editable document names. */
final class EspPluginCatalogue {
 private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
 static final class Entry {
  final String id,type,name,json;
  Entry(String id,String type,String name,String json){this.id=id;this.type=type;this.name=name;this.json=json;}
 }
 void put(Entry entry){
  if(entry==null||entry.id==null||!entry.id.matches("[a-z0-9_-]{1,48}"))throw new IllegalArgumentException("Identifiant plugin invalide");
  if(!"esp".equals(entry.type))throw new IllegalArgumentException("Type de plugin non pris en charge");
  if(entry.name==null||entry.name.trim().isEmpty()||entry.name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>64)throw new IllegalArgumentException("Nom plugin requis (64 octets maximum)");
  if(entry.json==null||entry.json.length()>65536)throw new IllegalArgumentException("Document plugin trop volumineux");
  if(!entries.containsKey(entry.id)&&entries.size()>=16)throw new IllegalArgumentException("16 plugins maximum");
  entries.put(entry.id,entry);
 }
 Entry get(String id){return entries.get(id);}
 void remove(String id){entries.remove(id);}
 List<Entry> entries(){return Collections.unmodifiableList(new ArrayList<>(entries.values()));}
}
