package com.fensoft.vehiclesim;

import android.app.Activity;
import android.os.Bundle;
import android.net.wifi.WifiManager;
import android.content.Context;
import android.content.Intent;
import com.qf.vehicle.entity.RadarState;
import android.text.format.Formatter;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.os.Handler;
import android.view.Gravity;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private TextView eventLog;
    private final Handler uiHandler = new Handler();
    private ServerSocket server;
    private ExecutorService clients;
    private final List<JSONObject> events = new ArrayList<>();

    private static final int PORT = 8088;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);

        SecondaryI18n.init(this); render();
        clients = Executors.newFixedThreadPool(4);
        new Thread(() -> { try { server = new ServerSocket(PORT); while (!server.isClosed()) { Socket socket=server.accept(); clients.execute(() -> handle(socket)); } } catch(IOException ignored) {} }).start();
    }
    private void render() {
        TextView screen = new TextView(this);
        screen.setPadding(30,30,30,30); screen.setTextSize(20); screen.setGravity(Gravity.CENTER);
        WifiManager wifi = (WifiManager)getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        String ip = Formatter.formatIpAddress(wifi.getConnectionInfo().getIpAddress());
        screen.setText(SecondaryI18n.t("Vehicle Simulator")+SecondaryI18n.t("\n\nOpen on the same Wi-Fi:\nhttp://")+ip+":"+PORT+"/"+SecondaryI18n.t("\n\nRadar broadcasts are sent to QF Vehicle.\nKeep this screen open."));
        screen.setGravity(Gravity.START);
        screen.setTextSize(16);
        eventLog = new TextView(this);
        eventLog.setPadding(30, 12, 30, 30);
        eventLog.setTextSize(15);
        eventLog.setText(SecondaryI18n.t("Received events: none yet"));
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        android.widget.Button language=new android.widget.Button(this);language.setText(SecondaryI18n.t("Language"));language.setOnClickListener(v->SecondaryI18n.choose(this,this::render));layout.addView(language);layout.addView(screen);
        layout.addView(eventLog);
        scroll.addView(layout);
        setContentView(scroll);
        if(!events.isEmpty())refreshLog();
    }
    private void handle(Socket socket) {
        try (Socket s=socket) {
            s.setSoTimeout(5000);
            BufferedInputStream in=new BufferedInputStream(s.getInputStream());
            String request=line(in); if(request==null) return;
            String[] parts=request.split(" "); if(parts.length<2) return;
            int length=0; String h; while((h=line(in))!=null && !h.isEmpty()) { if(h.toLowerCase(Locale.ROOT).startsWith("content-length:")) length=Integer.parseInt(h.substring(15).trim()); }
            if(length<0 || length>8192) { reply(s,413,"text/plain","Too large"); return; }
            String path=parts[1];

            if(parts[0].equals("GET") && path.equals("/api/events")) {
                JSONArray a=new JSONArray(); synchronized(events){ for(JSONObject e:events) a.put(e); }
                reply(s,200,"application/json",a.toString());
            } else if(parts[0].equals("POST") && path.equals("/api/events")) {
                byte[] body=new byte[length]; int n=0; while(n<length) { int r=in.read(body,n,length-n); if(r<0) throw new EOFException(); n+=r; }
                JSONObject e=new JSONObject(new String(body,"UTF-8")); String type=e.optString("type","");
                if(!"radar".equals(type)) { reply(s,400,"text/plain","Unknown type"); return; }
                JSONObject saved=new JSONObject(); saved.put("type",type); saved.put("data",e.optJSONObject("data") == null ? new JSONObject() : e.getJSONObject("data")); saved.put("time",System.currentTimeMillis());
                JSONObject data = saved.getJSONObject("data");
                int front = data.optInt("front_cm", -1), rear = data.optInt("rear_cm", -1);
                if (front < -1 || front > 500 || rear < -1 || rear > 500) { reply(s,400,"text/plain","Distances must be between -1 and 500 cm"); return; }
                RadarState radar = new RadarState();
                radar.mState = (byte) 3;
                radar.mLeftFront2Distance = radar.mRightFront2Distance = front;
                radar.mLeftBack2Distance = radar.mRightBack2Distance = rear;
                radar.mLeftFront2Level = radar.mRightFront2Level = (byte) (front >= 0 ? 1 : -1);
                radar.mLeftBack2Level = radar.mRightBack2Level = (byte) (rear >= 0 ? 1 : -1);
                Intent broadcast = new Intent("com.qf.vehicle.action.RADAR");
                broadcast.setPackage("com.qf.vehicle");
                broadcast.putExtra("extra_radar", radar);
                sendBroadcast(broadcast);
                saved.put("status", "broadcast sent; display depends on QF settings");
                synchronized(events){ events.add(saved); if(events.size()>200) events.remove(0); }
                uiHandler.post(() -> refreshLog());
                reply(s,200,"application/json",saved.toString());
            } else if(parts[0].equals("GET") && (path.equals("/")||path.equals("/legacy-i18n.js"))) {
                ByteArrayOutputStream b=new ByteArrayOutputStream(); try(InputStream asset=getAssets().open(path.equals("/")?"index.html":"legacy-i18n.js")){ byte[] buf=new byte[4096]; int n; while((n=asset.read(buf))!=-1)b.write(buf,0,n); }
                reply(s,200,path.equals("/")?"text/html; charset=utf-8":"text/javascript; charset=utf-8",b.toString("UTF-8"));
            } else reply(s,404,"text/plain","Not found");
        } catch(Exception ignored) {}
    }
    private void refreshLog() {
        StringBuilder text = new StringBuilder(SecondaryI18n.t("Received simulated events:\n"));
        synchronized (events) {
            for (int i = events.size() - 1; i >= 0; i--) {
                JSONObject e = events.get(i);
                text.append(e.optString("type")).append(": ").append(e.optJSONObject("data")).append("\n");
            }
        }
        eventLog.setText(text.toString());
    }
    private static String line(InputStream in) throws IOException { ByteArrayOutputStream b=new ByteArrayOutputStream(); int c; while((c=in.read())!=-1){ if(c==10)break; if(c!=13)b.write(c); if(b.size()>8192) throw new IOException("header too large"); } return c==-1&&b.size()==0?null:b.toString("UTF-8"); }
    private static void reply(Socket s,int code,String type,String body) throws IOException { byte[] data=body.getBytes("UTF-8"); OutputStream out=s.getOutputStream(); out.write(("HTTP/1.1 "+code+" OK\r\nContent-Type: "+type+"\r\nContent-Length: "+data.length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8")); out.write(data); out.flush(); }
    @Override public void onDestroy(){ try { if(server!=null)server.close(); } catch(IOException ignored){} if(clients!=null)clients.shutdownNow(); super.onDestroy(); }
}
