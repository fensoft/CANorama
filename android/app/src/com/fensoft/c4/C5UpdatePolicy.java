package com.fensoft.c4;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Platform-independent, fail-closed eligibility for the fixed, data-preserving C5 layout. */
final class C5UpdatePolicy {
    static final String PROJECT="RT3_CAN_bridge";
    static final int FLASH_BYTES=0x1000000,APP_OFFSET=0x10000,APP_SIZE=0x1f0000;
    static final int RECOVERY_APP_OFFSET=0x20000,RECOVERY_APP_SIZE=0x1e0000;
    static boolean layout(int offset,int size){return offset==APP_OFFSET&&size==APP_SIZE||offset==RECOVERY_APP_OFFSET&&size==RECOVERY_APP_SIZE;}
    static final class Profile {
        final String id,version,partitionSha256,imageSha256,elfSha256,asset;
        final int[] revisions;final int flashBytes,appOffset,appSize,imageSize;
        Profile(String id,String version,int[] revisions,int flashBytes,int appOffset,int appSize,String partitionSha256,int imageSize,String imageSha256,String elfSha256,String asset){
            require(id!=null&&id.matches("c5-v[0-9a-z.]+"),"Invalid C5 profile ID");
            require(version!=null&&version.matches("[0-9]+\\.[0-9]+\\.[0-9]+"),"Invalid firmware version");
            require(revisions!=null&&revisions.length>0&&revisions.length<=3,"Invalid supported revisions");
            for(int n=0;n<revisions.length;n++){require(knownRevision(revisions[n]),"Unknown C5 revision");for(int k=0;k<n;k++)require(revisions[k]!=revisions[n],"Duplicate C5 revision");}
            require(flashBytes==FLASH_BYTES&&layout(appOffset,appSize),"Unsupported firmware partition layout");
            require(imageSize>=256&&imageSize<=appSize,"Firmware image size outside application partition");
            require(hash(partitionSha256)&&hash(imageSha256)&&hash(elfSha256),"Invalid firmware hash");
            require(asset!=null&&asset.matches("[a-z0-9][a-z0-9._-]{0,62}\\.bin")&&!asset.contains(".."),"Invalid firmware asset path");
            this.id=id;this.version=version;this.revisions=revisions.clone();this.flashBytes=flashBytes;this.appOffset=appOffset;this.appSize=appSize;this.partitionSha256=partitionSha256;this.imageSize=imageSize;this.imageSha256=imageSha256;this.elfSha256=elfSha256;this.asset=asset;
        }
        boolean supports(int revision){for(int value:revisions)if(value==revision)return true;return false;}
    }
    static final class Device {
        final int revision,flashBytes,appOffset,appSize;final String partitionSha256,project,version,elfSha256,id;final boolean secureBoot,encrypted;
        Device(int revision,int flashBytes,int appOffset,int appSize,String partitionSha256,String project,String version,String elfSha256,String id,boolean secureBoot,boolean encrypted){this.revision=revision;this.flashBytes=flashBytes;this.appOffset=appOffset;this.appSize=appSize;this.partitionSha256=partitionSha256;this.project=project;this.version=version;this.elfSha256=elfSha256;this.id=id;this.secureBoot=secureBoot;this.encrypted=encrypted;}
    }
    static Profile select(List<Profile> profiles,Device device){
        require(device!=null&&knownRevision(device.revision),"Unsupported C5 silicon revision");
        require(!device.secureBoot&&!device.encrypted,"Secured or encrypted C5 cannot be updated automatically");
        require(device.flashBytes==FLASH_BYTES&&layout(device.appOffset,device.appSize),"C5 flash size or partitions are incompatible");
        require(hash(device.partitionSha256),"C5 partition identity unavailable");
        Profile selected=null;
        for(Profile profile:profiles)if(profile.supports(device.revision)&&profile.flashBytes==device.flashBytes&&profile.appOffset==device.appOffset&&profile.appSize==device.appSize&&profile.partitionSha256.equals(device.partitionSha256)){
            require(selected==null,"Ambiguous C5 firmware profiles");selected=profile;
        }
        require(selected!=null,"No compatible bundled C5 firmware");return selected;
    }
    static boolean needsUpdate(Profile profile,Device device){
        require(select(java.util.Collections.singletonList(profile),device)==profile,"Firmware profile mismatch");
        require(PROJECT.equals(device.project),"Unknown firmware project");
        require(device.id!=null&&device.id.matches("[0-9a-f]{12}"),"C5 device identity unavailable");
        require(hash(device.elfSha256),"Installed firmware identity unavailable");
        return C5FirmwareVersion.replace(profile.version,device.version);
    }
    static boolean needsRecoveryUpdate(Profile profile,Device device,boolean applicationValid){
        // A corrupt image cannot establish whether the installed version is dev.
        // Keep automatic dev protection fail-closed; explicit operator tools can repair it.
        require(applicationValid,"Invalid C5 application requires explicit maintenance; automatic replacement refused");
        return needsUpdate(profile,device);
    }
    private static final Pattern VERSION=Pattern.compile("v?(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-[0-9]+-g[0-9a-fA-F]{7,40}(?:-dirty)?)?");
    static int compareVersions(String left,String right){
        Matcher a=VERSION.matcher(left==null?"":left),b=VERSION.matcher(right==null?"":right);
        require(a.matches()&&b.matches(),"Unrecognized installed firmware version");
        try{for(int n=1;n<=3;n++){long x=Long.parseLong(a.group(n)),y=Long.parseLong(b.group(n));if(x!=y)return x<y?-1:1;}return 0;}catch(NumberFormatException e){throw new IllegalArgumentException("Invalid firmware version",e);}
    }
    private static boolean knownRevision(int value){return value==1||value==100||value==102;}
    static boolean hash(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    private static void require(boolean value,String reason){if(!value)throw new IllegalArgumentException(reason);}
    private C5UpdatePolicy(){}
}
