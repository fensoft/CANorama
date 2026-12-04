package com.fensoft.c4;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class CaptureUploadGateTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    static void await(CountDownLatch event)throws Exception{check(event.await(5,TimeUnit.SECONDS),"Timed out waiting for test event");}
    public static void main(String[] args)throws Exception{
        CaptureUploadGate gate=new CaptureUploadGate();
        CountDownLatch started=new CountDownLatch(1),disconnected=new CountDownLatch(1),mutationStarted=new CountDownLatch(1),finishMutation=new CountDownLatch(1);
        AtomicBoolean requestFinished=new AtomicBoolean(),queued=new AtomicBoolean(true),cancelled=new AtomicBoolean(),lateSent=new AtomicBoolean();
        AtomicReference<Throwable> error=new AtomicReference<>();
        Thread upload=new Thread(()->{try{gate.transfer(lease->{lease.attach(()->disconnected.countDown());started.countDown();await(disconnected);try{lease.requireCurrent();}catch(IOException expected){cancelled.set(true);}requestFinished.set(true);return false;});}catch(Throwable e){error.set(e);}});
        upload.start();await(started);
        Thread removal=new Thread(()->{try{gate.cancelAndRun(()->{check(requestFinished.get(),"Mutation must wait for active request to leave");queued.set(false);mutationStarted.countDown();try{await(finishMutation);}catch(Exception e){throw new RuntimeException(e);}});}catch(Throwable e){error.set(e);}});
        removal.start();await(mutationStarted);
        Thread later=new Thread(()->{try{gate.transfer(lease->{lateSent.set(queued.get());return false;});}catch(Throwable e){error.set(e);}});
        later.start();finishMutation.countDown();upload.join(5000);removal.join(5000);later.join(5000);
        check(!upload.isAlive()&&!removal.isAlive()&&!later.isAlive(),"Cancellation must terminate");
        if(error.get()!=null)throw new AssertionError(error.get());
        check(cancelled.get(),"Cancellation invalidates the old network lease");
        check(!queued.get()&&!lateSent.get(),"No old queued payload can start after deletion");
        AtomicBoolean fresh=new AtomicBoolean();gate.transfer(lease->{lease.requireCurrent();fresh.set(true);return true;});
        check(fresh.get(),"New uploads remain possible after cancellation");
        try{gate.transfer(lease->{throw new IOException("failed request");});throw new AssertionError("Expected I/O error");}catch(IOException expected){}
        AtomicBoolean purged=new AtomicBoolean();gate.cancelAndRun(()->purged.set(true));check(purged.get(),"Failed uploads release the gate for purge");
        System.out.println("PASS CaptureUploadGateTest: disconnect, lease invalidation, purge ordering, no stale send, recovery");
    }
}
