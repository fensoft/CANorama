package com.fensoft.c4;

import java.io.IOException;

/** Cache is one atomic record, never shared across paired account identities. */
final class FavoriteAddressesCache {
    interface Storage {String scope();String document();long fetchedAt();boolean write(String scope,String document,long fetchedAt);}
    interface Identity {String current();}
    static final class Saved {
        final FavoriteAddressesClient.Snapshot snapshot;final long fetchedAt;
        Saved(FavoriteAddressesClient.Snapshot snapshot,long fetchedAt){this.snapshot=snapshot;this.fetchedAt=fetchedAt;}
    }
    private static final Object LOCK=new Object();
    private final Storage storage;private final Identity identity;
    FavoriteAddressesCache(Storage storage,Identity identity){this.storage=storage;this.identity=identity;}
    Saved load(String scope,String device){synchronized(LOCK){
        if(!scope.equals(identity.current()))return null;
        if(!scope.equals(storage.scope())){storage.write("","",0);return null;}
        try{return new Saved(FavoriteAddressesClient.parse(storage.document(),device),storage.fetchedAt());}catch(IOException error){return null;}
    }}
    boolean store(String scope,FavoriteAddressesClient.Snapshot snapshot,long fetchedAt){synchronized(LOCK){
        if(!scope.equals(identity.current()))return false;
        // A slower concurrent refresh cannot replace a newer acknowledged revision.
        Saved previous=load(scope,snapshot.device);if(previous!=null&&previous.snapshot.revision>snapshot.revision)return true;
        return storage.write(scope,snapshot.document,fetchedAt);
    }}
}
