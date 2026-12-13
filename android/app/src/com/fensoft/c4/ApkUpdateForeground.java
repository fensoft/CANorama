package com.fensoft.c4;

/** Main-thread lifecycle state; never holds an Activity, dialog, or queued UI callback. */
final class ApkUpdateForeground {
    private boolean resumed,closed,prompting,manualReady;
    private String pendingInstall;
    void resume(){if(!closed)resumed=true;}
    void pause(){resumed=false;}
    void close(){closed=true;resumed=false;pendingInstall=null;manualReady=false;}
    boolean active(){return resumed&&!closed;}
    void requestReady(boolean manual){if(!closed)manualReady|=manual;}
    boolean offer(int version,int prompted,Runnable show,Runnable record){
        if(!active()||prompting||(!manualReady&&prompted>=version))return false;
        prompting=true;
        try{show.run();}catch(RuntimeException failure){prompting=false;throw failure;}
        // A stopped activity or failed window must never consume the ready offer.
        record.run();manualReady=false;return true;
    }
    void dismiss(){prompting=false;}
    void requestInstall(String uri){if(!closed)pendingInstall=uri;}
    String pendingInstall(){return pendingInstall;}
    void cancelInstall(String uri){if(uri.equals(pendingInstall))pendingInstall=null;}
    boolean install(String uri,Runnable launch){
        if(!active()||!uri.equals(pendingInstall))return false;
        pendingInstall=null;launch.run();return true;
    }
}
