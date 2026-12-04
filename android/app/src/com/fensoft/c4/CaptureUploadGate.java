package com.fensoft.c4;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Serializes capture delivery with destructive queue operations in this process. */
final class CaptureUploadGate {
    static final CaptureUploadGate SHARED=new CaptureUploadGate();
    interface Transfer {boolean run(Lease lease)throws Exception;}
    private final Object delivery=new Object(),mutations=new Object();
    private final AtomicLong generation=new AtomicLong();
    private final AtomicReference<Closeable> active=new AtomicReference<>();
    private volatile boolean cancelling;
    final class Lease {
        private final long version;
        private Closeable connection;
        private Lease(long version){this.version=version;}
        void requireCurrent()throws IOException{if(cancelling||generation.get()!=version)throw new IOException("Envoi CAN annulé");}
        void attach(Closeable connection)throws IOException{
            if(this.connection!=null)throw new IllegalStateException("Connection already registered");
            this.connection=connection;active.set(connection);requireCurrent();
        }
    }
    boolean transfer(Transfer work)throws Exception{
        synchronized(delivery){
            if(cancelling)return false;
            Lease lease=new Lease(generation.get());
            try{lease.requireCurrent();return work.run(lease);}
            finally{active.compareAndSet(lease.connection,null);}
        }
    }
    /** Returns only after the active transfer has exited and mutation has committed. */
    void cancelAndRun(Runnable mutation){
        synchronized(mutations){
            cancelling=true;generation.incrementAndGet();
            try{
                Closeable connection=active.get();
                if(connection!=null)try{connection.close();}catch(IOException|RuntimeException ignored){}
                synchronized(delivery){mutation.run();}
            }finally{cancelling=false;}
        }
    }
}
