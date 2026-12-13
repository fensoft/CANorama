package com.fensoft.c4;

import java.io.*;

/** Fake HTTP/lifecycle contract: no network or Android installation occurs. */
public final class ApkUpdateEngineTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
    static class Fake implements ApkUpdateEngine.Backend {
        long success,attempt;int requests,downloads,ready;boolean enabled=true,offline,corrupt,badBody;UpdatePolicy.Release latest;
        Fake()throws Exception{latest=UpdatePolicy.parse(UpdatePolicyTest.metadata(),1,29);}
        public boolean enabled(){return enabled;}
        public long lastSuccess(){return success;}
        public long lastAttempt(){return attempt;}
        public void attempted(long now){attempt=now;}
        public void succeeded(long now){success=now;}
        public UpdatePolicy.Release latest()throws Exception{requests++;if(offline)throw new IOException("offline");return latest;}
        public boolean ready(UpdatePolicy.Release r){return !corrupt&&ready==r.versionCode;}
        public void clean(UpdatePolicy.Release r){if(r==null||ready!=r.versionCode||corrupt)ready=0;}
        public void download(UpdatePolicy.Release r)throws Exception{
            downloads++;
            // Fake HTTP body still goes through production length/hash verification.
            UpdatePolicy.copyVerified(new ByteArrayInputStream(new byte[]{97,98,(byte)(badBody?100:99)}),new ByteArrayOutputStream(),r);
            ready=r.versionCode;
        }
    }
    public static void main(String[] args)throws Exception{
        Fake f=new Fake();ApkUpdateEngine e=new ApkUpdateEngine();long now=100000000L;
        check(e.claim(f,false,now));check(!e.claim(f,true,now));check(e.execute(f,now)==ApkUpdateEngine.READY);check(f.downloads==1&&f.success==now);
        check(!e.claim(f,false,now+1000));check(e.claim(f,true,now+1000));e.execute(f,now+1000);check(f.downloads==1);
        // Process recreation retains readiness and does not redownload.
        e=new ApkUpdateEngine();check(e.claim(f,true,now+2000));e.execute(f,now+2000);check(f.downloads==1);
        f.offline=true;check(e.claim(f,true,now+3000));try{e.execute(f,now+3000);throw new AssertionError();}catch(IOException expected){}
        check(!e.claim(f,false,now+4000));check(!e.claim(f,false,now+4000));
        f.offline=false;check(e.claim(f,false,now+3000+900000));e.execute(f,now+903000);check(f.downloads==1);
        f.corrupt=true;check(e.claim(f,true,now+904000));e.execute(f,now+904000);check(f.downloads==2);f.corrupt=false;
        f.latest=null;check(e.claim(f,true,now+905000));check(e.execute(f,now+905000)==ApkUpdateEngine.CURRENT);check(f.ready==0);
        f.enabled=false;check(!e.claim(f,false,now+200000000));check(e.claim(f,true,now+200000000));e.execute(f,now+200000000);
        // A superseding latest version must not reuse an older APK.
        f.latest=new UpdatePolicy.Release("0.1.1",4,23,"","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",3,"");
        f.ready=2;check(e.claim(f,true,now+200000001));e.execute(f,now+200000001);check(f.ready==4&&f.downloads==3);
        f.enabled=true;f.ready=0;f.badBody=true;long success=f.success;
        check(e.claim(f,true,now+200000002));try{e.execute(f,now+200000002);throw new AssertionError();}catch(IOException expected){}
        check(f.success==success&&f.ready==0);check(!e.claim(f,false,now+200000003));
        f.badBody=false;check(e.claim(f,false,now+200900002));e.execute(f,now+200900002);check(f.ready==4);
        check(!e.claim(f,false,now+200900003));check(e.claim(f,false,now+200900002+86400000L));e.execute(f,now+200900002+86400000L);
        System.out.println("PASS ApkUpdateEngineTest ("+checks+" checks)");
    }
}
