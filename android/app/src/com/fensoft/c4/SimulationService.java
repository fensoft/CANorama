package com.fensoft.c4;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.util.*;

public class SimulationService extends Service {
    static final String ACTION_SYNC_CAPTURES="com.fensoft.c4.SYNC_CAPTURES";
    static volatile String captureSyncStatus="";
    static volatile boolean syncNeedsRetry;
    private final java.util.concurrent.atomic.AtomicBoolean syncRequested=new java.util.concurrent.atomic.AtomicBoolean();
    private static final Object lock=new Object();
    private static JSONObject simulation;
    static volatile boolean learningButton = false;
    static final DbcSignalLearner canLearner=new DbcSignalLearner();
    private static SimulationService running;
    private String decodedDbc="";
    private final Map<String,String> latestSignalValues=new HashMap<>();
    private final SignalCache freshSignals=new SignalCache();
    private final Map<String,Long> measurementTimes=new HashMap<>();
    private DarkScreen darkScreen;
    private long cachedSelectionRevision=-1;
    static volatile String cameraDarkState = null;
    private static final VehicleMeasurements measurements=new VehicleMeasurements();
    private static final ParkingRadar parkingRadar=new ParkingRadar();
    private VoiceController voice;
    private final VoiceInputGate voiceInputGate=new VoiceInputGate();
    static volatile CanBridge canBridge;
    private long nextSync=0;
    private final java.util.concurrent.atomic.AtomicBoolean syncing=new java.util.concurrent.atomic.AtomicBoolean();
    private VehicleStore store; static volatile long captureSession;
    private long tripId,tripStarted,tripLastElapsed; private double tripDistance,tripLitres; private boolean tripComplete=true;
    private WindowManager windows; private RadarView radar; private android.widget.TextView levelOverlay; private final Runnable hideLevel=()->{if(levelOverlay!=null){windows.removeView(levelOverlay);levelOverlay=null;}}; private final Handler handler=new Handler();
    private WindowManager.LayoutParams radarParams;
    private final Point radarScreen=new Point();
    private static final String[] sensorKeys={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    private final SignalAssociation.ParkingZeroDelay radarZeroDelay=new SignalAssociation.ParkingZeroDelay();
    private DashboardOverlays dashboardOverlays;
    private String dashboardBindings="";
    private java.util.List<DashboardLayout.Item> configuredInstruments=java.util.Collections.emptyList();
    private Map<String,DashboardLayout.Source> configuredChannels=Collections.emptyMap();
    private Set<String> migratedDisplayAssociations=Collections.emptySet();
    @Override public void onCreate(){super.onCreate();
        synchronized(lock){running=this;measurements.clear();parkingRadar.clear();try{simulation=new JSONObject("{\"esp\":false,\"obd\":false,\"comfort\":false,\"cd\":false,\"button\":\"\",\"frontLeft\":-1,\"frontCenter\":-1,\"frontRight\":-1,\"rearLeft\":-1,\"rearCenter\":-1,\"rearRight\":-1}");}catch(Exception ignored){}}
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("simulation","CANorama",NotificationManager.IMPORTANCE_LOW));
        refreshLocalizedNotification();
        getSharedPreferences("canorama_i18n",MODE_PRIVATE).registerOnSharedPreferenceChangeListener(languageChanges);
        store=new VehicleStore(this);captureSession=store.activeSession();JSONObject recovered=store.activeTrip();if(recovered!=null){tripId=recovered.optLong("id");tripStarted=recovered.optLong("started");tripDistance=recovered.optDouble("distance");tripLitres=recovered.optDouble("litres");tripComplete=false;}
        windows=(WindowManager)getSystemService(WINDOW_SERVICE);
        DashboardConfig.initialize(this);dashboardOverlays=new DashboardOverlays(this);darkScreen=new DarkScreen(this);
        voice=new VoiceController(this,a->{synchronized(lock){runButtonAction("VOICE",a,null);}});
        synchronized(lock){try{int initialBrightness=Math.max(1,Math.round(Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,255)*100f/255));simulation.put("brightness",initialBrightness<=1?0:initialBrightness);simulation.put("brightnessApplied",Settings.System.canWrite(this));}catch(Exception ignored){}}
        canBridge=new CanBridge(this,new CanBridge.Listener(){public void frame(String bus,String frame,long date,boolean historical){receiveCanFrame(bus,frame,date,historical);}public void state(boolean up,String status){synchronized(lock){try{simulation.put("esp",up);simulation.put("comfort",up);simulation.put("cd",up);simulation.put("canConnection",status);if(!up){measurements.clear();parkingRadar.clear();latestSignalValues.clear();simulation.put("decodedCan",new org.json.JSONArray());simulation.put("decodedSummary",status);simulation.put("lastCanFrame","");for(String key:sensorKeys)simulation.put(key,-1);}}catch(Exception ignored){}}}});
        handler.post(refresh);
    }
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener languageChanges=(prefs,key)->{if("language".equals(key))handler.post(()->{if(running==this)refreshLocalizedNotification();});};
    private void refreshLocalizedNotification(){
        Intent open=new Intent(this,MainActivity.class); PendingIntent pending=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        Notification.Builder b=AndroidCompat.notification(this,"simulation");startForeground(1,b.setContentTitle(I18n.t("CANorama · actif")).setContentText(I18n.t("Service et radar actifs")).setSmallIcon(android.R.drawable.ic_menu_compass).setContentIntent(pending).setOngoing(true).build());
    }
    @Override public int onStartCommand(Intent i,int flags,int id){if(i!=null&&VoiceController.TOGGLE.equals(i.getAction()))voice.toggle();if(i!=null&&ACTION_SYNC_CAPTURES.equals(i.getAction())){syncRequested.set(true);syncTrips();}return START_STICKY;}
    @Override public IBinder onBind(Intent i){return null;}
    static JSONObject snapshot(){synchronized(lock){try{
        if(running!=null)running.expireMeasurements();
        JSONObject state=simulation==null?new JSONObject():new JSONObject(simulation.toString());
        if(state.has("canConnection"))state.put("canConnection",I18n.message(state.optString("canConnection")));
        for(Map.Entry<String,Object> value:measurements.snapshot().entrySet())state.put(value.getKey(),value.getValue());
        for(Map.Entry<String,Object> value:parkingRadar.snapshot().entrySet())state.put(value.getKey(),value.getValue());
        if(running!=null){long elapsed=android.os.SystemClock.elapsedRealtime();for(Map.Entry<String,Long> value:running.measurementTimes.entrySet())state.put("voiceFresh."+value.getKey(),elapsed>=value.getValue()&&elapsed-value.getValue()<=5000);}
        return state;
    }catch(Exception e){return new JSONObject();}}}
    static Map<String,String> signalValues(DbcCatalogue catalogue,long revision){synchronized(lock){
        SimulationService service=running;
        if(service==null||service.cachedSelectionRevision!=revision||!service.decodedDbc.equals(catalogue.fingerprint))return Collections.emptyMap();
        service.clearDisconnectedSignalValues(simulation);
        return new HashMap<>(service.latestSignalValues);
    }}
    private void refreshMeasurementReference(){synchronized(lock){
        long revision=VehicleDbc.getInstance(this).selectionRevision();
        if(cachedSelectionRevision!=revision){measurements.clear();parkingRadar.clear();latestSignalValues.clear();if(simulation!=null)simulation.remove("volume");cachedSelectionRevision=revision;}
    }}
    private final Runnable refresh=new Runnable(){public void run(){AppUpdater.backgroundTick(SimulationService.this);refreshMeasurementReference();refreshDashboardBindings();JSONObject s=snapshot();synchronized(lock){clearDisconnectedSignalValues(s);}long now=System.currentTimeMillis();updateTrip(s,now);if(now>=nextSync){nextSync=now+30000;syncTrips();}if(darkScreen!=null)darkScreen.update();if(dashboardOverlays!=null)dashboardOverlays.update();handler.postDelayed(this,500);}};
    private void refreshDashboardBindings(){
        DashboardConfig.migrateDisplays(this);
        android.content.SharedPreferences prefs=DashboardConfig.prefs(this);Map<String,?> configuration=prefs.getAll();String widgetJson=(String)configuration.get(DashboardConfig.WIDGETS),overlayJson=(String)configuration.get(DashboardConfig.OVERLAYS),signature=widgetJson+"\n"+overlayJson;
        synchronized(lock){if(signature.equals(dashboardBindings))return;dashboardBindings=signature;java.util.List<DashboardLayout.Item> next=DashboardConfig.decode(widgetJson,false);next.addAll(DashboardConfig.decode(overlayJson,true));Map<String,DashboardLayout.Source> channels=DashboardLayout.channels(next);
            Set<String> changed=new HashSet<>(configuredChannels.keySet());changed.addAll(channels.keySet());for(String key:changed){DashboardLayout.Source before=configuredChannels.get(key),after=channels.get(key);if(before==null||!before.same(after)){measurements.remove(key);if(key.equals("volume"))simulation.remove("volume");}}
            configuredChannels=channels;configuredInstruments=next;migratedDisplayAssociations=DashboardConfig.migrated(this);}
    }
    private void applyDashboardBindings(Set<String> updated,DbcCatalogue catalogue){
        for(Map.Entry<String,DashboardLayout.Source> entry:configuredChannels.entrySet()){
            String key=entry.getKey();DashboardLayout.Source source=entry.getValue();if(!updated.contains(source.bus+";"+source.signal)&&!updated.contains(source.bus+";"+source.guardSignal))continue;
            String action=null;for(int n=0;n<VehicleMeasurements.KEYS.length;n++)if(VehicleMeasurements.KEYS[n].equals(key))action=VehicleMeasurements.ACTIONS[n];
            boolean level=key.equals("volume")||key.equals("brightness");
            double value=source.read(Collections.emptyMap(),latestSignalValues,catalogue.fingerprint);if(!DashboardLayout.finite(value)){measurements.remove(key);if(key.equals("volume"))simulation.remove(key);continue;}
            String decoded=java.math.BigDecimal.valueOf(value).toPlainString();
            if(level){if(key.equals("volume"))measurementTimes.put("volume",android.os.SystemClock.elapsedRealtime());int percentage=SignalAssociation.percentage(decoded);if(!simulation.has(key)||simulation.optInt(key)!=percentage||key.equals("brightness")&&!simulation.optBoolean("brightnessApplied"))changeLevel(key,percentage,true);}
            else {measurements.apply(action,decoded);measurementTimes.put(key,android.os.SystemClock.elapsedRealtime());}
        }
    }
    private void readRadarScreen(){
        windows.getDefaultDisplay().getSize(radarScreen);
        if(radar!=null&&radar.isAttachedToWindow()){
            Rect visible=new Rect();radar.getWindowVisibleDisplayFrame(visible);
            if(visible.width()>0&&visible.height()>0&&visible.width()<=radarScreen.x&&visible.height()<=radarScreen.y)radarScreen.set(visible.width(),visible.height());
        }
    }
    private void restoreRadarParams(){
        readRadarScreen();
        float scale=Math.min(1f,Math.min(radarScreen.x/330f,radarScreen.y/495f));
        radarParams.width=Math.max(1,Math.round(330*scale));radarParams.height=Math.max(1,Math.round(495*scale));
        float x=0,y=0;
        try{android.content.SharedPreferences prefs=getSharedPreferences("radar_overlay",MODE_PRIVATE);x=prefs.getFloat("x_fraction",0);y=prefs.getFloat("y_fraction",0);}catch(ClassCastException ignored){}
        RadarPosition.Offset position=RadarPosition.restore(x,y,radarScreen.x,radarScreen.y,radarParams.width,radarParams.height);
        radarParams.x=position.x;radarParams.y=position.y;
    }
    private void showRadarOverlay(){
        int type=AndroidCompat.overlayType();
        radarParams=new WindowManager.LayoutParams(330,495,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        radarParams.gravity=Gravity.CENTER;restoreRadarParams();radar=new RadarView();
        try{windows.addView(radar,radarParams);}catch(RuntimeException e){radar=null;radarParams=null;throw e;}
    }
    private void hideRadarOverlay(){RadarView view=radar;radar=null;radarParams=null;if(view!=null)windows.removeView(view);}
    private void moveRadar(int x,int y,boolean snap){
        if(radar==null||radarParams==null)return;
        readRadarScreen();
        int threshold=snap?Math.round(24*getResources().getDisplayMetrics().density):0;
        RadarPosition.Offset position=RadarPosition.constrain(x,y,radarScreen.x,radarScreen.y,radarParams.width,radarParams.height,threshold);
        radarParams.x=position.x;radarParams.y=position.y;
        if(radar.isAttachedToWindow())windows.updateViewLayout(radar,radarParams);
    }
    private void saveRadarPosition(){
        if(radarParams==null)return;
        getSharedPreferences("radar_overlay",MODE_PRIVATE).edit()
            .putFloat("x_fraction",RadarPosition.fraction(radarParams.x,radarScreen.x,radarParams.width))
            .putFloat("y_fraction",RadarPosition.fraction(radarParams.y,radarScreen.y,radarParams.height)).apply();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        refreshLocalizedNotification();
        if(dashboardOverlays!=null)dashboardOverlays.configurationChanged();
        if(radar!=null&&radarParams!=null){radar.clearGesture();restoreRadarParams();if(radar.isAttachedToWindow())windows.updateViewLayout(radar,radarParams);}
    }
    private void syncTrips(){
        final android.content.SharedPreferences prefs=getSharedPreferences("sync",MODE_PRIVATE);
        final String endpoint=prefs.getString("url","");final String token=prefs.getString("token","");
        if(endpoint.isEmpty()||token.isEmpty()){syncNeedsRetry=false;DbcUploadSync.configurationMissing(this);captureSyncStatus="En attente : configurez la synchronisation";return;}
        if(!syncing.compareAndSet(false,true))return;
        syncRequested.set(false);syncNeedsRetry=false;captureSyncStatus="Synchronisation en cours...";
        new Thread(()->{try{java.net.URL url=new java.net.URL(SyncAddress.endpoint(endpoint,"trips"));String device=prefs.getString("device","");if(device.isEmpty()){device=UUID.randomUUID().toString();prefs.edit().putString("device",device).commit();}DbcUploadSync.sendPending(this,endpoint,token,device);syncCaptures(prefs,device,token,endpoint);while(true){JSONObject trip=store.pendingTrip();if(trip==null)break;trip.put("device_id",device);byte[] payload=trip.toString().getBytes("UTF-8");javax.net.ssl.HttpsURLConnection conn=(javax.net.ssl.HttpsURLConnection)url.openConnection();try{conn.setConnectTimeout(8000);conn.setReadTimeout(8000);conn.setRequestMethod("POST");conn.setRequestProperty("Authorization","Bearer "+token);conn.setRequestProperty("Content-Type","application/json");conn.setRequestProperty("Idempotency-Key",device+"-"+trip.getLong("id"));conn.setDoOutput(true);try(OutputStream out=conn.getOutputStream()){out.write(payload);}int status=conn.getResponseCode();if(status<200||status>=300)break;ByteArrayOutputStream response=new ByteArrayOutputStream();try(InputStream input=conn.getInputStream()){byte[] buffer=new byte[1024];int n;while((n=input.read(buffer))!=-1){if(response.size()+n>16384)throw new IOException("Réponse trop volumineuse");response.write(buffer,0,n);}}JSONObject ack=new JSONObject(response.toString("UTF-8"));if(!ack.has("id")||ack.getLong("id")!=trip.getLong("id")||!(ack.opt("created") instanceof Boolean))throw new IOException("Accusé de réception invalide");store.markTripSent(trip.getLong("id"));}finally{conn.disconnect();}}}catch(Exception e){android.util.Log.w("C4","Synchronisation en attente",e);}finally{syncNeedsRetry=DbcUploadSync.failed||store.pendingCapture()!=null||store.pendingTrip()!=null;captureSyncStatus=syncNeedsRetry?"En attente de connexion ou de validation serveur":"Synchronisation terminée";syncing.set(false);FavoriteAddressesStore.backgroundSync(this);if(syncRequested.get())handler.post(()->syncTrips());}},"trip-sync").start();
    }
    private void syncCaptures(android.content.SharedPreferences prefs,String device,String token,String endpoint)throws Exception{
        final URL url=new URL(SyncAddress.endpoint(endpoint,"captures"));
        while(CaptureUploadGate.SHARED.transfer(lease->{
            lease.requireCurrent();JSONObject capture=store.pendingCapture();if(capture==null)return false;
            capture.put("device_id",device);byte[] payload=capture.toString().getBytes("UTF-8");
            javax.net.ssl.HttpsURLConnection conn=(javax.net.ssl.HttpsURLConnection)url.openConnection();
            try{
                lease.attach(()->conn.disconnect());
                conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(8000);conn.setReadTimeout(8000);
                conn.setRequestMethod("POST");conn.setRequestProperty("Authorization","Bearer "+token);
                conn.setRequestProperty("Content-Type","application/json");conn.setRequestProperty("Idempotency-Key",device+"-"+capture.getLong("id"));
                conn.setFixedLengthStreamingMode(payload.length);conn.setDoOutput(true);lease.requireCurrent();
                try(OutputStream out=conn.getOutputStream()){lease.requireCurrent();out.write(payload);}
                lease.requireCurrent();int status=conn.getResponseCode();if(status!=200&&status!=201)return false;
                ByteArrayOutputStream response=new ByteArrayOutputStream();
                try(InputStream input=conn.getInputStream()){
                    byte[] buffer=new byte[1024];int n;
                    while((n=input.read(buffer))!=-1){lease.requireCurrent();if(response.size()+n>16384)throw new IOException("Response too large");response.write(buffer,0,n);}
                }
                lease.requireCurrent();JSONObject ack=new JSONObject(response.toString("UTF-8"));
                if(!ack.has("id")||ack.getLong("id")!=capture.getLong("id")||!(ack.opt("created") instanceof Boolean))throw new IOException("Invalid capture acknowledgment");
                store.markCaptureSent(capture.getLong("id"));return true;
            }finally{conn.disconnect();}
        })){}
    }
    private void updateTrip(JSONObject state,long now){
        long elapsed=android.os.SystemClock.elapsedRealtime();double dt=tripLastElapsed==0?0:Math.min(2,Math.max(0,(elapsed-tripLastElapsed)/1000.0));tripLastElapsed=elapsed;
        boolean ignition=state.optBoolean("ignition"),hasTripData=state.has("speed")&&state.has("fuel");
        if(tripId==0 && ignition && state.optDouble("rpm",0)>500){tripId=store.startTrip(now);tripStarted=now;tripDistance=tripLitres=0;tripComplete=true;dt=0;}
        if(tripId!=0){if(ignition&&hasTripData){double d=state.optDouble("speed",0)*dt/3600.0;tripDistance+=d;tripLitres+=d*state.optDouble("fuel",0)/100.0;}if(VehicleMeasurements.tripInterrupted(state.has("ignition")?Boolean.valueOf(ignition):null,hasTripData))tripComplete=false;store.updateTrip(tripId,tripDistance,tripLitres,tripComplete);if(state.has("ignition")&&!ignition){store.endTrip(tripId,now);tripId=tripStarted=0;}}
        synchronized(lock){try{simulation.put("tripStarted",tripStarted);simulation.put("tripDistance",tripDistance);simulation.put("tripLitres",tripLitres);simulation.put("tripComplete",tripComplete);}catch(Exception e){android.util.Log.e("C4","Trip state",e);}}
    }
    private void showLevel(String label,int value,boolean applied){handler.post(()->{if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(this))return;try{handler.removeCallbacks(hideLevel);if(levelOverlay==null){levelOverlay=new android.widget.TextView(this);levelOverlay.setTextColor(Color.WHITE);levelOverlay.setTextSize(24);levelOverlay.setPadding(24,18,24,18);levelOverlay.setBackgroundColor(Color.argb(235,10,19,25));int type=AndroidCompat.overlayType();WindowManager.LayoutParams p=new WindowManager.LayoutParams(420,WindowManager.LayoutParams.WRAP_CONTENT,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;p.y=90;windows.addView(levelOverlay,p);}{android.graphics.drawable.GradientDrawable track=new android.graphics.drawable.GradientDrawable();track.setColor(Color.rgb(20,34,42));track.setCornerRadius(14);android.graphics.drawable.GradientDrawable fill=new android.graphics.drawable.GradientDrawable();fill.setColor(Color.rgb(55,135,116));fill.setCornerRadius(14);android.graphics.drawable.ClipDrawable progress=new android.graphics.drawable.ClipDrawable(fill,Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);progress.setLevel(value*100);levelOverlay.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track,progress}));String icon=label.equals("Luminosité")?"☀":"♪";android.text.SpannableString display=new android.text.SpannableString(icon+"  "+value+" %"+(applied?"":I18n.t("\nAutorisation luminosité requise")));display.setSpan(new android.text.style.RelativeSizeSpan(1.8f),0,(icon+"  "+value+" %").length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);display.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,(icon+"  "+value+" %").length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);levelOverlay.setText(display);}handler.postDelayed(hideLevel,3000);}catch(Exception e){android.util.Log.e("C4","Overlay niveau",e);}});}
    private void changeLevel(String key,int value){changeLevel(key,value,false);}
    private void changeLevel(String key,int value,boolean direct){
        int v=Math.max(0,Math.min(100,value));if(!direct&&key.equals("brightness")&&v==1)v=0;boolean applied=true;
        if(key.equals("brightness")){applied=Build.VERSION.SDK_INT<23||Settings.System.canWrite(this);if(applied)try{Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);applied=Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(1,Math.round(Math.max(1,v)*255f/100)));}catch(Exception e){applied=false;}}
        // Vehicle amplifier owns the sound level. Volume here is display-only.
        synchronized(lock){try{simulation.put(key,v);if(key.equals("brightness"))simulation.put("brightnessApplied",applied);}catch(Exception ignored){}}
        if(dashboardOverlays!=null)handler.post(()->dashboardOverlays.update());
    }
    private void receiveCanFrame(String bus,String frame,long date,boolean historical){
        String signature=CanFivePressLearner.normalize(bus,frame);
        if(signature==null)return;
        if(!historical)canLearner.record(bus,frame);
        if(!historical)refreshDashboardBindings();
        long session=captureSession;
        if(session!=0)store.addCan(session,date,bus,historical?"history":"frame",frame);
        synchronized(lock){try{
            if(simulation==null)return;
            if(historical){DbcCatalogue historyDbc=VehicleDbc.getInstance(this).catalogue();if(historyDbc!=null)historyDbc.decode(bus,frame);return;}
            simulation.put("lastCanFrame",signature);
            DbcCatalogue catalogue=VehicleDbc.getInstance(this).catalogue();
            org.json.JSONArray decoded=new org.json.JSONArray();StringBuilder summary=new StringBuilder();
            if(catalogue!=null){
                long revision=VehicleDbc.getInstance(this).selectionRevision();
                if(cachedSelectionRevision!=revision||!decodedDbc.equals(catalogue.fingerprint)){measurements.clear();parkingRadar.clear();latestSignalValues.clear();simulation.remove("volume");decodedDbc=catalogue.fingerprint;cachedSelectionRevision=revision;}
                Map<String,?> associations=getSharedPreferences("rt3_associations",MODE_PRIVATE).getAll();
                Set<String> updatedSignals=new HashSet<>();
                for(DbcCatalogue.DecodedSignal signal:catalogue.decode(bus,frame)){
                    String cacheKey=bus+";"+signal.info.key;latestSignalValues.put(cacheKey,signal.exactValue);updatedSignals.add(cacheKey);
                    long ttl=(signal.info.messageId==545||signal.info.messageId==609||signal.info.messageId==673||signal.info.messageId==935)?30000:5000;
                    freshSignals.put(cacheKey,signal.exactValue,android.os.SystemClock.elapsedRealtime(),ttl);
                    JSONObject item=new JSONObject();item.put("signal",signal.info.key);item.put("name",signal.info.name);item.put("message",signal.info.message);item.put("id",signal.info.idLabel());item.put("value",signal.value);item.put("exactValue",signal.exactValue);item.put("display",signal.displayValue());item.put("unit",signal.info.unit);item.put("label",signal.label);decoded.put(item);
                    if(summary.length()>0)summary.append('\n');summary.append(signal.info.name).append(" = ").append(signal.displayValue());
                    if(!learningButton){for(Map.Entry<String,?> entry:associations.entrySet())if(!migratedDisplayAssociations.contains(entry.getKey())&&SignalAssociation.sameSignal(entry.getKey(),signal.associationKey)&&entry.getValue() instanceof String){SignalAssociation binding=SignalAssociation.parse((String)entry.getValue());boolean accepted=binding.accepts(signal.exactValue,entry.getKey().equals(signal.associationKey));if(VoicePreferences.CAN_ACTION.equals(binding.action)){if(voiceInputGate.level(entry.getKey(),accepted))handler.post(()->voice.toggle());}else if(accepted)runButtonAction(entry.getKey(),binding.action,signal.exactValue,bus,signal.info.min,signal.info.max);}}
                }
                if(!learningButton)for(Map.Entry<String,?> entry:associations.entrySet())if(entry.getKey().startsWith("GROUP · ")&&entry.getValue() instanceof String){
                    SixInputAssociation function=SixInputAssociation.parse((String)entry.getValue());if(function==null||!function.dbc.equals(catalogue.fingerprint)||!function.touches(updatedSignals))continue;
                    String output=function.evaluate(latestSignalValues);if(output!=null){
                        double min=Double.NaN,max=Double.NaN;String outputBus=function.inputs.get(0).bus;
                        for(SixInputAssociation.Input input:function.inputs)if(!outputBus.equals(input.bus)){outputBus="*";break;}
                        if(SignalAssociation.parkingSensor(function.action)!=null){double zero=Double.parseDouble(function.zeroOutput),other=Double.parseDouble(function.otherOutput);min=Math.min(zero,other);max=Math.max(zero,other);}
                        if(VoicePreferences.CAN_ACTION.equals(function.action)){if(voiceInputGate.level(entry.getKey(),SignalAssociation.booleanValue(output)))handler.post(()->voice.toggle());}else runButtonAction(entry.getKey(),function.action,output,outputBus,min,max);simulation.put("lastFunctionOutput",output);simulation.put("lastFunction",entry.getKey());
                    }
                }
                if(!learningButton)applyDashboardBindings(updatedSignals,catalogue);
            }
            simulation.put("decodedCan",decoded);simulation.put("decodedSummary",summary.length()==0?"Aucun signal décodable · vérifier la DBC et le DLC":summary.toString());
            String key="CAN · "+signature;
            if(!learningButton&&getSharedPreferences("rt3_associations",MODE_PRIVATE).contains(key))runButtonAction(key);
        }catch(Exception e){android.util.Log.w("C4","Décodage CAN",e);}}
    }
    private void clearDisconnectedSignalValues(JSONObject state){
        latestSignalValues.keySet().retainAll(freshSignals.snapshot(android.os.SystemClock.elapsedRealtime()).keySet());
        if(!state.optBoolean("esp")){latestSignalValues.clear();parkingRadar.clear();if(simulation!=null)simulation.remove("volume");return;}
        if(!state.optBoolean("comfort"))parkingRadar.clearBus("Confort");
        if(!state.optBoolean("cd"))parkingRadar.clearBus("Chargeur CD");
        for(Iterator<String> iterator=latestSignalValues.keySet().iterator();iterator.hasNext();){String key=iterator.next();if((!state.optBoolean("comfort")&&key.startsWith("Confort;"))||(!state.optBoolean("cd")&&key.startsWith("Chargeur CD;")))iterator.remove();}
    }
    private void runButtonAction(String button) {
        String action=SignalAssociation.parse(getSharedPreferences("rt3_associations",MODE_PRIVATE).getString(button,button)).action;
        runButtonAction(button,action,null);
    }
    private void runButtonAction(String button,String action,String decodedValue) {
        runButtonAction(button,action,decodedValue,"*",Double.NaN,Double.NaN);
    }
    private void runButtonAction(String button,String action,String decodedValue,String bus,double min,double max) {
        if(learningButton)return;
        if(LegacyDashboardMigration.isObsoleteAction(action)||action.equals(LegacyDashboardMigration.REASSIGN))return;
        if(action.equals("DARK Android")){handler.post(()->{if(darkScreen!=null)darkScreen.toggle();});return;}
        if(action.equals("Assistant vocal")){if(voiceInputGate.pulse(button,android.os.SystemClock.elapsedRealtime()))handler.post(()->voice.toggle());return;}
        if(action.equals("Retour Android")||action.equals("Accueil Android")||action.startsWith("Focus ")){sendBroadcast(new Intent("com.fensoft.c4.UI_NAVIGATION").setPackage(getPackageName()).putExtra("action",action));return;}
        if(VehicleMeasurements.index(action)>=0){
            if(decodedValue==null)return;
            try{measurements.apply(action,decodedValue);measurementTimes.put(VehicleMeasurements.KEYS[VehicleMeasurements.index(action)],android.os.SystemClock.elapsedRealtime());simulation.put("lastAction",action+" = "+decodedValue);simulation.put("lastSetDecodedValue",decodedValue);}catch(IllegalArgumentException e){android.util.Log.w("C4","Mesure invalide",e);}catch(org.json.JSONException ignored){}
            return;
        }
        if(SignalAssociation.SET_PARKING_VISIBLE.equals(action)){
            if(decodedValue==null)return;
            boolean visible=SignalAssociation.booleanValue(decodedValue);
            try{simulation.put("parkingVisibility",visible?"show":"hide");simulation.put("lastAction",action+" = "+visible);simulation.put("lastSetDecodedValue",decodedValue);}catch(Exception ignored){}return;
        }
        if(action.equals(SignalAssociation.PARKING_SHOW)||action.equals(SignalAssociation.PARKING_HIDE)){
            try{simulation.put("parkingVisibility",action.equals(SignalAssociation.PARKING_SHOW)?"show":"hide");simulation.put("lastAction",action);}catch(Exception ignored){}return;
        }
        if(SignalAssociation.isSet(action)){
            String sensor=SignalAssociation.parkingSensor(action);if(sensor!=null){if(decodedValue==null)return;ParkingRadar.Reading reading=parkingRadar.apply(sensor,bus,decodedValue,min,max);try{simulation.put("lastAction",action+" = "+reading.label());simulation.put("lastSetDecodedValue",decodedValue);}catch(Exception ignored){}return;}
            if(decodedValue==null)return;int percentage=SignalAssociation.percentage(decodedValue);if(action.equals(SignalAssociation.SET_VOLUME))measurementTimes.put("volume",android.os.SystemClock.elapsedRealtime());changeLevel(action.equals(SignalAssociation.SET_VOLUME)?"volume":"brightness",percentage,true);
            try{simulation.put("lastAction",action+" = "+percentage+" %");simulation.put("lastSetDecodedValue",decodedValue);}catch(Exception ignored){}return;
        }
        if(button.startsWith("DARK ") && cameraDarkState != null && !cameraDarkState.equals(button)) {
            cameraDarkState=null; sendBroadcast(new Intent("com.fensoft.c4.DARK_CHANGED").setPackage(getPackageName()).putExtra("dark",button)); return;
        }
        if(action.equals("Quitter caméra")) { cameraDarkState=null; sendBroadcast(new Intent("com.fensoft.c4.CLOSE_CAMERA").setPackage(getPackageName())); return; }
        if(action.equals("Caméra")) {
            if(button.equals(cameraDarkState))return;
            try { Intent intent=new Intent(this,CvbsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP); if(button.startsWith("DARK ")){cameraDarkState=button;intent.putExtra("dark",button);} startActivity(intent); } catch(RuntimeException e) { cameraDarkState=null; android.util.Log.e("C4","Ouverture caméra impossible",e); }
        }
        if(action.equals("Volume +"))changeLevel("volume",simulation.optInt("volume")+5);
        else if(action.equals("Volume -"))changeLevel("volume",simulation.optInt("volume")-5);
        else if(action.equals("Brightness +"))changeLevel("brightness",(simulation.optInt("brightness")/5+1)*5);
        else if(action.equals("Brightness -"))changeLevel("brightness",Math.max(0,((simulation.optInt("brightness")-1)/5)*5));
        else if(action.equals("Piste suivante") || action.equals("Piste précédente") || action.equals("Lecture / pause")) {
            VoiceActions.media(this,action.equals("Piste suivante")?"media.next":action.equals("Piste précédente")?"media.previous":"media.toggle");
        }
        try{simulation.put("lastAction",action);}catch(Exception ignored){}
    }
    private class RadarView extends View {
        final Paint p=new Paint(3);Bitmap carImage,carSource;
        private int pointer=-1,startX,startY,originalX,originalY;
        private float downX,downY;
        private boolean dragging;
        RadarView(){
            super(SimulationService.this);setClickable(true);setContentDescription(I18n.t("Radar de stationnement déplaçable"));
            getViewTreeObserver().addOnGlobalLayoutListener(()->{
                if(radar!=this||radarParams==null)return;
                int width=radarScreen.x,height=radarScreen.y;readRadarScreen();
                if(width!=radarScreen.x||height!=radarScreen.y){clearGesture();restoreRadarParams();windows.updateViewLayout(this,radarParams);}
            });
            try(InputStream in=getAssets().open("car-transparent.png")){
                BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;
                Bitmap original=BitmapFactory.decodeStream(in,null,options);
                if(original!=null){
                    android.graphics.Matrix rotation=new android.graphics.Matrix();rotation.postRotate(90);
                    carSource=Bitmap.createBitmap(original,140,245,1120,535,rotation,true);
                    carSource.setDensity(Bitmap.DENSITY_NONE);original.recycle();
                }
            }catch(IOException e){android.util.Log.e("C4","Image véhicule",e);}
        }
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);
            if(carSource!=null&&w>0&&h>0){
                int height=Math.max(1,Math.round(170*h/330f));
                int width=Math.max(1,Math.round(height*carSource.getWidth()/(float)carSource.getHeight()));
                carImage=ArtworkBitmaps.resize(carSource,width,height);
            }
        }
        boolean interacting(){return pointer!=-1;}
        void clearGesture(){pointer=-1;dragging=false;}
        private float rawX(MotionEvent e,int index){return e.getRawX()+e.getX(index)-e.getX();}
        private float rawY(MotionEvent e,int index){return e.getRawY()+e.getY(index)-e.getY();}
        private void drag(MotionEvent e,int index){
            float dx=rawX(e,index)-downX,dy=rawY(e,index)-downY;
            int slop=ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if(!dragging&&dx*dx+dy*dy>slop*slop)dragging=true;
            if(dragging)moveRadar(startX+Math.round(dx),startY+Math.round(dy),false);
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            if(radar!=this||radarParams==null)return false;
            if(event.getActionMasked()!=MotionEvent.ACTION_DOWN&&pointer==-1)return false;
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    pointer=event.getPointerId(0);downX=event.getRawX();downY=event.getRawY();
                    originalX=startX=radarParams.x;originalY=startY=radarParams.y;dragging=false;return true;
                case MotionEvent.ACTION_MOVE:{int index=event.findPointerIndex(pointer);if(index>=0)drag(event,index);return true;}
                case MotionEvent.ACTION_POINTER_UP:
                    if(event.getPointerId(event.getActionIndex())==pointer){int index=event.getActionIndex()==0?1:0;pointer=event.getPointerId(index);downX=rawX(event,index);downY=rawY(event,index);startX=radarParams.x;startY=radarParams.y;}return true;
                case MotionEvent.ACTION_UP:{
                    int index=event.findPointerIndex(pointer);if(index>=0)drag(event,index);
                    if(dragging){moveRadar(radarParams.x,radarParams.y,true);saveRadarPosition();}else performClick();
                    clearGesture();return true;
                }
                case MotionEvent.ACTION_CANCEL:moveRadar(originalX,originalY,false);clearGesture();return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
        @Override protected void onDraw(Canvas c){
            c.drawColor(Color.argb(225,10,19,25));float scale=getHeight()/330f;
            if(carImage!=null){p.setColor(Color.WHITE);p.setFilterBitmap(false);c.drawBitmap(carImage,Math.round((getWidth()-carImage.getWidth())/2f),Math.round(160*scale-carImage.getHeight()/2f),p);}
            c.save();
            c.translate(getWidth()/2f-210f*scale,0);c.scale(scale,scale);JSONObject s=snapshot();
            for(int i=0;i<sensorKeys.length;i++){
                int bars=s.optInt(sensorKeys[i],-1),total=s.optInt(sensorKeys[i]+"MaxBars",0);
                boolean front=i<3;int col=i%3;float fraction=total>0?bars/(float)total:0;
                int active=fraction>2f/3?Color.rgb(228,93,80):fraction>1f/3?Color.rgb(241,179,60):Color.rgb(70,188,142);
                // Parallel rounded-bumper contours, rather than a fan centered on the car.
                float step=total>1?46f/(total-1):0;
                p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(total>1?Math.max(.5f,Math.min(7f,step*.65f)):7f);
                for(int j=0;j<total;j++){
                    float depth=total>1?j/(float)(total-1):1;
                    float gap=54-depth*46,radius=14+gap,cornerY=front?89:231;
                    p.setColor(bars>=0&&j<bars?active:Color.rgb(52,70,80));
                    if(col==1){float y=front?75-gap:245+gap;c.drawLine(192,y,228,y,p);}
                    else {float x=col==0?184:236;RectF corner=new RectF(x-radius,cornerY-radius,x+radius,cornerY+radius);float angle=front?(col==0?180:270):(col==0?90:0);c.drawArc(corner,angle,90,false,p);}
                }
            }
            p.setStyle(Paint.Style.FILL);p.setStrokeCap(Paint.Cap.BUTT);c.restore();
        }
    }
    private void expireMeasurements(){long now=android.os.SystemClock.elapsedRealtime();for(Iterator<Map.Entry<String,Long>> it=measurementTimes.entrySet().iterator();it.hasNext();){Map.Entry<String,Long> e=it.next();if(now-e.getValue()>=5000){measurements.remove(e.getKey());if(e.getKey().equals("volume")&&simulation!=null)simulation.remove("volume");it.remove();}}}
    @Override public void onDestroy(){getSharedPreferences("canorama_i18n",MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(languageChanges);if(voice!=null)voice.destroy();synchronized(lock){if(running==this)running=null;}if(canBridge!=null){canBridge.close();canBridge=null;}canLearner.cancel();learningButton=false;handler.removeCallbacksAndMessages(null);if(dashboardOverlays!=null){dashboardOverlays.close();dashboardOverlays=null;}if(darkScreen!=null){darkScreen.close();darkScreen=null;}CockpitAndroidEvents.close();if(levelOverlay!=null)windows.removeView(levelOverlay);hideRadarOverlay();super.onDestroy();}
}
