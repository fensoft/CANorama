package com.fensoft.c4;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** Independent implementation of Espressif's documented ROM serial protocol.
 * Protocol research: installed Espressif esptool loader.py (command/check_command,
 * run_spiflash_command), targets/esp32c5.py and targets/esp32c6.py. No stub code.
 * Responses have status, not a checksum; FLASH_DATA requests use XOR checksum.
 */
public final class C5RomProtocol {
    public interface Transport {
        void write(byte[] packet) throws IOException;
        /** Return 0 on timeout, -1 on disconnect. Must honor timeoutMs. */
        int read(byte[] destination, int timeoutMs) throws IOException;
    }
    public interface Cancellation { boolean isCancelled(); }
    public static final class Reply {
        public final int value; public final byte[] data;
        Reply(int value, byte[] data) { this.value=value; this.data=data; }
    }
    private final Transport transport;
    private final Cancellation cancellation;
    private final byte[] pending=new byte[4096];
    private int pos, count;
    private long operationDeadline=Long.MAX_VALUE;
    /** Bound the entire read-only inspection or write phase, not just each packet. */
    public void beginOperation(int timeoutMs){if(timeoutMs<=0)throw new IllegalArgumentException();operationDeadline=System.nanoTime()+timeoutMs*1000000L;}
    public C5RomProtocol(Transport transport, Cancellation cancellation) {
        if(transport==null||cancellation==null)throw new IllegalArgumentException();
        this.transport=transport;this.cancellation=cancellation;
    }
    public void checkCancelled() throws IOException {
        if(System.nanoTime()>=operationDeadline)throw new IOException("ROM operation deadline exceeded");
        if(cancellation.isCancelled()||Thread.currentThread().isInterrupted())throw new IOException("Firmware update cancelled");
    }
    public static byte[] slip(byte[] data) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(192);
        for(byte b:data) { int v=b&255;if(v==192){out.write(219);out.write(220);}else if(v==219){out.write(219);out.write(221);}else out.write(v); }
        out.write(192);return out.toByteArray();
    }
    public static int checksum(byte[] data) {int n=0xef;for(byte b:data)n^=b&255;return n;}
    public static byte[] words(int... values) {
        byte[] b=new byte[values.length*4];for(int i=0;i<values.length;i++)put32(b,i*4,values[i]);return b;
    }
    public static int u16(byte[] b,int at){return (b[at]&255)|((b[at+1]&255)<<8);}
    public static int u32(byte[] b,int at){return u16(b,at)|(u16(b,at+2)<<16);}
    static void put32(byte[] b,int at,int n){for(int i=0;i<4;i++)b[at+i]=(byte)(n>>>(8*i));}
    public void sync() throws IOException {
        byte[] data=new byte[36];Arrays.fill(data,(byte)0x55);data[0]=7;data[1]=7;data[2]=0x12;data[3]=0x20;
        IOException last=null;for(int i=0;i<3;i++){checkCancelled();try{command(8,data,0,500);return;}catch(IOException e){last=e;}}
        throw new IOException("ROM sync failed after 3 attempts",last);
    }
    public Reply command(int opcode,byte[] payload,int checksum,int timeoutMs)throws IOException {
        checkCancelled();if(payload.length>65535||timeoutMs<=0)throw new IllegalArgumentException();
        byte[] request=new byte[8+payload.length];request[1]=(byte)opcode;request[2]=(byte)payload.length;request[3]=(byte)(payload.length>>>8);put32(request,4,checksum);System.arraycopy(payload,0,request,8,payload.length);
        transport.write(slip(request));long deadline=Math.min(operationDeadline,System.nanoTime()+timeoutMs*1000000L);
        // SYNC emits repeated replies. Only those documented unsolicited repeats may be ignored.
        for(int frame=0;frame<9;frame++){
            byte[] r=frame(deadline);if(r.length<12||r[0]!=1||u16(r,2)!=r.length-8)throw new IOException("Malformed ROM response");
            int op=r[1]&255;if(op!=opcode){if(op==8&&opcode!=8)continue;throw new IOException("ROM response command mismatch");}
            // ESP ROM status: first byte is success/error, second is reason; last two are reserved.
            if(r[r.length-4]!=0)throw new IOException(String.format(java.util.Locale.ROOT,"ROM command 0x%02X failed (status %02X %02X %02X %02X)",opcode,r[r.length-4]&255,r[r.length-3]&255,r[r.length-2]&255,r[r.length-1]&255));
            return new Reply(u32(r,4),Arrays.copyOfRange(r,8,r.length-4));
        }
        throw new IOException("Too many stale ROM replies");
    }
    private byte[] frame(long deadline)throws IOException {
        ByteArrayOutputStream b=new ByteArrayOutputStream();boolean started=false,escaped=false;int noise=0;
        while(true){
            checkCancelled();long remaining=deadline-System.nanoTime();if(remaining<=0)throw new IOException("ROM response timed out");
            if(pos>=count){count=transport.read(pending,(int)Math.max(1,Math.min(100,(remaining+999999)/1000000)));pos=0;if(count<0)throw new IOException("USB disconnected");if(count>pending.length)throw new IOException("Invalid USB read length");if(count==0)continue;}
            int v=pending[pos++]&255;
            if(!started){if(v==192)started=true;else if(++noise>4096)throw new IOException("Excessive ROM noise");continue;}
            if(v==192){if(escaped)throw new IOException("Truncated SLIP escape");if(b.size()>0)return b.toByteArray();continue;}
            if(escaped){if(v==220)v=192;else if(v==221)v=219;else throw new IOException("Invalid SLIP escape");escaped=false;}
            else if(v==219){escaped=true;continue;}
            b.write(v);if(b.size()>65543)throw new IOException("Oversize ROM response");
        }
    }
    public int readRegister(int address)throws IOException {Reply r=command(0x0a,words(address),0,1000);if(r.data.length!=0)throw new IOException("Unexpected register response data");return r.value;}
    public void writeRegister(int address,int value)throws IOException {command(9,words(address,value,-1,0),0,1000);}
}
