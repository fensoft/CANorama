package com.fensoft.c4;

/** One process-wide job; persisted timestamps/cache belong to the backend, not an Activity. */
final class ApkUpdateEngine {
    static final int CURRENT=0, READY=1;
    interface Backend {
        boolean enabled();long lastSuccess();long lastAttempt();
        void attempted(long now);void succeeded(long now);
        UpdatePolicy.Release latest()throws Exception;
        boolean ready(UpdatePolicy.Release release)throws Exception;
        void clean(UpdatePolicy.Release release)throws Exception;
        void download(UpdatePolicy.Release release)throws Exception;
    }
    private boolean busy;
    synchronized boolean claim(Backend b,boolean manual,long now){
        if(busy||(!manual&&(!b.enabled()||(b.lastAttempt()<=b.lastSuccess()&&!UpdatePolicy.automaticDue(b.lastSuccess(),now))||!retryDue(b.lastAttempt(),now))))return false;
        busy=true;b.attempted(now);return true;
    }
    private static boolean retryDue(long last,long now){return last==0||now<last||now-last>=900000L;}
    int execute(Backend b,long now)throws Exception{
        try{
            UpdatePolicy.Release release=b.latest();
            b.clean(release);
            if(release!=null&&!b.ready(release))b.download(release);
            b.succeeded(now);return release==null?CURRENT:READY;
        }finally{synchronized(this){busy=false;}}
    }
}
