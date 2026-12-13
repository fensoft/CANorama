package com.fensoft.c4;

import java.util.Arrays;

public final class C5UpdatePolicyTest {
    private static int checks;
    private static final String A=repeat('a'),B=repeat('b'),C=repeat('c');
    private static String repeat(char c){char[] value=new char[64];Arrays.fill(value,c);return new String(value);}
    private static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private static void rejects(Runnable action){checks++;try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("Expected rejection");}
    public static void main(String[] args){
        C5UpdatePolicy.Profile recovery=new C5UpdatePolicy.Profile("c5-v0.1","1.0.0",new int[]{1},16777216,0x20000,0x1e0000,A,4096,B,C,"c5-v0.1.bin");
        C5UpdatePolicy.Device recoveryDevice=new C5UpdatePolicy.Device(1,16777216,0x20000,0x1e0000,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false);
        check(C5UpdatePolicy.select(Arrays.asList(recovery),recoveryDevice)==recovery,"Select recovery layout without ROM migration");
        rejects(()->C5UpdatePolicy.select(Arrays.asList(recovery),new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false)));
        C5UpdatePolicy.Profile old=new C5UpdatePolicy.Profile("c5-v0.1","1.0.0",new int[]{1},16777216,65536,2031616,A,4096,B,C,"c5-v0.1.bin");
        C5UpdatePolicy.Profile modern=new C5UpdatePolicy.Profile("c5-v1.x","1.0.0",new int[]{100,102},16777216,65536,2031616,A,4096,B,C,"c5-v1.x.bin");
        for(int revision:new int[]{1,100,102}){
            C5UpdatePolicy.Device device=new C5UpdatePolicy.Device(revision,16777216,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false);
            C5UpdatePolicy.Profile selected=C5UpdatePolicy.select(Arrays.asList(old,modern),device);
            check(selected==(revision==1?old:modern),"Select exact hardware profile");
            check(C5UpdatePolicy.needsUpdate(selected,device),"Upgrade known earlier version");
        }
        C5UpdatePolicy.Device same=new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","1.0.0",C,"001122334455",false,false);
        rejects(()->C5UpdatePolicy.needsRecoveryUpdate(old,same,false));
        check(!C5UpdatePolicy.needsRecoveryUpdate(old,same,true),"Valid recovery identity follows normal version policy");
        check(!C5UpdatePolicy.needsUpdate(old,same),"Healthy running matching ELF is current");
        check(C5UpdatePolicy.compareVersions("1.0.0","v0.1.1-14-gabcdef0-dirty")>0,"Recognize legacy git-describe version");
        rejects(()->C5UpdatePolicy.compareVersions("1.0.0","unidentified"));
        for(int revision:new int[]{0,2,101,103,200})rejects(()->C5UpdatePolicy.select(Arrays.asList(old,modern),new C5UpdatePolicy.Device(revision,16777216,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false)));
        rejects(()->C5UpdatePolicy.select(Arrays.asList(old,old),same));
        rejects(()->C5UpdatePolicy.select(Arrays.asList(old),new C5UpdatePolicy.Device(1,8388608,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false)));
        rejects(()->C5UpdatePolicy.select(Arrays.asList(old),new C5UpdatePolicy.Device(1,16777216,65536,2031616,B,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,false)));
        rejects(()->C5UpdatePolicy.needsUpdate(old,new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"Other_project","0.1.1",B,"001122334455",false,false)));
        check(C5UpdatePolicy.needsUpdate(old,new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","2.0.0",B,"001122334455",false,false)),"Selected older stable version is applied");
        for(String dev:new String[]{"v0.1.1-9-gc673ee6-dirty","1.0.0-dev","1.0.0-dev.42","1.0.0-dirty","abcdef012-dirty","dev"}){
            check(!C5UpdatePolicy.needsUpdate(old,new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge",dev,B,"001122334455",false,false)),"Never overwrite development firmware: "+dev);
        }
        check(!C5UpdatePolicy.needsUpdate(old,new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","1.0.0",B,"001122334455",false,false)),"Same version does not auto-update just for a different ELF");
        rejects(()->C5UpdatePolicy.needsUpdate(old,new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","unknown",B,"001122334455",false,false)));
        rejects(()->C5UpdatePolicy.select(Arrays.asList(old),new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",true,false)));
        rejects(()->C5UpdatePolicy.select(Arrays.asList(old),new C5UpdatePolicy.Device(1,16777216,65536,2031616,A,"RT3_CAN_bridge","0.1.1",B,"001122334455",false,true)));
        rejects(()->new C5UpdatePolicy.Profile("c5-v0.1","1.0.0",new int[]{1},16777216,65536,2031616,A,4096,B,C,"../other.bin"));
        rejects(()->new C5UpdatePolicy.Profile("c5-v0.1","1.0.0",new int[]{1},16777216,65536,2031616,A,2031617,B,C,"c5-v0.1.bin"));
        System.out.println("PASS "+checks+" C5 profile/alignment/development/security/data-boundary policy checks");
    }
}
