package com.fensoft.c4;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** Android private persistence and existing C4 pairing configuration; never stores a new token. */
final class FavoriteAddressesStore {
    private static final String PREFS="ha_favorite_addresses_v1";
    private final Context context;
    private final FavoriteAddressesCache cache;
    private final FavoriteAddressesOutbox outbox;
    private final SharedPreferences preferences;
    private static final AtomicBoolean SYNCING=new AtomicBoolean();
    private static final Object STATE=new Object();
    static final class View {
        final FavoriteAddressesCache.Saved confirmed;final List<FavoriteAddressesClient.Entry> items;final Set<String> pendingIds;final int pending;final String error;
        View(FavoriteAddressesCache.Saved confirmed,List<FavoriteAddressesClient.Entry> items,Set<String> pendingIds,int pending,String error){this.confirmed=confirmed;this.items=items;this.pendingIds=pendingIds;this.pending=pending;this.error=error;}
        Map<String,String> favorites(){Map<String,String> result=new LinkedHashMap<>();for(FavoriteAddressesClient.Entry entry:items)if(entry.enabled)result.put(entry.name,entry.address);return result;}
    }
    FavoriteAddressesStore(Context c){
        context=c.getApplicationContext();SharedPreferences prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);preferences=prefs;
        cache=new FavoriteAddressesCache(new FavoriteAddressesCache.Storage(){
            public String scope(){return prefs.getString("scope","");}
            public String document(){return prefs.getString("document","");}
            public long fetchedAt(){return prefs.getLong("fetched_at",0);}
            public boolean write(String scope,String document,long fetchedAt){return prefs.edit().putString("scope",scope).putString("document",document).putLong("fetched_at",fetchedAt).commit();}
        },this::currentScope);
        outbox=new FavoriteAddressesOutbox(new FavoriteAddressesOutbox.Storage(){
            public String read(String scope){return prefs.getString("queue."+scope,"");}
            public boolean write(String scope,String document){String key="queue."+scope,before=prefs.getString(key,"");boolean saved=prefs.edit().putString(key,document).commit();if(!saved)prefs.edit().putString(key,before).commit();return saved;}
        },this::currentScope);
    }
    static boolean configured(Context context){Map<String,?> p=context.getSharedPreferences("sync",0).getAll();return !preference(p,"url").trim().isEmpty()||!preference(p,"token").trim().isEmpty();}
    private static String preference(Map<String,?> p,String key){Object value=p.get(key);return value instanceof String?(String)value:"";}
    FavoriteAddressesClient client()throws IOException{
        // Share the existing dashboard pairing lock when a legacy installation has no device ID yet.
        synchronized(DashboardCloudClient.class){
            SharedPreferences prefs=context.getSharedPreferences("sync",0);Map<String,?> p=prefs.getAll();String device=preference(p,"device");
            String url=preference(p,"url"),token=preference(p,"token");
            if(url.trim().isEmpty()||token.trim().isEmpty())throw new IOException("Configurez et appairez Home Assistant dans Synchronisation.");
            if(device.isEmpty()){device=UUID.randomUUID().toString();if(!prefs.edit().putString("device",device).commit())throw new IOException("Impossible d'enregistrer l'identifiant de synchronisation.");}
            return new FavoriteAddressesClient(url,token,device,u->(HttpsURLConnection)u.openConnection());
        }
    }
    String currentScope(){try{return client().scope;}catch(IOException error){return "";}}
    FavoriteAddressesCache.Saved cached(){try{FavoriteAddressesClient client=client();return cache.load(client.scope,client.device);}catch(IOException error){cache.load("","");return null;}}
    FavoriteAddressesCache.Saved refresh(FavoriteAddressesClient client)throws IOException{
        FavoriteAddressesClient.Snapshot result=client.download();
        if(!cache.store(client.scope,result,System.currentTimeMillis()))throw new IOException("Compte modifié ou cache non enregistré. Rechargez les adresses.");
        FavoriteAddressesCache.Saved saved=cache.load(client.scope,client.device);
        if(saved==null)throw new IOException("Compte Home Assistant modifié pendant le chargement. Rechargez les adresses.");
        return saved;
    }
    View view(FavoriteAddressesClient client)throws IOException{synchronized(STATE){
        if(!client.scope.equals(currentScope()))throw new IOException("Compte Home Assistant modifié. Rechargez la liste.");
        FavoriteAddressesCache.Saved saved=cache.load(client.scope,client.device);
        return new View(saved,outbox.overlay(client.scope,client.device,saved==null?null:saved.snapshot),outbox.pendingIds(client.scope,client.device),outbox.count(client.scope,client.device),preferences.getString("error."+client.scope,""));
    }}
    View view()throws IOException{return view(client());}
    void change(String expectedScope,String action,String id,String name,String address,boolean enabled)throws IOException{synchronized(STATE){
        FavoriteAddressesClient client=client();if(!expectedScope.equals(client.scope))throw new IOException("Compte modifié. Fermez puis rouvrez le formulaire.");View current=view(client);
        if(!action.equals("remove")){
            FavoriteAddressesClient.value(name,address,enabled);
            if(action.equals("add")&&current.items.size()>=200)throw new IOException("200 adresses maximum. Supprimez une adresse avant d'en ajouter.");
            for(FavoriteAddressesClient.Entry row:current.items)if(!row.id.equals(id)&&VoiceCommands.normalize(row.name).equals(VoiceCommands.normalize(name)))throw new IOException("Ce nom existe déjà.");
        }
        String rowId=action.equals("add")?UUID.randomUUID().toString():id;
        outbox.enqueue(client.scope,client.device,FavoriteAddressesOutbox.Operation.create(client.device,action,rowId,name,address,enabled));
    }}
    void discard(String expectedScope)throws IOException{synchronized(STATE){FavoriteAddressesClient client=client();if(!expectedScope.equals(client.scope))throw new IOException("Compte modifié. Aucun changement abandonné.");outbox.discard(client.scope,client.device);preferences.edit().remove("error."+client.scope).commit();}}
    boolean sync(FavoriteAddressesClient client)throws IOException{return sync(client,50);}
    private boolean sync(FavoriteAddressesClient client,int limit)throws IOException{
        if(!SYNCING.compareAndSet(false,true))return false;
        try{
            refresh(client); // Pull HA changes even if the outbox head is subsequently rejected.
            for(int sent=0;sent<limit&&!Thread.currentThread().isInterrupted();sent++){
                FavoriteAddressesOutbox.Operation head=outbox.head(client.scope,client.device);if(head==null)break;
                FavoriteAddressesClient.Snapshot acknowledged=client.apply(head);
                // Crash before dequeue is safe: retry the exact receipt UUID/body. Never dequeue before the cache commit.
                synchronized(STATE){
                    if(!cache.store(client.scope,acknowledged,System.currentTimeMillis()))throw new IOException("Compte modifié ou cache non enregistré. Modification conservée.");
                    if(!outbox.acknowledge(client.scope,client.device,head))throw new IOException("File ou compte modifié pendant la synchronisation. Rechargez la liste.");
                }
            }
            if(client.scope.equals(currentScope()))preferences.edit().remove("error."+client.scope).commit();
            return true;
        }catch(IOException error){if(client.scope.equals(currentScope()))preferences.edit().putString("error."+client.scope,error.getMessage()).commit();throw error;}
        finally{SYNCING.set(false);}
    }
    static void backgroundSync(Context context){
        FavoriteAddressesStore store=new FavoriteAddressesStore(context);
        try{store.sync(store.client(),1);}catch(IOException ignored){/* Retained scoped queue + sanitized status; never log addresses or pairing secrets. */}
    }
}
