package com.fensoft.canoramapoc;

import android.os.*;
import android.util.Log;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

final class Engine {
    static final Engine INSTANCE=new Engine();
    static final int PORT=29731;
    volatile Scene scene=new Scene();
    volatile String status="Choisir Démo, Émettre ou Recevoir sur le téléphone";
    volatile long lastPacket=0, bytes=0, packets=0;
    private volatile long generation=0;
    private volatile long languageRevision=0;
    void refreshLanguage(){languageRevision++;changed();}
    private volatile boolean paused=false;
    private volatile boolean extra=false, resetRequested=false;
    private volatile String lastEvent="Choisir un bouton";
    private volatile Socket client;
    private volatile UiViewport requested=Demo.DEFAULT;
    private volatile boolean receiverMode;
    private int phoneWidth=800,phoneHeight=400,autoWidth,autoHeight;
    private volatile ServerSocket listener;
    private final CopyOnWriteArrayList<Socket> peers=new CopyOnWriteArrayList<>();
    private final ExecutorService input=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable viewportSend=()->input.execute(()->{
        Socket socket=client; if(!receiverMode||socket==null||!socket.isConnected())return;
        try { send(socket,requested.request()); }catch(Exception e){close(socket);}
    });
    final CopyOnWriteArrayList<Runnable> observers=new CopyOnWriteArrayList<>();
    private Engine() {}
    private void changed() { main.post(()->{for(Runnable r:observers) r.run();}); }
    boolean stale() { return lastPacket==0 || SystemClock.elapsedRealtime()-lastPacket>3000; }
    synchronized void viewport(String source,int width,int height) {
        if(width<64||height<64||width>4096||height>4096)return;
        if("auto".equals(source)){autoWidth=width;autoHeight=height;}else{phoneWidth=width;phoneHeight=height;}
        updateViewport();
    }
    synchronized void clearAutoViewport() { autoWidth=autoHeight=0;updateViewport(); }
    private void updateViewport() {
        int w=autoWidth>0?autoWidth:phoneWidth,h=autoHeight>0?autoHeight:phoneHeight;
        if(w==requested.width&&h==requested.height)return;
        requested=new UiViewport(requested.id+1,w,h);
        Log.i("CANoramaPOC","Demande UI #"+requested.id+" "+w+"x"+h);
        main.removeCallbacks(viewportSend); main.postDelayed(viewportSend,120);
    }
    synchronized void stop() {
        generation++;
        receiverMode=false;main.removeCallbacks(viewportSend);
        close(client); client=null;
        try { if(listener!=null) listener.close(); } catch(IOException ignored) {}
        listener=null;
        for(Socket s:peers) close(s); peers.clear();
        scene=new Scene(); lastPacket=0; bytes=0; packets=0; paused=false;
        extra=false; resetRequested=false; lastEvent="Choisir un bouton";
        status="Arrêté"; changed();
    }
    private static void close(Socket s) { try { if(s!=null) s.close(); } catch(IOException ignored) {} }
    private void receive(String line,long gen) throws JSONException {
        synchronized(this) {
            if(gen!=generation) return;
            if(receiverMode&&new JSONObject(line).optLong("viewportId",0)!=requested.id)return;
            Scene next=scene.apply(line);
            if(receiverMode&&"scene".equals(new JSONObject(line).optString("op"))&&(next.width!=requested.width||next.height!=requested.height))throw new JSONException(SecondaryI18n.t("Dimensions de réponse incorrectes"));
            scene=next; lastPacket=SystemClock.elapsedRealtime(); bytes+=line.getBytes(StandardCharsets.UTF_8).length+1; packets++;
        }
        changed();
    }
    String summary() { return SecondaryI18n.status(status)+" | UI "+scene.width+"x"+scene.height+(receiverMode&&scene.viewportId!=requested.id?SecondaryI18n.t(" (nouvelle UI en attente)"):"")+" | "+packets+SecondaryI18n.t(" paquets / ")+bytes+SecondaryI18n.t(" octets"); }
    synchronized void demo() {
        stop(); final long gen=generation;
        status="DEMO LOCALE (sans réseau)";
        new Thread(()->{
            try {
                UiViewport active=null;long revision=-1;long seq=0;int tick=0;
                while(gen==generation) {
                    UiViewport target=requested;
                    if(resetRequested){tick=0;resetRequested=false;}
                    if(active==null||active.id!=target.id||revision!=languageRevision){revision=languageRevision;active=target;seq=0;receive(Demo.scene(active,tick,paused,extra,lastEvent),gen);}
                    else receive(Demo.patch(++seq,tick,paused,extra,lastEvent,active),gen);
                    if(!paused)tick++;Thread.sleep(100);
                }
            } catch(Exception e) { fail(gen,e); }
        },"poc-demo").start();
    }
    synchronized void connect(String host) {
        stop(); receiverMode=true;final long gen=generation; status="Connexion à "+host+":"+PORT; changed();
        new Thread(()->{
            while(gen==generation) {
                Socket socket=new Socket();
                try {
                    synchronized(this) { if(gen!=generation) { close(socket); return; } client=socket; }
                    socket.connect(new InetSocketAddress(host,PORT),2500); socket.setSoTimeout(4000); socket.setTcpNoDelay(true);
                    synchronized(this) { if(gen!=generation)return; status="TCP "+host+":"+PORT; scene=new Scene(); }
                    send(socket,requested.request());
                    Reader reader=new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8);
                    while(gen==generation) { String line=readLine(reader); if(line==null)throw new EOFException(SecondaryI18n.t("Émetteur déconnecté")); receive(line,gen); }
                } catch(Exception e) { fail(gen,e); }
                finally { close(socket); synchronized(this) { if(client==socket)client=null; } }
                try { Thread.sleep(1500); } catch(InterruptedException e) { return; }
            }
        },"poc-receiver").start();
    }
    synchronized void serve() {
        stop(); final long gen=generation; status="Démarrage émetteur TCP "+PORT; changed();
        new Thread(()->{
            try(ServerSocket server=new ServerSocket()) {
                server.setReuseAddress(true); server.bind(new InetSocketAddress(PORT));
                synchronized(this) { if(gen!=generation)return; listener=server; status="EMETTEUR TCP :"+PORT+" (données simulées)"; }
                changed();
                while(gen==generation) {
                    Socket peer=server.accept(); peer.setTcpNoDelay(true); peer.setSoTimeout(0);
                    synchronized(this) { if(gen!=generation) { close(peer); return; } if(peers.size()>=1) { close(peer); continue; } peers.add(peer); }
                    new Thread(()->sendDemo(peer,gen),"poc-peer").start();
                }
            } catch(Exception e) { fail(gen,e); }
        },"poc-listener").start();
    }
    private void sendDemo(Socket peer,long gen) {
        final AtomicReference<UiViewport> target=new AtomicReference<>(Demo.DEFAULT);
        new Thread(()->{
            try {
                Reader r=new InputStreamReader(peer.getInputStream(),StandardCharsets.UTF_8);
                String line;
                while(gen==generation&&(line=readLine(r))!=null) {
                    JSONObject event=new JSONObject(line);
                    if(event.optInt("v")!=1)throw new JSONException(SecondaryI18n.t("Version d'événement inconnue"));
                    if("viewport".equals(event.optString("op"))) {
                        UiViewport next=UiViewport.parse(event),old=target.get();
                        if(next.id>old.id)target.set(next);
                        else if(next.id==old.id&&(next.width!=old.width||next.height!=old.height))throw new JSONException(SecondaryI18n.t("ID de viewport réutilisé"));
                    }
                    if("action".equals(event.optString("op"))&&event.optLong("viewportId",0)==target.get().id) { synchronized(this) { if(gen==generation)applyAction(event.optString("id"),event.optString("source")); } }
                }
            } catch(Exception ignored) {} finally { close(peer); }
        },"poc-events").start();
        try {
            Writer writer=new OutputStreamWriter(peer.getOutputStream(),StandardCharsets.UTF_8);
            UiViewport active=null;long revision=-1;long seq=0; int tick=0;
            while(gen==generation&&!peer.isClosed()) {
                if(resetRequested){tick=0;resetRequested=false;}
                UiViewport next=target.get();String packet;
                if(active==null||active.id!=next.id||revision!=languageRevision){revision=languageRevision;active=next;seq=0;packet=Demo.scene(active,tick,paused,extra,lastEvent);Log.i("CANoramaPOC","UI fournie #"+active.id+" "+active.width+"x"+active.height);}
                else packet=Demo.patch(++seq,tick,paused,extra,lastEvent,active);
                write(writer,packet); receive(packet,gen);
                if(!paused)tick++; Thread.sleep(100);
            }
        } catch(Exception e) { Log.i("CANoramaPOC","Client terminé : "+e); }
        finally { peers.remove(peer); close(peer); }
    }
    private static void write(Writer w,String line) throws IOException { w.write(line); w.write('\n'); w.flush(); }
    private static void send(Socket socket,JSONObject packet) throws IOException { synchronized(socket){write(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8),packet.toString());} }
    private void applyAction(String id,String source) {
        if(!Scene.validAction(id))return;
        if("pause".equals(id))paused=!paused;
        else if("more".equals(id))extra=!extra;
        else if("reset".equals(id))resetRequested=true;
        else return;
        lastEvent=("surface".equals(source)?"Dessin":"Barre")+" : "+id;
        Log.i("CANoramaPOC","Action "+source+" : "+id);
    }
    void action(String id,String source) {
        if(id==null||!Scene.validAction(id)||stale()||(receiverMode&&scene.viewportId!=requested.id))return;
        final long gen=generation;
        input.execute(()->{
            if(gen!=generation)return;
            if(receiverMode&&scene.viewportId!=requested.id)return;
            Socket socket=client;
            if(socket==null) { synchronized(this){if(gen==generation)applyAction(id,source);} return; }
            try { send(socket,new JSONObject().put("v",1).put("op","action").put("id",id).put("source",source).put("viewportId",scene.viewportId)); }
            catch(Exception e) { fail(gen,e); }
        });
    }
    private synchronized void fail(long gen,Exception e) {
        if(gen!=generation)return;
        status="Liaison : "+e.getClass().getSimpleName()+" "+e.getMessage();
        // Clear immediately: old animated values must not look live during reconnect.
        lastPacket=0; Log.i("CANoramaPOC",status); changed();
    }
    static String readLine(Reader r) throws IOException {
        StringBuilder b=new StringBuilder(); int c;
        while((c=r.read())!=-1) {
            if(c=='\n')return b.toString();
            if(c!='\r')b.append((char)c);
            if(b.length()>16384)throw new IOException(SecondaryI18n.t("Paquet >16 K caractères"));
        }
        if(b.length()!=0)throw new EOFException(SecondaryI18n.t("Paquet incomplet"));
        return null;
    }
}
