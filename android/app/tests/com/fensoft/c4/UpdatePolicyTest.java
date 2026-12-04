package com.fensoft.c4;

import java.io.*;
import java.util.*;

/** These cases catch repository escapes, downgrade and untrusted/incomplete APK acceptance. */
public final class UpdatePolicyTest {
    interface Checked { void run() throws Exception; }
    static int checks;
    static void check(boolean value) { checks++; if (!value) throw new AssertionError("check " + checks); }
    static void rejects(Checked task) throws Exception { checks++; try { task.run(); } catch (IOException expected) { return; } throw new AssertionError("accepted unsafe input " + checks); }
    static Map<String,Object> metadata() {
        Map<String,Object> m=new HashMap<>();
        m.put("versionName","0.1.1");m.put("versionCode",2);m.put("packageName","com.fensoft.c4");m.put("minSdk",23);
        m.put("apkUrl","https://github.com/fensoft/CANorama/releases/download/v0.1.1/canorama-0.1.1.apk");
        m.put("releaseUrl","https://github.com/fensoft/CANorama/releases/tag/v0.1.1");
        m.put("sha256","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");m.put("sizeBytes",3);
        return m;
    }
    public static void main(String[] args) throws Exception {
        // Reflection makes absent production code a genuine failing assertion before implementation.
        try { Class.forName("com.fensoft.c4.UpdatePolicy"); } catch(ClassNotFoundException e) { throw new AssertionError("Updater policy is missing"); }
        exercise();
    }
    static void exercise() throws Exception {
        Map<String,Object> m=metadata();
        UpdatePolicy.Release r=UpdatePolicy.parse(m,1,29);check(r.versionCode==2);
        check(UpdatePolicy.parse(m,1,23).minSdk==23);
        check(UpdatePolicy.parse(m,2,29)==null);check(UpdatePolicy.parse(m,3,29)==null);
        for(String key:new String[]{"versionName","versionCode","packageName","minSdk","apkUrl","releaseUrl","sha256","sizeBytes"}) {
            Map<String,Object> bad=metadata();bad.remove(key);rejects(()->UpdatePolicy.parse(bad,1,29));
        }
        for(Object[] row:new Object[][]{{"packageName","evil.package"},{"sizeBytes",0},{"sizeBytes",134217729L},{"sizeBytes",3.5},{"versionCode",2.5},{"minSdk",30},{"sha256","abc"},{"versionName","../evil"},{"apkUrl","https://github.com/evil/CANorama/releases/download/v0.1.1/canorama-0.1.1.apk"},{"apkUrl","http://github.com/fensoft/CANorama/releases/download/v0.1.1/canorama-0.1.1.apk"},{"releaseUrl","https://github.com/fensoft/other/releases/tag/v0.1.1"}}) {
            Map<String,Object> bad=metadata();bad.put((String)row[0],row[1]);rejects(()->UpdatePolicy.parse(bad,1,29));
        }
        for(String url:new String[]{"http://release-assets.githubusercontent.com/a","https://github.com.evil/a","https://user@github.com/a","https://github.com:444/a","https://example.com/a","https://objects.githubusercontent.com/a#x","https://github.com/fensoft/CANorama/releases/../../other/file.apk","https://github.com/fensoft/CANorama/releases/%2e%2e/other.apk"})rejects(()->UpdatePolicy.checkDownloadUrl(url));
        UpdatePolicy.checkDownloadUrl("https://release-assets.githubusercontent.com/a?token=x");
        ByteArrayOutputStream out=new ByteArrayOutputStream();UpdatePolicy.copyVerified(new ByteArrayInputStream(new byte[]{97,98,99}),out,r);check(Arrays.equals(out.toByteArray(),new byte[]{97,98,99}));
        rejects(()->UpdatePolicy.copyVerified(new ByteArrayInputStream(new byte[]{97,98}),new ByteArrayOutputStream(),r));
        rejects(()->UpdatePolicy.copyVerified(new ByteArrayInputStream(new byte[]{97,98,99,100}),new ByteArrayOutputStream(),r));
        rejects(()->UpdatePolicy.copyVerified(new ByteArrayInputStream(new byte[]{97,98,100}),new ByteArrayOutputStream(),r));
        check(UpdatePolicy.sameSigners(new byte[][]{{1},{2}},new byte[][]{{2},{1}}));
        check(!UpdatePolicy.sameSigners(new byte[][]{{1}},new byte[][]{{2}}));check(!UpdatePolicy.sameSigners(null,null));check(!UpdatePolicy.sameSigners(new byte[0][],new byte[0][]));
        check(UpdatePolicy.automaticDue(0,100));check(!UpdatePolicy.automaticDue(100,101));check(UpdatePolicy.automaticDue(100,86400100));check(!UpdatePolicy.automaticDue(200,100));
        rejects(()->UpdatePolicy.manifestMinSdk(new byte[8]));
        for(boolean utf8:new boolean[]{false,true}) {
            check(UpdatePolicy.manifestMinSdk(manifest(23,utf8))==23);
            check(UpdatePolicy.manifestMinSdk(manifest(30,utf8))==30);
        }
        byte[] truncated=manifest(23,true);truncated[12]=0;truncated[13]=0;truncated[14]=0;truncated[15]=0;
        rejects(()->UpdatePolicy.manifestMinSdk(truncated));
        System.out.println("PASS UpdatePolicyTest ("+checks+" checks)");
    }
    // Independent minimal Android binary XML fixtures; no production writer is reused.
    static byte[] manifest(int sdk,boolean utf8)throws Exception {
        ByteArrayOutputStream strings=new ByteArrayOutputStream();int[] offsets=new int[2];int index=0;
        for(String text:new String[]{"uses-sdk","minSdkVersion"}) {
            offsets[index++]=strings.size();strings.write(text.length());
            if(utf8)strings.write(text.length());else strings.write(0);
            strings.write(text.getBytes(utf8?"UTF-8":"UTF-16LE"));strings.write(0);if(!utf8)strings.write(0);
        }
        while(strings.size()%4!=0)strings.write(0);
        int poolSize=36+strings.size(),total=8+poolSize+56;
        java.nio.ByteBuffer b=java.nio.ByteBuffer.allocate(total).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putShort((short)3).putShort((short)8).putInt(total);
        b.putShort((short)1).putShort((short)28).putInt(poolSize).putInt(2).putInt(0).putInt(utf8?256:0).putInt(36).putInt(0).putInt(offsets[0]).putInt(offsets[1]).put(strings.toByteArray());
        b.putShort((short)0x102).putShort((short)16).putInt(56).putInt(1).putInt(-1);
        b.putInt(-1).putInt(0).putShort((short)20).putShort((short)20).putShort((short)1).putShort((short)0).putShort((short)0).putShort((short)0);
        b.putInt(-1).putInt(1).putInt(-1).putShort((short)8).put((byte)0).put((byte)16).putInt(sdk);
        return b.array();
    }
}
