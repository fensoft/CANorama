package com.fensoft.canoramapoc;

import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;

public final class MainActivity extends Activity {
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Engine engine=Engine.INSTANCE;
    private TextView status;
    private View drawing;
    private EditText host;
    private LinearLayout remoteActions;
    private String actionsShown="";
    private final Runnable refresh=new Runnable() { public void run() {
        status.setText(engine.summary()+(engine.stale()?SecondaryI18n.t(" / PERIME"):SecondaryI18n.t(" / ACTIF")));
        Scene current=engine.scene; String signature=engine.stale()?"":current.actionsSignature;
        if(!signature.equals(actionsShown)) { actionsShown=signature; remoteActions.removeAllViews(); if(!engine.stale())for(Scene.RemoteAction a:current.actions)button(remoteActions,a.title,()->engine.action(a.id,"phonebar")); }
        drawing.invalidate(); timer.postDelayed(this,250);
    } };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); SecondaryI18n.init(this); engine.refreshLanguage();
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(12,6,12,6); root.setBackgroundColor(Color.rgb(12,18,28));
        TextView title=new TextView(this); title.setText(SecondaryI18n.t("CANorama POC · 4 primitives · données simulées")); title.setTextColor(Color.WHITE); root.addView(title);
        LinearLayout controls=new LinearLayout(this);
        button(controls,SecondaryI18n.t("Démo locale"),()->start("demo")); button(controls,SecondaryI18n.t("Émettre"),()->start("server")); button(controls,SecondaryI18n.t("Arrêter"),()->stopService(new Intent(this,RuntimeService.class)));
        root.addView(controls); button(root,SecondaryI18n.t("Language"),()->SecondaryI18n.choose(this,()->{getPreferences(0).edit().putString("host",host.getText().toString()).apply();recreate();}));
        LinearLayout connection=new LinearLayout(this);
        host=new EditText(this); host.setTextColor(Color.WHITE); host.setSingleLine(true); host.setHintTextColor(Color.LTGRAY); host.setHint(SecondaryI18n.t("IP de l’autoradio")); host.setText(getPreferences(0).getString("host",""));
        connection.addView(host,new LinearLayout.LayoutParams(0,-2,1)); button(connection,SecondaryI18n.t("Recevoir"),()->start("client")); root.addView(connection);
        TextView addresses=new TextView(this); addresses.setText("TCP "+Engine.PORT+SecondaryI18n.t(" · IP locales : ")+addresses()); addresses.setTextColor(Color.LTGRAY); root.addView(addresses);
        status=new TextView(this); status.setTextColor(Color.LTGRAY); status.setTextSize(12); root.addView(status);
        remoteActions=new LinearLayout(this); root.addView(remoteActions);
        drawing=new View(this) {
            @Override protected void onDraw(Canvas c) { engine.viewport("phone",getWidth(),getHeight());engine.scene.draw(c,new Rect(0,0,getWidth(),getHeight()),engine.summary(),engine.stale()); }
            private float downX,downY;
            @Override public boolean onTouchEvent(MotionEvent e) {
                if(e.getAction()==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();}
                if(e.getAction()==MotionEvent.ACTION_UP && Math.hypot(e.getX()-downX,e.getY()-downY)<ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    engine.action(engine.scene.hitTest(e.getX(),e.getY(),new Rect(0,0,getWidth(),getHeight())),"surface"); performClick();
                } return true;
            }
            @Override public boolean performClick() { super.performClick(); return true; }
        };
        root.addView(drawing,new LinearLayout.LayoutParams(-1,0,1)); setContentView(root);
        if(state==null)handleIntent(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent); }
    private void handleIntent(Intent intent) {
        String mode=intent.getStringExtra("mode");
        if(intent.hasExtra("host"))host.setText(intent.getStringExtra("host"));
        if("demo".equals(mode)||"server".equals(mode)||"client".equals(mode))start(mode);
    }
    private void start(String mode) {
        String address=host.getText().toString().trim();
        if("client".equals(mode)&&address.isEmpty()) { host.setError(SecondaryI18n.t("Saisir l’IP de l’émetteur")); return; }
        getPreferences(0).edit().putString("host",address).apply();
        Intent service=new Intent(this,RuntimeService.class).putExtra("mode",mode).putExtra("host",address);
        if(Build.VERSION.SDK_INT>=26) startForegroundService(service); else startService(service);
    }
    private void button(LinearLayout parent,String text,Runnable action) { Button b=new Button(this); b.setText(text); b.setTextSize(12); b.setOnClickListener(v->action.run()); parent.addView(b); }
    private String addresses() {
        ArrayList<String> all=new ArrayList<>();
        try { for(NetworkInterface net:Collections.list(NetworkInterface.getNetworkInterfaces()))for(InetAddress a:Collections.list(net.getInetAddresses()))if(a instanceof Inet4Address&&!a.isLoopbackAddress())all.add(a.getHostAddress()); } catch(Exception ignored) {}
        return all.toString();
    }
    @Override protected void onResume() { super.onResume(); timer.post(refresh); }
    @Override protected void onPause() { timer.removeCallbacks(refresh); super.onPause(); }
}
