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
    private final java.util.concurrent.atomic.AtomicBoolean syncRequested=new java.util.concurrent.atomic.AtomicBoolean();
    private static final Object lock=new Object();
    private static JSONObject simulation;
    static volatile boolean learningButton = false;
    static final DbcSignalLearner canLearner=new DbcSignalLearner();
    private String decodedDbc="";
    private final Map<String,String> latestSignalValues=new HashMap<>();
    private long cachedSelectionRevision=-1;
    static volatile String cameraDarkState = null;
    private static final VehicleMeasurements measurements=new VehicleMeasurements();
    static volatile CanBridge canBridge;
    private long nextSync=0;
    private final java.util.concurrent.atomic.AtomicBoolean syncing=new java.util.concurrent.atomic.AtomicBoolean();
    private VehicleStore store; static volatile long captureSession;
    private long tripId,tripStarted,tripLastElapsed; private double tripDistance,tripLitres; private boolean tripComplete=true;
    private WindowManager windows; private RadarView radar; private android.widget.TextView levelOverlay; private final Runnable hideLevel=()->{if(levelOverlay!=null){windows.removeView(levelOverlay);levelOverlay=null;}}; private final Handler handler=new Handler();
    private static final String[] sensorKeys={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
    private final SignalAssociation.ParkingZeroDelay radarZeroDelay=new SignalAssociation.ParkingZeroDelay();
    @Override public void onCreate(){super.onCreate();
        synchronized(lock){measurements.clear();try{simulation=new JSONObject("{\"esp\":false,\"obd\":false,\"comfort\":false,\"cd\":false,\"button\":\"\",\"frontLeft\":-1,\"frontCenter\":-1,\"frontRight\":-1,\"rearLeft\":-1,\"rearCenter\":-1,\"rearRight\":-1}");}catch(Exception ignored){}}
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("simulation","CANorama",NotificationManager.IMPORTANCE_LOW));
        Intent open=new Intent(this,MainActivity.class); PendingIntent pending=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"simulation"):new Notification.Builder(this);startForeground(1,b.setContentTitle("CANorama · actif").setContentText("Service et radar actifs").setSmallIcon(android.R.drawable.ic_menu_compass).setContentIntent(pending).setOngoing(true).build());
        store=new VehicleStore(this);captureSession=store.activeSession();JSONObject recovered=store.activeTrip();if(recovered!=null){tripId=recovered.optLong("id");tripStarted=recovered.optLong("started");tripDistance=recovered.optDouble("distance");tripLitres=recovered.optDouble("litres");tripComplete=false;}
        windows=(WindowManager)getSystemService(WINDOW_SERVICE);
        synchronized(lock){try{int initialBrightness=Math.max(1,Math.round(Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,255)*100f/255));simulation.put("brightness",initialBrightness<=1?0:initialBrightness);simulation.put("brightnessApplied",Settings.System.canWrite(this));}catch(Exception ignored){}}
        canBridge=new CanBridge(this,new CanBridge.Listener(){public void frame(String bus,String frame,long date,boolean historical){receiveCanFrame(bus,frame,date,historical);}public void state(boolean up,String status){synchronized(lock){try{simulation.put("esp",up);simulation.put("comfort",up);simulation.put("cd",up);simulation.put("canConnection",status);if(!up){measurements.clear();latestSignalValues.clear();simulation.put("decodedCan",new org.json.JSONArray());simulation.put("decodedSummary",status);simulation.put("lastCanFrame","");for(String key:sensorKeys)simulation.put(key,-1);}}catch(Exception ignored){}}}});
        handler.post(refresh);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){if(i!=null&&ACTION_SYNC_CAPTURES.equals(i.getAction())){syncRequested.set(true);syncTrips();}return START_STICKY;}
    @Override public IBinder onBind(Intent i){return null;}
    static JSONObject snapshot(){synchronized(lock){try{
        JSONObject state=simulation==null?new JSONObject():new JSONObject(simulation.toString());
        for(Map.Entry<String,Object> value:measurements.snapshot().entrySet())state.put(value.getKey(),value.getValue());
        return state;
    }catch(Exception e){return new JSONObject();}}}
    private void refreshMeasurementReference(){synchronized(lock){
        long revision=VehicleDbc.getInstance(this).selectionRevision();
        if(cachedSelectionRevision!=revision){measurements.clear();latestSignalValues.clear();cachedSelectionRevision=revision;}
    }}
    private final Runnable refresh=new Runnable(){public void run(){refreshMeasurementReference();JSONObject s=snapshot();synchronized(lock){clearDisconnectedSignalValues(s);}long now=System.currentTimeMillis();updateTrip(s,now);if(now>=nextSync){nextSync=now+30000;syncTrips();}boolean show=SignalAssociation.parkingShown(s.optString("parkingVisibility","auto"),s.optBoolean("reverse"),false)&&s.optBoolean("esp")&&s.optBoolean("comfort")&&(Build.VERSION.SDK_INT<23||Settings.canDrawOverlays(SimulationService.this));
        boolean allZero=true;for(String sensor:sensorKeys)allZero&=s.optDouble(sensor,Double.NaN)==0;
        if(radarZeroDelay.hidden(show,allZero,SystemClock.elapsedRealtime()))show=false;
        if(show&&radar==null){try{radar=new RadarView();int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;WindowManager.LayoutParams p=new WindowManager.LayoutParams(330,495,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);p.gravity=Gravity.CENTER;p.x=0;p.y=0;windows.addView(radar,p);}catch(Exception e){radar=null;android.util.Log.e("C4","Overlay",e);}}
        if(!show&&radar!=null){windows.removeView(radar);radar=null;}if(radar!=null)radar.invalidate();handler.postDelayed(this,500);}};
    private void syncTrips(){
        final android.content.SharedPreferences prefs=getSharedPreferences("sync",MODE_PRIVATE);
        final String endpoint=prefs.getString("url","");final String token=prefs.getString("token","");
        if(endpoint.isEmpty()||token.isEmpty()){DbcUploadSync.configurationMissing(this);captureSyncStatus="En attente : configurez la synchronisation";return;}
        if(!syncing.compareAndSet(false,true))return;
        syncRequested.set(false);captureSyncStatus="Synchronisation en cours...";
        new Thread(()->{try{java.net.URL url=new java.net.URL(SyncAddress.endpoint(endpoint,"trips"));String device=prefs.getString("device","");if(device.isEmpty()){device=UUID.randomUUID().toString();prefs.edit().putString("device",device).commit();}DbcUploadSync.sendPending(this,endpoint,token,device);syncCaptures(prefs,device,token,endpoint);while(true){JSONObject trip=store.pendingTrip();if(trip==null)break;trip.put("device_id",device);byte[] payload=trip.toString().getBytes("UTF-8");javax.net.ssl.HttpsURLConnection conn=(javax.net.ssl.HttpsURLConnection)url.openConnection();try{conn.setConnectTimeout(8000);conn.setReadTimeout(8000);conn.setRequestMethod("POST");conn.setRequestProperty("Authorization","Bearer "+token);conn.setRequestProperty("Content-Type","application/json");conn.setRequestProperty("Idempotency-Key",device+"-"+trip.getLong("id"));conn.setDoOutput(true);try(OutputStream out=conn.getOutputStream()){out.write(payload);}int status=conn.getResponseCode();if(status<200||status>=300)break;ByteArrayOutputStream response=new ByteArrayOutputStream();try(InputStream input=conn.getInputStream()){byte[] buffer=new byte[1024];int n;while((n=input.read(buffer))!=-1){if(response.size()+n>16384)throw new IOException("Réponse trop volumineuse");response.write(buffer,0,n);}}JSONObject ack=new JSONObject(response.toString("UTF-8"));if(!ack.has("id")||ack.getLong("id")!=trip.getLong("id")||!(ack.opt("created") instanceof Boolean))throw new IOException("Accusé de réception invalide");store.markTripSent(trip.getLong("id"));}finally{conn.disconnect();}}}catch(Exception e){android.util.Log.w("C4","Synchronisation en attente",e);}finally{captureSyncStatus=store.pendingCapture()==null?"Synchronisation terminee":"En attente de connexion ou de validation serveur";syncing.set(false);if(syncRequested.get())handler.post(()->syncTrips());}},"trip-sync").start();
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
    private void showLevel(String label,int value,boolean applied){handler.post(()->{if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(this))return;try{handler.removeCallbacks(hideLevel);if(levelOverlay==null){levelOverlay=new android.widget.TextView(this);levelOverlay.setTextColor(Color.WHITE);levelOverlay.setTextSize(24);levelOverlay.setPadding(24,18,24,18);levelOverlay.setBackgroundColor(Color.argb(235,10,19,25));int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;WindowManager.LayoutParams p=new WindowManager.LayoutParams(420,WindowManager.LayoutParams.WRAP_CONTENT,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;p.y=90;windows.addView(levelOverlay,p);}{android.graphics.drawable.GradientDrawable track=new android.graphics.drawable.GradientDrawable();track.setColor(Color.rgb(20,34,42));track.setCornerRadius(14);android.graphics.drawable.GradientDrawable fill=new android.graphics.drawable.GradientDrawable();fill.setColor(Color.rgb(55,135,116));fill.setCornerRadius(14);android.graphics.drawable.ClipDrawable progress=new android.graphics.drawable.ClipDrawable(fill,Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);progress.setLevel(value*100);levelOverlay.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track,progress}));String icon=label.equals("Luminosité")?"☀":"♪";android.text.SpannableString display=new android.text.SpannableString(icon+"  "+value+" %"+(applied?"":"\nAutorisation luminosité requise"));display.setSpan(new android.text.style.RelativeSizeSpan(1.8f),0,(icon+"  "+value+" %").length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);display.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,(icon+"  "+value+" %").length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);levelOverlay.setText(display);}handler.postDelayed(hideLevel,3000);}catch(Exception e){android.util.Log.e("C4","Overlay niveau",e);}});}
    private void changeLevel(String key,int value){changeLevel(key,value,false);}
    private void changeLevel(String key,int value,boolean direct){
        int v=Math.max(0,Math.min(100,value));if(!direct&&key.equals("brightness")&&v==1)v=0;boolean applied=true;
        if(key.equals("brightness")){applied=Build.VERSION.SDK_INT<23||Settings.System.canWrite(this);if(applied)try{Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);applied=Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,Math.max(1,Math.round(Math.max(1,v)*255f/100)));}catch(Exception e){applied=false;}}
        // Vehicle amplifier owns the sound level. Volume here is display-only.
        synchronized(lock){try{simulation.put(key,v);if(key.equals("brightness"))simulation.put("brightnessApplied",applied);}catch(Exception ignored){}}
        showLevel(key.equals("volume")?"Volume":"Luminosité",v,applied);
    }
    private void receiveCanFrame(String bus,String frame,long date,boolean historical){
        String signature=CanFivePressLearner.normalize(bus,frame);
        if(signature==null)return;
        if(!historical)canLearner.record(bus,frame);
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
                if(cachedSelectionRevision!=revision||!decodedDbc.equals(catalogue.fingerprint)){measurements.clear();latestSignalValues.clear();decodedDbc=catalogue.fingerprint;cachedSelectionRevision=revision;}
                Map<String,?> associations=getSharedPreferences("rt3_associations",MODE_PRIVATE).getAll();
                Set<String> updatedSignals=new HashSet<>();
                for(DbcCatalogue.DecodedSignal signal:catalogue.decode(bus,frame)){
                    String cacheKey=bus+";"+signal.info.key;latestSignalValues.put(cacheKey,signal.exactValue);updatedSignals.add(cacheKey);
                    JSONObject item=new JSONObject();item.put("signal",signal.info.key);item.put("name",signal.info.name);item.put("message",signal.info.message);item.put("id",signal.info.idLabel());item.put("value",signal.value);item.put("exactValue",signal.exactValue);item.put("display",signal.displayValue());item.put("unit",signal.info.unit);item.put("label",signal.label);decoded.put(item);
                    if(summary.length()>0)summary.append('\n');summary.append(signal.info.name).append(" = ").append(signal.displayValue());
                    if(!learningButton){for(Map.Entry<String,?> entry:associations.entrySet())if(SignalAssociation.sameSignal(entry.getKey(),signal.associationKey)&&entry.getValue() instanceof String){SignalAssociation binding=SignalAssociation.parse((String)entry.getValue());if(binding.accepts(signal.exactValue,entry.getKey().equals(signal.associationKey)))runButtonAction(entry.getKey(),binding.action,signal.exactValue);}}
                }
                if(!learningButton)for(Map.Entry<String,?> entry:associations.entrySet())if(entry.getKey().startsWith("GROUP · ")&&entry.getValue() instanceof String){
                    SixInputAssociation function=SixInputAssociation.parse((String)entry.getValue());if(function==null||!function.dbc.equals(catalogue.fingerprint)||!function.touches(updatedSignals))continue;
                    String output=function.evaluate(latestSignalValues);if(output!=null){runButtonAction(entry.getKey(),function.action,output);simulation.put("lastFunctionOutput",output);simulation.put("lastFunction",entry.getKey());}
                }
            }
            simulation.put("decodedCan",decoded);simulation.put("decodedSummary",summary.length()==0?"Aucun signal décodable · vérifier la DBC et le DLC":summary.toString());
            String key="CAN · "+signature;
            if(!learningButton&&getSharedPreferences("rt3_associations",MODE_PRIVATE).contains(key))runButtonAction(key);
        }catch(Exception e){android.util.Log.w("C4","Décodage CAN",e);}}
    }
    private void clearDisconnectedSignalValues(JSONObject state){
        if(!state.optBoolean("esp")){latestSignalValues.clear();return;}
        for(Iterator<String> iterator=latestSignalValues.keySet().iterator();iterator.hasNext();){String key=iterator.next();if((!state.optBoolean("comfort")&&key.startsWith("Confort;"))||(!state.optBoolean("cd")&&key.startsWith("Chargeur CD;")))iterator.remove();}
    }
    private void runButtonAction(String button) {
        String action=SignalAssociation.parse(getSharedPreferences("rt3_associations",MODE_PRIVATE).getString(button,button)).action;
        runButtonAction(button,action,null);
    }
    private void runButtonAction(String button,String action,String decodedValue) {
        if(learningButton)return;
        if(VehicleMeasurements.index(action)>=0){
            if(decodedValue==null)return;
            try{measurements.apply(action,decodedValue);simulation.put("lastAction",action+" = "+decodedValue);simulation.put("lastSetDecodedValue",decodedValue);}catch(IllegalArgumentException e){android.util.Log.w("C4","Mesure invalide",e);}catch(org.json.JSONException ignored){}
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
            String sensor=SignalAssociation.parkingSensor(action);if(sensor!=null){if(decodedValue==null)return;int distance=SignalAssociation.distance(decodedValue);try{simulation.put(sensor,distance);simulation.put("lastAction",action+" = "+distance+" cm");simulation.put("lastSetDecodedValue",decodedValue);}catch(Exception ignored){}return;}
            if(decodedValue==null)return;int percentage=SignalAssociation.percentage(decodedValue);changeLevel(action.equals(SignalAssociation.SET_VOLUME)?"volume":"brightness",percentage,true);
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
            int code=action.equals("Piste suivante")?android.view.KeyEvent.KEYCODE_MEDIA_NEXT:action.equals("Piste précédente")?android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS:android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            android.media.AudioManager audio=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
            audio.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,code));
            audio.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,code));
        }
        try{simulation.put("lastAction",action);}catch(Exception ignored){}
    }
    private class RadarView extends View {Paint p=new Paint(3);Bitmap carImage;RadarView(){super(SimulationService.this);try(InputStream in=getAssets().open("car-transparent.png")){carImage=BitmapFactory.decodeStream(in);}catch(IOException e){android.util.Log.e("C4","Image véhicule",e);}}protected void onDraw(Canvas c){c.drawColor(Color.argb(225,10,19,25));c.save();float scale=getHeight()/330f;c.translate(getWidth()/2f-210f*scale,0);c.scale(scale,scale);JSONObject s=snapshot();p.setColor(Color.WHITE);p.setTextSize(22);if(carImage!=null){c.save();c.rotate(90,210,160);p.setColor(Color.WHITE);p.setFilterBitmap(true);c.drawBitmap(carImage,new Rect(140,245,1260,780),new RectF(125,119.7f,295,200.3f),p);c.restore();}p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(7);p.setStrokeCap(Paint.Cap.ROUND);for(int i=0;i<6;i++){int d=s.optInt(sensorKeys[i],-1);if(d<0||d>200)continue;int level=d<=40?3:d<=100?2:1;p.setColor(level==3?Color.rgb(228,93,80):level==2?Color.rgb(241,179,60):Color.rgb(70,188,142));boolean front=i<3;int col=i%3;for(int j=0;j<level;j++){float centerX=210,centerY=160;float rx=145-j*10,ry=125-j*10;RectF oval=new RectF(centerX-rx,centerY-ry,centerX+rx,centerY+ry);float startAngle=front?249f+col*15f:69f+(2-col)*15f;c.drawArc(oval,startAngle,10,false,p);}}p.setStyle(Paint.Style.FILL);p.setStrokeCap(Paint.Cap.BUTT);c.restore();}}
    @Override public void onDestroy(){if(canBridge!=null){canBridge.close();canBridge=null;}canLearner.cancel();learningButton=false;handler.removeCallbacks(refresh);handler.removeCallbacks(hideLevel);if(levelOverlay!=null)windows.removeView(levelOverlay);if(radar!=null)windows.removeView(radar);super.onDestroy();}
}
