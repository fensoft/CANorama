package com.fensoft.c4;

import android.hardware.usb.*;
import java.io.Closeable;
import java.io.IOException;

/** Exclusive native USB CDC transport. Construction never writes flash or enters ROM. */
final class C5RomUsb implements C5RomProtocol.Transport,Closeable {
    private final UsbManager manager;private final UsbDevice device;
    private final UsbDeviceConnection connection;private final UsbInterface data,control;
    private final UsbEndpoint input,output;private volatile boolean closed;private C5UsbReadPump reader;
    C5RomUsb(UsbManager manager,UsbDevice device)throws IOException{
        this.manager=manager;this.device=device;connection=manager.openDevice(device);if(connection==null)throw new IOException("USB open failed");
        UsbInterface found=null,commands=null;UsbEndpoint in=null,out=null;
        for(int n=0;n<device.getInterfaceCount();n++){UsbInterface candidate=device.getInterface(n);if(candidate.getInterfaceClass()==2)commands=candidate;if(candidate.getInterfaceClass()==10){found=candidate;for(int e=0;e<candidate.getEndpointCount();e++){UsbEndpoint endpoint=candidate.getEndpoint(e);if(endpoint.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK){if(endpoint.getDirection()==UsbConstants.USB_DIR_IN)in=endpoint;else out=endpoint;}}}}
        data=found;control=commands;input=in;output=out;
        if(data==null||control==null||input==null||output==null||!connection.claimInterface(control,true)||!connection.claimInterface(data,true)){connection.close();throw new IOException("Native CDC interfaces unavailable");}
        byte[] coding={(byte)0x00,(byte)0xc2,1,0,0,0,8};
        if(connection.controlTransfer(0x21,0x20,0,control.getId(),coding,coding.length,1000)<0){close();throw new IOException("USB line coding failed");}
        // Keep one native IN pending across protocol polling deadlines. Repeated
        // short USBDEVFS_BULK timeouts can discard bytes on Android host drivers.
        final UsbRequest request=new UsbRequest();
        if(!request.initialize(connection,input)){request.close();close();throw new IOException("USB IN initialization failed");}
        final java.nio.ByteBuffer packet=java.nio.ByteBuffer.allocateDirect(input.getMaxPacketSize());
        if(!request.queue(packet,packet.capacity())){request.close();close();throw new IOException("USB IN queue failed");}
        reader=new C5UsbReadPump(new C5UsbReadPump.Source(){boolean queued=true;
            public int read(byte[] out)throws IOException{
                try{
                    if(!queued){packet.clear();if(!request.queue(packet,packet.capacity()))throw new IOException("USB IN requeue failed");queued=true;}
                    UsbRequest completed=connection.requestWait();if(completed!=request){if(closed)return-1;throw new IOException("USB IN completion failed");}
                    queued=false;int n=packet.position();if(n>out.length)throw new IOException("USB IN packet too large");packet.flip();packet.get(out,0,n);return n;
                }catch(RuntimeException error){if(closed)return-1;throw new IOException("USB IN failed",error);}
            }
            public void cancel(){request.cancel();}
            public void close(){request.close();}
        },input.getMaxPacketSize(),64);
    }
    public void write(byte[] packet)throws IOException {if(closed)throw new IOException("USB closed");int at=0;while(at<packet.length){int sent=connection.bulkTransfer(output,packet,at,packet.length-at,2000);if(sent<=0)throw new IOException("USB ROM write interrupted");at+=sent;}}
    public int read(byte[] destination,int timeoutMs)throws IOException {return closed?-1:reader.read(destination,Math.max(1,timeoutMs));}
    void lines(boolean dtr,boolean rts)throws IOException {if(closed||connection.controlTransfer(0x21,0x22,(dtr?1:0)|(rts?2:0),control.getId(),null,0,1000)<0)throw new IOException("USB reset control failed");}
    void enterDownload()throws IOException {
        // Native USB Serial/JTAG strap/reset states, as documented by Espressif's reset strategy.
        lines(false,false);pause(100);lines(true,false);pause(100);lines(true,true);lines(false,true);lines(false,true);pause(100);lines(false,false);
    }
    void startApplication()throws IOException {lines(false,true);pause(200);lines(false,false);pause(200);}
    private static void pause(long millis)throws IOException{try{Thread.sleep(millis);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("USB reset cancelled",e);}}
    public synchronized void close(){if(closed)return;closed=true;if(reader!=null)reader.close();connection.releaseInterface(data);connection.releaseInterface(control);connection.close();}
    static boolean compatible(UsbDevice device){return device.getVendorId()==0x303a&&device.getProductId()==0x1001;}
    static String serial(UsbDevice device){try{String value=device.getSerialNumber();return value==null?"":value;}catch(RuntimeException e){return "";}}
}
