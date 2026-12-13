package com.fensoft.c4;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class C5FirmwareRepositoryTest {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    interface Action{void run()throws Exception;}
    static void rejected(Action action)throws Exception{boolean failed=false;try{action.run();}catch(IOException|IllegalArgumentException expected){failed=true;}check(failed,"unsafe firmware accepted");}
    static byte[] image(int revision)throws Exception{
        byte[] b=new byte[304];b[0]=(byte)0xe9;b[1]=1;b[3]=0x40;b[12]=23;b[15]=(byte)revision;b[17]=(byte)(revision==1?99:199);
        b[28]=0;b[29]=1;byte[] magic={(byte)0x32,0x54,(byte)0xcd,(byte)0xab};System.arraycopy(magic,0,b,32,4);
        System.arraycopy("1.0.0".getBytes("US-ASCII"),0,b,48,5);System.arraycopy(C5UpdatePolicy.PROJECT.getBytes("US-ASCII"),0,b,80,C5UpdatePolicy.PROJECT.length());
        Arrays.fill(b,176,208,(byte)7);int xor=0xef;for(int n=32;n<288;n++)xor^=b[n]&255;b[303]=(byte)xor;return b;
    }
    static final class Fixture {
        final Map<String,byte[]> files=new HashMap<>();final List<C5UpdatePolicy.Profile> profiles=new ArrayList<>();int fetches;
        Fixture()throws Exception{
            files.put("firmware-index.json",new byte[]{1});
            for(String id:Arrays.asList("c5-v0.1","c5-v1.x")){
                int rev=id.equals("c5-v0.1")?1:100;byte[] b=image(rev);String asset=id+".bin";files.put(asset,b);
                profiles.add(new C5UpdatePolicy.Profile(id,"1.0.0",rev==1?new int[]{1}:new int[]{100,102},C5UpdatePolicy.FLASH_BYTES,C5UpdatePolicy.APP_OFFSET,C5UpdatePolicy.APP_SIZE,repeat("a",64),b.length,C5RomFlasher.digest("SHA-256",b),repeat("07",32),asset));
            }
        }
        C5FirmwareRepository.Manifest decode(byte[] raw)throws IOException{if(raw.length!=1||raw[0]!=1)throw new IOException("bad index");return ()->profiles;}
        byte[] fetch(String name,int limit)throws IOException{fetches++;byte[] b=files.get(name);if(b==null)throw new IOException("404");return b;}
    }
    static String repeat(String s,int n){StringBuilder b=new StringBuilder();while(n-->0)b.append(s);return b.toString();}
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("fw-source-").toFile();Fixture f=new Fixture();
        check(C5FirmwareRepository.version("", "1.0.0").equals("1.0.0"),"default version");
        check(C5FirmwareRepository.version("2.1.0", "1.0.0").equals("2.1.0"),"override version");
        for(String bad:Arrays.asList("../1.0.0","latest","1.0.0?x","01.0.0","99999999999999999999.0.0"))rejected(()->C5FirmwareRepository.version(bad,"1.0.0"));
        check(C5FirmwareRepository.url("1.0.0","firmware-index.json").equals("https://github.com/fensoft/CANorama/releases/download/v1.0.0/firmware-index.json"),"exact release URL");
        rejected(()->C5FirmwareRepository.url("1.0.0","../app.bin"));
        C5FirmwareRepository.Prepared bundled=C5FirmwareRepository.load("1.0.0",root,f::fetch,(name,limit)->{throw new AssertionError("bundled must stay offline");},f::decode);
        check(bundled.image(f.profiles.get(0)).length==304,"embedded firmware");
        f.fetches=0;C5FirmwareRepository.load("1.0.0",root,null,f::fetch,f::decode);check(f.fetches==3,"dev downloads complete bundle");
        C5FirmwareRepository.load("1.0.0",root,null,(name,limit)->{throw new AssertionError("cache must stay offline");},f::decode);
        Files.write(new File(root,"1.0.0.bundle").toPath(),new byte[]{0});f.fetches=0;
        C5FirmwareRepository.load("1.0.0",root,null,f::fetch,f::decode);check(f.fetches==3,"corrupt cache redownloaded");
        rejected(()->C5FirmwareRepository.load("2.0.0",root,null,f::fetch,f::decode));check(!new File(root,"2.0.0.bundle").exists(),"wrong version not cached");
        File incomplete=new File(root,"incomplete");rejected(()->C5FirmwareRepository.load("1.0.0",incomplete,null,(name,limit)->{if(name.endsWith("v1.x.bin"))throw new IOException("offline");return f.fetch(name,limit);},f::decode));
        check(!new File(incomplete,"1.0.0.bundle").exists(),"partial download not cached");
        f.files.get("c5-v0.1.bin")[60]^=1;
        rejected(()->C5FirmwareRepository.load("1.0.0",new File(root,"tampered"),null,f::fetch,f::decode));
        rejected(()->C5FirmwareRepository.load("1.0.0",root,f::fetch,(name,limit)->{throw new AssertionError("bad embedded must not fall back");},f::decode));
        int[] missingFetches={0};
        rejected(()->C5FirmwareRepository.load("1.0.0",new File(root,"missing"),null,(name,limit)->{missingFetches[0]++;check(name.equals("firmware-index.json"),"no alternate release");throw new IOException("404");},f::decode));
        check(missingFetches[0]==1,"missing release must not try latest");
        rejected(()->C5FirmwareRepository.readBounded(new ByteArrayInputStream(new byte[11]),10));
        Fixture huge=new Fixture();huge.files.put("firmware-index.json",new byte[131073]);rejected(()->C5FirmwareRepository.load("1.0.0",new File(root,"huge"),null,huge::fetch,huge::decode));
        Fixture mixed=new Fixture();mixed.profiles.remove(1);rejected(()->C5FirmwareRepository.load("1.0.0",new File(root,"single"),null,mixed::fetch,mixed::decode));
        Fixture local=new Fixture();File localCache=new File(root,"local-cache");C5FirmwareRepository.load("1.0.0",localCache,null,local::fetch,local::decode);local.fetches=0;
        C5FirmwareRepository.replaceLocal("1.0.0",localCache,local::fetch,local::decode);check(local.fetches==3,"Explicit local replacement must verify all source bytes even with a valid cache");
        local.files.get("c5-v0.1.bin")[60]^=1;rejected(()->C5FirmwareRepository.replaceLocal("1.0.0",localCache,local::fetch,local::decode));Fixture original=new Fixture();C5FirmwareRepository.load("1.0.0",localCache,null,(name,limit)->{throw new AssertionError("Rejected local source damaged the valid cache");},original::decode);
        Thread.currentThread().interrupt();rejected(()->C5FirmwareRepository.load("1.0.0",new File(root,"cancelled"),null,huge::fetch,huge::decode));Thread.interrupted();
        System.out.println("PASS firmware repository: "+checks+" checks (sources, versions, cache, corruption, partial/offline, cancellation)");
    }
}
