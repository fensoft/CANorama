package com.fensoft.canoramapoc;

import android.app.Instrumentation;
import android.graphics.*;
import android.os.Bundle;
import java.io.*;
import java.net.*;
import org.json.*;

/** Device-side protocol and geometry checks for this throwaway POC. */
public final class PocInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private static void check(boolean ok,String message) { if(!ok)throw new AssertionError(message); }
    private static float n(JSONObject o,String key) { return (float)o.optDouble(key); }
    private void geometry(UiViewport v,String filename) throws Exception {
        Scene scene=new Scene().apply(Demo.scene(v,10,false,false,"TEST"));
        check(scene.width==v.width&&scene.height==v.height&&scene.viewportId==v.id,"Sender scene dimensions");
        check(!scene.hasCompactLayout,"Receiver must not choose another layout");
        JSONObject gauge=scene.items.get("gauge"); check(n(gauge,"w")==n(gauge,"h"),"Gauge is circular");
        Rect offset=new Rect(336,100,336+v.width,100+v.height);
        for(String id:new String[]{"pause","reset","more"}) {
            JSONObject b=scene.items.get(id+"Button");
            check(n(b,"x")>=0&&n(b,"y")>=0&&n(b,"x")+n(b,"w")<=v.width+.1&&n(b,"y")+n(b,"h")<=v.height+.1,"Button bounds "+id);
            check(id.equals(scene.hitTest(336+n(b,"x")+n(b,"w")/2,100+n(b,"y")+n(b,"h")/2,offset)),"Exact offset click "+id);
        }
        Bitmap bitmap=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(bitmap),new Rect(0,0,v.width,v.height),"TEST",false);
        check(bitmap.getPixel(1,1)==Color.parseColor("#182536"),"UI fills matching viewport");
        try(FileOutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),filename))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);} bitmap.recycle();
    }
    private static void send(Socket peer,JSONObject packet) throws Exception { peer.getOutputStream().write((packet.toString()+"\n").getBytes("UTF-8"));peer.getOutputStream().flush(); }
    private static Scene until(Reader reader,Scene current,long viewportId,boolean requireScene) throws Exception {
        for(int i=0;i<35;i++) {
            String line=Engine.readLine(reader);check(line!=null,"TCP unexpectedly closed");
            current=current.apply(line);
            if(current.viewportId==viewportId&&(!requireScene||"scene".equals(new JSONObject(line).getString("op"))))return current;
        }
        throw new AssertionError("No negotiated scene for viewport "+viewportId);
    }
    private static UiViewport request(Reader reader) throws Exception {
        JSONObject o=new JSONObject(Engine.readLine(reader));check("viewport".equals(o.getString("op")),"Expected viewport request, not stale action");return UiViewport.parse(o);
    }
    private static void waitWidth(int width) throws Exception {
        for(int i=0;i<60;i++){if(Engine.INSTANCE.scene.width==width&&!Engine.INSTANCE.stale())return;Thread.sleep(50);}throw new AssertionError("Receiver width "+width);
    }
    private void receiverCheck() throws Exception {
        Engine e=Engine.INSTANCE;e.stop();e.clearAutoViewport();e.viewport("phone",800,400);
        java.util.concurrent.CountDownLatch oldSent=new java.util.concurrent.CountDownLatch(1),reply=new java.util.concurrent.CountDownLatch(1),done=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();
        try(ServerSocket server=new ServerSocket()) {
            server.setReuseAddress(true);server.bind(new InetSocketAddress("127.0.0.1",Engine.PORT));server.setSoTimeout(3000);
            Thread producer=new Thread(()->{
                try(Socket peer=server.accept()) {
                    peer.setSoTimeout(3000);Reader r=new InputStreamReader(peer.getInputStream(),"UTF-8");
                    UiViewport a=request(r);send(peer,new JSONObject(Demo.scene(a,0,false,false,"A")));
                    UiViewport b=request(r);check(b.width==666&&b.height==408,"Auto viewport takes priority over phone");
                    send(peer,new JSONObject(Demo.scene(a,10,false,false,"OBSOLETE")));oldSent.countDown();
                    check(reply.await(3,java.util.concurrent.TimeUnit.SECONDS),"Reply latch");send(peer,new JSONObject(Demo.scene(b,10,false,false,"B")));
                    UiViewport c=request(r);check(c.width==980,"Rapid resize coalesced to latest dimensions");send(peer,new JSONObject(Demo.scene(c,10,false,false,"C")));
                    UiViewport d=request(r);check(d.width==1080&&d.height==1600,"Phone geometry restored after Auto stops");send(peer,new JSONObject(Demo.scene(d,10,false,false,"D")));
                    done.await(3,java.util.concurrent.TimeUnit.SECONDS);
                }catch(Throwable failure){error.set(failure);oldSent.countDown();}
            },"poc-fake-sender");producer.setDaemon(true);producer.start();
            e.connect("127.0.0.1");waitWidth(800);
            e.viewport("auto",666,408);e.viewport("phone",1080,1600);
            check(oldSent.await(3,java.util.concurrent.TimeUnit.SECONDS),"Old response received");Thread.sleep(150);
            check(!"OBSOLETE".equals(e.scene.items.get("hint").optString("text")),"Obsolete complete scene ignored");
            e.action("pause","surface");reply.countDown();waitWidth(666);
            e.viewport("auto",304,408);e.viewport("auto",980,408);waitWidth(980);
            e.clearAutoViewport();waitWidth(1080);done.countDown();producer.join(1000);
            if(error.get()!=null)throw new AssertionError("Receiver protocol",error.get());
        }finally{reply.countDown();done.countDown();e.stop();}
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Scene first=new Scene().apply(Demo.scene());check(first.items.size()==15,"Initial primitives");
            String old=first.items.get("value").getString("text");Scene next=first.apply(Demo.patch(1,10,false));
            check(!old.equals(next.items.get("value").getString("text"))&&old.equals(first.items.get("value").getString("text")),"Atomic immutable patch");
            try{next.apply(Demo.patch(3,10,false));throw new AssertionError("Sequence gap accepted");}catch(JSONException expected){}
            String bad="{\"v\":1,\"seq\":2,\"op\":\"patch\",\"items\":[{\"id\":\"value\",\"text\":\"BAD\"},{\"id\":\"absent\"}]}";
            String before=next.items.get("value").getString("text");
            try{next.apply(bad);throw new AssertionError("Invalid batch accepted");}catch(JSONException expected){}
            check(before.equals(next.items.get("value").getString("text")),"Rejected batch partially applied");
            try{next.apply(new JSONObject(Demo.patch(2,10,false)).put("viewportId",123).toString());throw new AssertionError("Other viewport patch accepted");}catch(JSONException expected){}
            try{UiViewport.parse(new JSONObject().put("id",1).put("width",0).put("height",408));throw new AssertionError("Invalid viewport accepted");}catch(JSONException expected){}
            try{Engine.readLine(new StringReader("partial"));throw new AssertionError("Partial frame accepted");}catch(EOFException expected){}
            char[] huge=new char[16385];java.util.Arrays.fill(huge,'x');
            try{Engine.readLine(new StringReader(new String(huge)));throw new AssertionError("Oversized frame accepted");}catch(IOException expected){}
            Scene toolbar=next.apply(new JSONObject().put("v",1).put("seq",2).put("op","actions").put("items",Demo.actions(true,true)).toString());
            check(toolbar.actions.size()==3&&SecondaryI18n.t("Reprendre").equals(toolbar.actions.get(0).title),"Native actions remain dynamic");
            geometry(new UiViewport(1,980,408),"wide.png");geometry(new UiViewport(2,666,408),"two-thirds.png");geometry(new UiViewport(3,304,408),"compact.png");geometry(new UiViewport(4,1024,520),"full.png");
            Rect split=new Rect(336,100,1002,508);check(AutoViewport.content(1024,520,split).equals(split),"Fixed-buffer visible region");
            check(AutoViewport.content(1024,520,new Rect()).isEmpty(),"Hidden viewport");
            // Same scale on both axes even before a new scene has arrived.
            Scene square=new Scene().apply("{\"v\":1,\"op\":\"scene\",\"seq\":0,\"width\":800,\"height\":400,\"items\":[{\"id\":\"square\",\"type\":\"rect\",\"x\":100,\"y\":100,\"w\":100,\"h\":100,\"color\":\"#FF00FF\"}]}");
            Bitmap interim=Bitmap.createBitmap(666,408,Bitmap.Config.ARGB_8888);square.draw(new Canvas(interim),new Rect(0,0,666,408),"",false,true);
            int horizontal=0,vertical=0;for(int x=0;x<666;x++)if(interim.getPixel(x,162)==Color.MAGENTA)horizontal++;
            for(int y=0;y<408;y++)if(interim.getPixel(124,y)==Color.MAGENTA)vertical++;
            check(Math.abs(horizontal-vertical)<=1&&horizontal>70,"No distortion while awaiting UI");interim.recycle();
            final android.view.View[] widget=new android.view.View[1];
            runOnMainSync(()->widget[0]=CompactWidget.views(getTargetContext()).apply(getTargetContext(),null));
            check("—".contentEquals(((android.widget.TextView)widget[0].findViewById(R.id.widget_value)).getText()),"Disconnected widget");
            Engine.INSTANCE.demo();for(int i=0;i<30&&Engine.INSTANCE.stale();i++)Thread.sleep(100);
            runOnMainSync(()->{widget[0]=CompactWidget.views(getTargetContext()).apply(getTargetContext(),null);widget[0].findViewById(R.id.widget_pause).performClick();});
            boolean widgetPaused=false;for(int i=0;i<30;i++){JSONObject h=Engine.INSTANCE.scene.items.get("hint");if(h!=null&&h.optString("text").startsWith(SecondaryI18n.t("PAUSE / ").trim())){widgetPaused=true;break;}Thread.sleep(100);}check(widgetPaused,"Widget return action");
            Engine.INSTANCE.serve();Socket socket=null;for(int i=0;i<30;i++){try{socket=new Socket("127.0.0.1",Engine.PORT);break;}catch(IOException e){Thread.sleep(100);}}check(socket!=null,"TCP listener");
            try(Socket peer=socket) {
                peer.setSoTimeout(3000);Reader reader=new InputStreamReader(peer.getInputStream(),"UTF-8");Scene remote=new Scene().apply(Engine.readLine(reader));
                send(peer,new UiViewport(1,980,408).request());remote=until(reader,remote,1,true);check(remote.width==980,"Initial viewport negotiation");
                send(peer,new JSONObject().put("v",1).put("op","action").put("id","pause").put("source","surface").put("viewportId",1));
                for(int i=0;i<25&&!remote.items.get("hint").optString("text").startsWith("PAUSE");i++)remote=remote.apply(Engine.readLine(reader));
                check(SecondaryI18n.t("Reprendre").equals(remote.actions.get(0).title),"TCP action");
                for(UiViewport v:new UiViewport[]{new UiViewport(2,666,408),new UiViewport(3,304,408),new UiViewport(4,980,408)}) {
                    send(peer,v.request());remote=until(reader,remote,v.id,true);
                    check(remote.width==v.width&&remote.height==v.height,"Resize must replace UI with exact dimensions");
                    check(SecondaryI18n.t("Reprendre").equals(remote.actions.get(0).title),"Resize must preserve pause state");
                    JSONObject gauge=remote.items.get("gauge");check(n(gauge,"w")==n(gauge,"h"),"TCP gauge ratio");
                }
                // A stale click from the prior layout must not toggle the new layout.
                send(peer,new JSONObject().put("v",1).put("op","action").put("id","pause").put("source","surface").put("viewportId",3));
                for(int i=0;i<3;i++)remote=remote.apply(Engine.readLine(reader));check(SecondaryI18n.t("Reprendre").equals(remote.actions.get(0).title),"Stale layout action ignored");
            }
            receiverCheck();
            result.putString("stream","PASS: negotiated full/2-3/1-3/full UI, exact dimensions, circular gauges, uniform fallback, atomic patches, stale actions/responses, resize coalescing, Auto priority, pause preserved, widget\n");finish(-1,result);
        }catch(Throwable e){result.putString("stream","FAIL: "+e+"\n");android.util.Log.e("CANoramaPOC","Smoke failed",e);finish(0,result);}
        finally{Engine.INSTANCE.stop();}
    }
}
