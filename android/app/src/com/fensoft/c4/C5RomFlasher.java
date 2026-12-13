package com.fensoft.c4;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Fail-closed application-only ROM updater. No RAM stub, erase-all, reset or eFuse writes.
 * Register/protocol references: Espressif esptool loader.py run_spiflash_command,
 * flash_begin/flash_block/flash_md5sum and targets/esp32c5.py in both bundled toolchains.
 * A failed operation requires a fresh connection and full preflight; writes are not retried.
 */
public final class C5RomFlasher {
    public interface Progress { void onProgress(int written, int total); }
    public static final int APP_OFFSET=0x10000, APP_SIZE=0x1f0000, FLASH_SIZE=0x1000000;
    // C5 -> C6 -> C3 uses SPI_ADDR_REG_MSB=false: flash addresses are unshifted.
    private static final int SPI=0x60003000, BLOCK=1024;
    private final C5RomProtocol rom;
    private final Progress progress;private boolean romSynchronized;
    public static final class DeviceInfo {
        public final int revision,flashBytes,flashId,securityFlags;
        DeviceInfo(int revision,int flashBytes,int flashId,int securityFlags){this.revision=revision;this.flashBytes=flashBytes;this.flashId=flashId;this.securityFlags=securityFlags;}
    }
    public static final class Inspection {
        public final DeviceInfo device;
        public final String project,version,elfSha256,partitionTableSha256,deviceId;
        Inspection(DeviceInfo device,String project,String version,String elf,String partition,String id){this.device=device;this.project=project;this.version=version;elfSha256=elf;partitionTableSha256=partition;deviceId=id;}
    }
    public static final class Expected {
        public final String imageSha256,project,partitionTableSha256,deviceId,currentElfSha256,currentVersion;
        public final int revision;
        public Expected(String imageSha256,String project,int revision,String partitionTableSha256,String deviceId,String currentElfSha256,String currentVersion){this.imageSha256=imageSha256;this.project=project;this.revision=revision;this.partitionTableSha256=partitionTableSha256;this.deviceId=deviceId;this.currentElfSha256=currentElfSha256;this.currentVersion=currentVersion;}
    }
    public C5RomFlasher(C5RomProtocol.Transport transport,C5RomProtocol.Cancellation cancellation,Progress progress){rom=new C5RomProtocol(transport,cancellation);this.progress=progress;}
    public DeviceInfo detect()throws IOException{
        rom.beginOperation(120000);if(!romSynchronized){rom.sync();romSynchronized=true;}byte[] security=rom.command(0x14,new byte[0],0,2000).data;
        require(security.length==20,"Unsupported ROM security response");
        int flags=C5RomProtocol.u32(security,0),chip=C5RomProtocol.u32(security,12);
        require(chip==23,"Not an ESP32-C5");
        // Flags are deliberately fail-closed, including secure download and unknown future flags.
        require(flags==0 && security[4]==0,"Secured or previously encrypted device refused");
        int version=rom.readRegister(0x600b484c);int revision=((version>>>4)&3)*100+(version&15);
        validateSecurity(chip,flags,security[4]&255,revision);
        require(((version>>>26)&7)==0,"Unknown ESP32-C5 package");
        // Verify both generations' secure-boot fuse positions conservatively.
        int crypt=rom.readRegister(0x600b4834),secure=rom.readRegister(0x600b4838);
        require((crypt&(7<<18))==0 && (secure&((1<<20)|(1<<25)))==0,"Security eFuses prevent update");
        // Native USB does not reset RTC/SWD watchdogs on ROM entry. Match the
        // silicon-specific pinned esptool post-connect sequence (RAM registers only).
        int port=rom.readRegister(revision==1?0x4085f51c:0x4085f514);
        if(port==3){
            rom.writeRegister(0x600b1c18,0x50d83aa1);rom.writeRegister(0x600b1c00,0);rom.writeRegister(0x600b1c18,0);
            rom.writeRegister(0x600b1c20,0x50d83aa1);rom.writeRegister(0x600b1c1c,rom.readRegister(0x600b1c1c)|(1<<18));rom.writeRegister(0x600b1c20,0);
        }
        rom.command(0x0d,C5RomProtocol.words(0,0),0,2000);
        int id=spiRead(0x9f,-1,24);int exponent=(id>>>16)&255;
        require((id&255)!=0 && (id&255)!=255 && exponent==24,"Expected verified 16 MiB flash");
        // esptool configures the ROM flashchip RAM descriptor before any ROM MD5.
        rom.command(0x0b,C5RomProtocol.words(0,FLASH_SIZE,65536,4096,256,65535),0,2000);
        return new DeviceInfo(revision,1<<exponent,id,flags);
    }
    public Inspection inspect()throws IOException {
        DeviceInfo device=detect();
        int low=rom.readRegister(0x600b4844),high=rom.readRegister(0x600b4848)&65535;
        String id=String.format(java.util.Locale.ROOT,"%04x%08x",high,low);
        require(!id.equals("000000000000")&&!id.equals("ffffffffffff"),"Invalid device identity");
        byte[] table=readFlash(0x8000,4096);validatePartitionTable(table);
        byte[] current=readFlash(APP_OFFSET,288);
        require((current[0]&255)==0xe9 && C5RomProtocol.u16(current,12)==23 && C5RomProtocol.u32(current,32)==0xabcd5432,"Current application descriptor not proven");
        return new Inspection(device,cString(current,80,32),cString(current,48,32),hex(Arrays.copyOfRange(current,176,208)),digest("SHA-256",table),id);
    }
    public DeviceInfo flash(byte[] image,Expected expected)throws IOException{return flashPinned(image,expected,false);}
    /** Operator tool only. Never called by automatic firmware alignment or normal UI. */
    DeviceInfo flashLocalMaintenance(byte[] image,Expected expected,boolean replaceDevelopment)throws IOException{return flashPinned(image,expected,replaceDevelopment);}
    private DeviceInfo flashPinned(byte[] image,Expected expected,boolean replaceDevelopment)throws IOException{
        require(expected!=null,"Missing pinned update expectations");
        require(image!=null,"Missing firmware");image=image.clone();
        validateImage(image,expected.imageSha256,expected.project,expected.revision);
        require(expected.partitionTableSha256!=null&&expected.partitionTableSha256.matches("[0-9a-fA-F]{64}")&&expected.deviceId!=null&&expected.deviceId.matches("[0-9a-fA-F]{12}")&&expected.currentElfSha256!=null&&expected.currentElfSha256.matches("[0-9a-fA-F]{64}")&&expected.currentVersion!=null,"Unpinned device or partition expectations");
        Inspection current=inspect();DeviceInfo device=current.device;
        require(device.revision==expected.revision,"Firmware and chip revisions differ");
        require(current.deviceId.equalsIgnoreCase(expected.deviceId),"Connected device changed");
        require(current.partitionTableSha256.equalsIgnoreCase(expected.partitionTableSha256),"Partition sector digest mismatch");
        require(current.project.equals(expected.project),"Current project identity not proven");
        require(current.elfSha256.equalsIgnoreCase(expected.currentElfSha256)&&current.version.equals(expected.currentVersion),"Current application changed since inspection");
        // User-selected stable version alignment may go backwards; development is protected.
        require(replaceDevelopment||!C5FirmwareVersion.development(current.version),"Development firmware is protected");
        require((C5FirmwareVersion.stable(current.version)||(replaceDevelopment&&C5FirmwareVersion.development(current.version)))&&C5FirmwareVersion.stable(cString(image,48,32)),"Unknown firmware version refused");
        String targetElf=hex(Arrays.copyOfRange(image,176,208));
        if(targetElf.equalsIgnoreCase(current.elfSha256)) {
            byte[] existing=rom.command(0x13,C5RomProtocol.words(APP_OFFSET,image.length,0,0),0,60000).data;
            if(digest("MD5",image).equalsIgnoreCase(romDigest(existing)))return device;
            // A matching descriptor alone does not establish a complete previous write.
        }
        rom.beginOperation(600000);
        rom.command(0x0b,C5RomProtocol.words(0,FLASH_SIZE,65536,4096,256,65535),0,2000);
        int blocks=(image.length+BLOCK-1)/BLOCK,padded=blocks*BLOCK;
        require(padded<=APP_SIZE,"Application exceeds safe partition");
        // The only erase command: a fixed aligned range wholly inside factory. No retry.
        rom.checkCancelled();rom.command(2,C5RomProtocol.words(padded,blocks,BLOCK,APP_OFFSET,0),0,120000);
        for(int seq=0;seq<blocks;seq++){
            rom.checkCancelled();byte[] block=new byte[BLOCK];Arrays.fill(block,(byte)255);
            int start=seq*BLOCK,n=Math.min(BLOCK,image.length-start);System.arraycopy(image,start,block,0,n);
            byte[] data=new byte[16+BLOCK];System.arraycopy(C5RomProtocol.words(BLOCK,seq,0,0),0,data,0,16);System.arraycopy(block,0,data,16,BLOCK);
            rom.command(3,data,C5RomProtocol.checksum(block),5000);if(progress!=null)progress.onProgress(Math.min(image.length,start+BLOCK),image.length);
        }
        verifyApplicationDigest(image);
        // Remain in ROM; control-line reset/reconnect is a separate caller-owned operation.
        rom.command(4,C5RomProtocol.words(1),0,3000);return device;
    }
    /** Independent bounded read-only verification, including after an upload timeout. */
    void verifyApplicationDigest(byte[] image)throws IOException{
        require(image!=null&&image.length>=288&&image.length<=APP_SIZE,"Invalid application verification range");rom.beginOperation(60000);
        String actual=romDigest(rom.command(0x13,C5RomProtocol.words(APP_OFFSET,image.length,0,0),0,60000).data);require(digest("MD5",image).equalsIgnoreCase(actual),"ROM flash digest mismatch");
    }
    /** Read-only operator proof for the two data regions outside factory. */
    String preservedDataDigest(int offset,int length)throws IOException{
        require((offset==0x9000&&length==0x6000)||(offset==0x200000&&length==0xe00000),"Unexpected preserved data region");
        int timeout=Math.max(30000,((length+0xfffff)/0x100000)*8000+10000);rom.beginOperation(timeout);String value=romDigest(rom.command(0x13,C5RomProtocol.words(offset,length,0,0),0,timeout).data);
        require(value.matches("[0-9a-fA-F]{32}"),"Invalid preserved-data digest response");return value.toLowerCase(java.util.Locale.ROOT);
    }
    public static void validateSecurity(int chip,int flags,int crypt,int revision)throws IOException{
        require(chip==23,"Wrong chip family");require(flags==0&&crypt==0,"Unsupported security configuration");
        require(revision==1||revision==100||revision==102,"Unsupported C5 revision");
    }
    public static void validateImage(byte[] b,String sha,String project,int revision)throws IOException{
        validateSecurity(23,0,0,revision);require(b!=null&&b.length>=288&&b.length<=APP_SIZE,"Invalid application length");
        require(sha!=null&&sha.matches("[0-9a-fA-F]{64}")&&digest("SHA-256",b).equalsIgnoreCase(sha),"Firmware SHA-256 mismatch");
        require(project!=null&&project.length()>0&&project.length()<32,"Invalid project name");
        require((b[0]&255)==0xe9&&C5RomProtocol.u16(b,12)==23,"Invalid C5 image header");
        require(((b[3]&255)>>>4)==4,"Firmware must target 16 MiB flash");
        int min=C5RomProtocol.u16(b,15),max=C5RomProtocol.u16(b,17);
        require(min<=revision&&(max==65535||max>=revision),"Image revision range incompatible");
        require(C5RomProtocol.u32(b,32)==0xabcd5432&&project.equals(cString(b,80,32)),"Firmware project descriptor mismatch");
        String version=cString(b,48,32);compareVersions(version,version);
        int segments=b[1]&255,at=24,xor=0xef;require(segments>0&&segments<=16,"Invalid image segments");
        for(int s=0;s<segments;s++){require(at<=b.length-8,"Truncated image segment");int n=C5RomProtocol.u32(b,at+4);at+=8;require(n>=0&&n<=b.length-at,"Invalid image segment size");if(s==0)require(n>=256,"Missing application descriptor");for(int end=at+n;at<end;at++)xor^=b[at]&255;}
        int checksumAt=((at+16)/16)*16-1;require(checksumAt<b.length&&(b[checksumAt]&255)==xor,"Image checksum mismatch");
        int end=checksumAt+1;int appended=b[23]&255;require(appended==0||appended==1,"Invalid image hash flag");
        require(b.length==end+appended*32,"Unexpected application trailer");
        if(appended==1)require(digest("SHA-256",Arrays.copyOf(b,end)).equals(hex(Arrays.copyOfRange(b,end,b.length))),"Image appended SHA-256 mismatch");
    }
    public static void validatePartitionTable(byte[] b)throws IOException{
        require(b.length==4096,"Partition sector must be complete");String[] names={"nvs","phy_init","factory","storage"};int[] types={1,1,0,1},sub={2,1,0,0x83},offset={0x9000,0xf000,APP_OFFSET,0x200000},sizes={0x6000,0x1000,APP_SIZE,0xe00000};
        for(int i=0;i<4;i++){int at=i*32;require(C5RomProtocol.u16(b,at)==0x50aa&&(b[at+2]&255)==types[i]&&(b[at+3]&255)==sub[i]&&C5RomProtocol.u32(b,at+4)==offset[i]&&C5RomProtocol.u32(b,at+8)==sizes[i]&&names[i].equals(cString(b,at+12,16))&&C5RomProtocol.u32(b,at+28)==0,"Unsupported partition layout");}
        int end=128;if(C5RomProtocol.u16(b,end)==0xebeb){for(int i=130;i<144;i++)require((b[i]&255)==255,"Invalid partition MD5 entry");require(digest("MD5",Arrays.copyOf(b,128)).equals(hex(Arrays.copyOfRange(b,144,160))),"Partition table MD5 mismatch");end=160;}
        for(int i=end;i<b.length;i++)require((b[i]&255)==255,"Unknown partition entries or trailer");
    }
    private byte[] readFlash(int offset,int length)throws IOException{
        require(offset>=0&&length>0&&(long)offset+length<=FLASH_SIZE,"Invalid flash read range");
        byte[] b=new byte[length];int[] offsets={0x04,0x18,0x1c,0x20,0x28,0x58};int[] saved=new int[offsets.length];
        for(int i=0;i<saved.length;i++)saved[i]=rom.readRegister(SPI+offsets[i]);boolean complete=false;
        try {
            rom.writeRegister(SPI+0x18,0xd0000000);rom.writeRegister(SPI+0x20,0x70000003);rom.writeRegister(SPI+0x28,31);rom.writeRegister(SPI+0x1c,23<<26);
            for(int i=0;i<length;i+=4){rom.checkCancelled();rom.writeRegister(SPI+4,offset+i);rom.writeRegister(SPI+0x58,0);rom.writeRegister(SPI,1<<18);boolean done=false;
                for(int tries=0;tries<10;tries++)if((rom.readRegister(SPI)&(1<<18))==0){done=true;break;}require(done,"SPI read timed out");
                int value=rom.readRegister(SPI+0x58);for(int j=0;j<4&&i+j<length;j++)b[i+j]=(byte)(value>>>(j*8));
            }
            complete=true;return b;
        } finally { if(complete)for(int i=0;i<saved.length;i++)rom.writeRegister(SPI+offsets[i],saved[i]); }
    }
    private int spiRead(int command,int address,int bits)throws IOException{
        int[] offsets={0x04,0x18,0x1c,0x20,0x28,0x58};int[] saved=new int[offsets.length];for(int i=0;i<saved.length;i++)saved[i]=rom.readRegister(SPI+offsets[i]);
        IOException failure=null;try{
            rom.writeRegister(SPI+0x18,0x90000000|(address<0?0:0x40000000));rom.writeRegister(SPI+0x20,0x70000000|command);rom.writeRegister(SPI+0x28,bits-1);
            if(address>=0){rom.writeRegister(SPI+0x1c,23<<26);rom.writeRegister(SPI+4,address);}rom.writeRegister(SPI+0x58,0);rom.writeRegister(SPI,1<<18);
            boolean done=false;for(int tries=0;tries<10;tries++)if((rom.readRegister(SPI)&(1<<18))==0){done=true;break;}require(done,"SPI read timed out");return rom.readRegister(SPI+0x58);
        }catch(IOException e){failure=e;throw e;}finally{
            // Avoid further traffic after cancellation/disconnect; never mask the original failure.
            if(failure==null)for(int i=0;i<saved.length;i++)rom.writeRegister(SPI+offsets[i],saved[i]);
        }
    }
    private static String romDigest(byte[] result){return result.length==32?new String(result,StandardCharsets.US_ASCII):result.length==16?hex(result):"";}
    static int compareVersions(String target,String current)throws IOException {
        String pattern="v?([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:-[0-9]+-g[0-9a-fA-F]+(?:-dirty)?)?";
        java.util.regex.Matcher a=java.util.regex.Pattern.compile(pattern).matcher(target),b=java.util.regex.Pattern.compile(pattern).matcher(current);
        require(a.matches()&&b.matches(),"Unrecognized application version");
        try{for(int i=1;i<=3;i++){long x=Long.parseLong(a.group(i)),y=Long.parseLong(b.group(i));if(x!=y)return x<y?-1:1;}return 0;}catch(NumberFormatException e){throw new IOException("Unrecognized application version",e);}
    }
    private static String cString(byte[] b,int at,int max)throws IOException{int end=at;while(end<at+max&&b[end]!=0)end++;require(end<at+max,"Unterminated descriptor string");return new String(b,at,end-at,StandardCharsets.US_ASCII);}
    public static String digest(String algorithm,byte[] b)throws IOException{try{return hex(MessageDigest.getInstance(algorithm).digest(b));}catch(NoSuchAlgorithmException e){throw new IOException(e);}}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b){s.append(Character.forDigit((v>>>4)&15,16));s.append(Character.forDigit(v&15,16));}return s.toString();}
    private static void require(boolean valid,String message)throws IOException{if(!valid)throw new IOException(message);}
}
