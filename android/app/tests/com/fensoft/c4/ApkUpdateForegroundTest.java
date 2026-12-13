package com.fensoft.c4;

/** Production foreground gate exercised with a fake dialog/installer, never Android UI. */
public final class ApkUpdateForegroundTest {
    static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
    public static void main(String[] args){
        ApkUpdateForeground gate=new ApkUpdateForeground();int[] shown={0},prompted={0},installs={0};
        Runnable show=()->shown[0]++,record=()->prompted[0]=2;
        gate.resume();gate.pause();gate.requestReady(false);
        check(!gate.offer(2,prompted[0],show,record));check(shown[0]==0&&prompted[0]==0);
        gate.resume();check(gate.offer(2,prompted[0],show,record));check(shown[0]==1&&prompted[0]==2);
        gate.dismiss();gate.pause();gate.resume();check(!gate.offer(2,prompted[0],show,record));check(shown[0]==1);
        // A user-requested ready offer completed while paused is retained until resume.
        gate.pause();gate.requestReady(true);check(!gate.offer(2,prompted[0],show,record));
        gate.resume();check(gate.offer(2,prompted[0],show,record));gate.dismiss();check(shown[0]==2);
        // Verification can finish after Home; installer launch waits and is consumed once.
        gate.requestInstall("verified-uri");gate.pause();check(!gate.install("verified-uri",()->installs[0]++));check(installs[0]==0&&gate.pendingInstall()!=null);
        gate.resume();check(gate.install("verified-uri",()->installs[0]++));check(installs[0]==1&&gate.pendingInstall()==null);
        check(!gate.install("verified-uri",()->installs[0]++));
        // Window/show failure must not mark the version offered, and must be retryable.
        gate.requestReady(false);
        try{gate.offer(3,prompted[0],()->{throw new IllegalStateException("window unavailable");},()->prompted[0]=3);throw new AssertionError();}catch(IllegalStateException expected){}
        check(prompted[0]==2);check(gate.offer(3,prompted[0],show,()->prompted[0]=3));gate.dismiss();
        gate.close();check(!gate.active());check(!gate.offer(4,prompted[0],show,record));
        gate.requestInstall("after-close");gate.resume();check(!gate.install("after-close",()->installs[0]++));
        System.out.println("PASS ApkUpdateForegroundTest ("+checks+" checks)");
    }
}
