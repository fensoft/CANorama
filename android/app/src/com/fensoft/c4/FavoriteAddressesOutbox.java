package com.fensoft.c4;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Durable FIFO of exact request bodies. Never coalesce, re-ID, or silently drop a change. */
final class FavoriteAddressesOutbox {
    interface Storage {String read(String scope);boolean write(String scope,String document);}
    interface Identity {String current();}
    private static final Object LOCK=new Object();
    private final Storage storage;private final Identity identity;
    FavoriteAddressesOutbox(Storage storage,Identity identity){this.storage=storage;this.identity=identity;}
    static final class Operation {
        final String operationId,id,device,action,payload;final FavoriteAddressesClient.Entry value;
        private Operation(String operationId,String id,String device,String action,String payload,FavoriteAddressesClient.Entry value){this.operationId=operationId;this.id=id;this.device=device;this.action=action;this.payload=payload;this.value=value;}
        static Operation create(String device,String action,String id,String name,String address,boolean enabled)throws IOException{
            try{return parse(new JSONObject().put("device_id",device).put("operation_id",UUID.randomUUID().toString()).put("id",id).put("action",action).put("value",action.equals("remove")?JSONObject.NULL:FavoriteAddressesClient.value(name,address,enabled)).toString(),device);}
            catch(JSONException error){throw new IOException("Modification invalide.");}
        }
        static Operation parse(String payload,String device)throws IOException{
            Object raw=FavoriteAddressesClient.json(payload);if(!(raw instanceof JSONObject))throw new IOException("File de changements invalide.");JSONObject doc=(JSONObject)raw;
            try{
                if(doc.length()!=5||!device.equals(doc.opt("device_id"))||!(doc.opt("operation_id") instanceof String)||!(doc.opt("id") instanceof String)||!(doc.opt("action") instanceof String))throw new IOException("Modification liée à un autre appareil ou invalide.");
                String operationId=(String)doc.opt("operation_id"),id=(String)doc.opt("id"),action=(String)doc.opt("action");FavoriteAddressesClient.uuid(operationId);FavoriteAddressesClient.uuid(id);
                if(!Arrays.asList("add","edit","remove").contains(action))throw new IOException("Action de favori invalide.");FavoriteAddressesClient.Entry entry=null;
                if(action.equals("remove")){if(!doc.has("value")||!doc.isNull("value"))throw new IOException("Suppression de favori invalide.");}
                else{Object value=doc.opt("value");if(!(value instanceof JSONObject))throw new IOException("Adresse de modification absente.");JSONObject v=(JSONObject)value;
                    if(v.length()!=3||!(v.opt("name") instanceof String)||!(v.opt("address") instanceof String)||!(v.opt("enabled") instanceof Boolean))throw new IOException("Adresse de modification invalide.");
                    String name=(String)v.opt("name"),address=(String)v.opt("address");boolean enabled=(Boolean)v.opt("enabled");FavoriteAddressesClient.value(name,address,enabled);entry=new FavoriteAddressesClient.Entry(id,name,address,enabled);
                }
                return new Operation(operationId,id,device,action,payload,entry);
            }catch(RuntimeException error){throw new IOException("File de changements invalide.");}
        }
    }
    private List<Operation> read(String scope,String device)throws IOException{
        requireScope(scope);String saved=storage.read(scope);List<Operation> result=new ArrayList<>();if(saved.isEmpty())return result;
        Object value=FavoriteAddressesClient.json(saved);if(!(value instanceof JSONArray))throw new IOException("File locale illisible. Aucun changement n'a été abandonné.");JSONArray array=(JSONArray)value;
        if(array.length()>500)throw new IOException("File locale trop longue.");Set<String> ids=new HashSet<>();
        for(int i=0;i<array.length();i++){if(!(array.opt(i) instanceof String))throw new IOException("File locale invalide.");Operation op=Operation.parse((String)array.opt(i),device);if(!ids.add(op.operationId))throw new IOException("Identifiants de file dupliqués.");result.add(op);}return result;
    }
    private void write(String scope,List<Operation> operations)throws IOException{
        requireScope(scope);JSONArray array=new JSONArray();for(Operation operation:operations)array.put(operation.payload);String encoded=array.toString();
        if(encoded.getBytes(StandardCharsets.UTF_8).length>FavoriteAddressesClient.MAX_BYTES||operations.size()>500)throw new IOException("File pleine. Synchronisez avant d'ajouter un changement.");
        if(!storage.write(scope,encoded))throw new IOException("Impossible d'enregistrer la modification ; elle n'a pas été ajoutée.");
    }
    private void requireScope(String scope)throws IOException{if(scope.isEmpty()||!scope.equals(identity.current()))throw new IOException("Compte Home Assistant modifié. Rechargez la liste.");}
    int count(String scope,String device)throws IOException{synchronized(LOCK){return read(scope,device).size();}}
    Set<String> pendingIds(String scope,String device)throws IOException{synchronized(LOCK){Set<String> result=new HashSet<>();for(Operation op:read(scope,device))result.add(op.id);return result;}}
    Operation head(String scope,String device)throws IOException{synchronized(LOCK){List<Operation> all=read(scope,device);return all.isEmpty()?null:all.get(0);}}
    void enqueue(String scope,String device,Operation operation)throws IOException{synchronized(LOCK){
        Operation checked=Operation.parse(operation.payload,device);List<Operation> all=read(scope,device);for(Operation old:all)if(old.operationId.equals(checked.operationId))throw new IOException("Modification déjà en attente.");all.add(checked);write(scope,all);
    }}
    boolean acknowledge(String scope,String device,Operation expected)throws IOException{synchronized(LOCK){
        if(!scope.equals(identity.current()))return false;List<Operation> all=read(scope,device);if(all.isEmpty()||!all.get(0).payload.equals(expected.payload))return false;all.remove(0);write(scope,all);return true;
    }}
    void discard(String scope,String device)throws IOException{synchronized(LOCK){requireScope(scope);if(!storage.write(scope,"[]"))throw new IOException("Impossible d'abandonner les changements.");}}
    List<FavoriteAddressesClient.Entry> overlay(String scope,String device,FavoriteAddressesClient.Snapshot confirmed)throws IOException{synchronized(LOCK){
        Map<String,FavoriteAddressesClient.Entry> rows=new LinkedHashMap<>();if(confirmed!=null){if(!device.equals(confirmed.device))throw new IOException("Cache d'un autre appareil.");for(FavoriteAddressesClient.Entry entry:confirmed.items)rows.put(entry.id,entry);}
        for(Operation op:read(scope,device)){if(op.action.equals("remove"))rows.remove(op.id);else rows.put(op.id,op.value);}return new ArrayList<>(rows.values());
    }}
}
