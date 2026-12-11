package com.fensoft.c4;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** Temporary service-owned test tool. The source, not Android's ACK timing, releases KEY outputs. */
final class KeyTestOverlay {
    private final Context context;private final CanBridge bridge;private final WindowManager windows;
    private final Handler handler=new Handler(Looper.getMainLooper());private final ExecutorService io=Executors.newFixedThreadPool(2);
    private LinearLayout panel;private TextView status,maskLabel;private Button test,release;private final CheckBox[] choices=new CheckBox[4];
    private WindowManager.LayoutParams params;private KeyTestSequence run;private CanBridge.KeyTarget runTarget;private int mask=1;private volatile boolean closed;private volatile long generation;private boolean releasing;
    private final Runnable countdown=()->tick();
    KeyTestOverlay(Context context,CanBridge bridge){this.context=context.getApplicationContext();this.bridge=bridge;windows=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);}
    void show(Activity host){
        if(closed||panel!=null)return;
        if(!Settings.canDrawOverlays(context)){host.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+context.getPackageName())));Toast.makeText(host,I18n.t("Autorisez la superposition puis rouvrez le test KEY"),Toast.LENGTH_LONG).show();return;}
        DashboardThemes.Palette t=ThemeUi.current(context);panel=new LinearLayout(context);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(10),dp(12),dp(12));panel.setContentDescription(I18n.t("Test KEY flottant"));panel.setBackground(background(t.surface));
        LinearLayout heading=new LinearLayout(context);heading.setGravity(Gravity.CENTER_VERTICAL);panel.addView(heading);
        TextView title=label(I18n.t("Test KEY · déplacer"),16,t.text);heading.addView(title,new LinearLayout.LayoutParams(0,dp(36),1));
        Button close=button("×",false);close.setTextSize(22);close.setContentDescription(I18n.t("Fermer le test KEY"));close.setOnClickListener(v->hide());heading.addView(close,new LinearLayout.LayoutParams(dp(40),dp(36)));
        title.setOnTouchListener(new View.OnTouchListener(){float downX,downY;int x,y;public boolean onTouch(View v,MotionEvent e){if(params==null)return false;if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();x=params.x;y=params.y;return true;}if(e.getActionMasked()==MotionEvent.ACTION_MOVE){Point screen=new Point();windows.getDefaultDisplay().getSize(screen);params.x=Math.max(0,Math.min(Math.max(0,screen.x-panel.getWidth()),x+Math.round(e.getRawX()-downX)));params.y=Math.max(0,Math.min(Math.max(0,screen.y-panel.getHeight()),y+Math.round(e.getRawY()-downY)));if(panel.isAttachedToWindow())windows.updateViewLayout(panel,params);return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){v.performClick();return true;}return true;}});
        status=label(I18n.t("Choisissez les sorties, puis lancez le test."),13,t.muted);status.setPadding(0,dp(6),0,dp(6));status.setMaxLines(3);panel.addView(status);
        LinearLayout outputs=new LinearLayout(context);panel.addView(outputs);
        for(int n=0;n<4;n++){final int index=n;CheckBox choice=new CheckBox(context);choice.setText(I18n.t("KEY ")+(n+1));choice.setContentDescription(I18n.t("Tester KEY ")+(n+1));choice.setTextSize(13);choice.setTextColor(t.text);choice.setPadding(0,0,0,0);choice.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{t.accent,t.muted}));choice.setChecked((mask&(1<<n))!=0);choices[n]=choice;outputs.addView(choice,new LinearLayout.LayoutParams(0,dp(44),1));choice.setOnCheckedChangeListener((b,on)->{if(on)mask|=1<<index;else mask&=~(1<<index);ready();});}
        maskLabel=label("",12,t.muted);maskLabel.setPadding(0,dp(4),0,dp(8));panel.addView(maskLabel);
        test=button("",true);test.setContentDescription(I18n.t("Lancer le test KEY"));test.setTextSize(18);test.setOnClickListener(v->{if(run!=null)cancel("Test annulé");else start();});panel.addView(test,new LinearLayout.LayoutParams(-1,dp(52)));
        release=button(I18n.t("Libérer les KEY"),false);release.setContentDescription(I18n.t("Libérer les KEY"));LinearLayout.LayoutParams releaseParams=new LinearLayout.LayoutParams(-1,dp(40));releaseParams.setMargins(0,dp(8),0,0);panel.addView(release,releaseParams);release.setOnClickListener(v->release());
        int type=AndroidCompat.overlayType();Point screen=new Point();windows.getDefaultDisplay().getSize(screen);
        params=new WindowManager.LayoutParams(Math.min(dp(328),screen.x-dp(16)),WindowManager.LayoutParams.WRAP_CONTENT,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);params.gravity=Gravity.TOP|Gravity.LEFT;params.x=Math.max(0,screen.x-params.width-dp(12));params.y=dp(56);
        try{windows.addView(panel,params);ready();}catch(RuntimeException e){panel=null;params=null;Toast.makeText(host,I18n.t("Overlay KEY indisponible : ")+e.getMessage(),Toast.LENGTH_LONG).show();}
    }
    private void start(){
        if(releasing)return;
        try{runTarget=bridge.captureKeyTarget(true);run=new KeyTestSequence(SystemClock.elapsedRealtime(),mask,runTarget);for(CheckBox choice:choices)choice.setEnabled(false);tick();}
        catch(Exception e){message(e.getMessage(),true);ready();}
    }
    private void tick(){
        KeyTestSequence active=run;if(active==null||panel==null)return;
        if(!active.current()){cancel("Test annulé : liaison changée");return;}
        long now=SystemClock.elapsedRealtime();int remaining=active.secondsRemaining(now);
        if(remaining>0){test.setEnabled(true);test.setText(remaining+I18n.t("… Annuler"));test.setContentDescription(I18n.t("Annuler le compte à rebours"));message(I18n.t("Départ dans ")+remaining+I18n.t(" s · appui 0,5 s"),false);handler.postDelayed(countdown,100);return;}
        if(!active.claim(now)){cancel("Test expiré : recommencez");return;}
        final CanBridge.KeyTarget target=runTarget;if(target==null){cancel("Test annulé : liaison changée");return;}
        // The sequence binding still guards the original session at the real writer boundary.
        test.setEnabled(false);test.setText(I18n.t("Appui · 0,5 s"));test.setContentDescription(I18n.t("Impulsion KEY en cours"));message(I18n.t("Commande temporisée par la passerelle"),false);
        io.execute(()->{try{target.pulse(active);handler.postDelayed(()->{if(run==active&&panel!=null){run=null;runTarget=null;ready();message(I18n.t("Test terminé · impulsion de 0,5 s"),false);}},KeyTestSequence.PULSE_MS);}
            catch(Exception e){handler.post(()->{if(run==active&&panel!=null){run=null;ready();message(e.getMessage(),true);}});}});
    }
    private void release(){
        if(releasing)return;
        cancel("Relâchement des KEY…");final CanBridge.KeyTarget target;try{target=bridge.captureKeyTarget(false);}catch(IOException e){message(e.getMessage(),true);return;}
        final LinearLayout owner=panel;final long operation=++generation,requested=SystemClock.elapsedRealtime();releasing=true;ready();
        io.execute(()->{try{target.release(()->{if(closed||generation!=operation||SystemClock.elapsedRealtime()-requested>1000)throw new IOException("Libération KEY annulée ou expirée");});handler.post(()->{if(panel==owner&&generation==operation){releasing=false;ready();message(I18n.t("Sorties KEY relâchées"),false);}});}catch(Exception e){handler.post(()->{if(panel==owner&&generation==operation){releasing=false;ready();message(e.getMessage(),true);}});}});
    }
    private void cancel(String reason){handler.removeCallbacks(countdown);if(run!=null)run.cancel();run=null;runTarget=null;if(panel!=null){ready();message(reason,false);}}
    private void ready(){if(panel==null||test==null||run!=null)return;for(CheckBox choice:choices)choice.setEnabled(!releasing);maskLabel.setText(I18n.t("Masque : ")+mask+I18n.t(" · délai 3 s · appui 0,5 s"));test.setEnabled(mask!=0&&!releasing);test.setText(releasing?I18n.t("Libération…"):mask==0?I18n.t("Choisissez une KEY"):I18n.t("Tester · ")+names());test.setContentDescription(I18n.t("Lancer le test KEY"));if(release!=null)release.setEnabled(!releasing);}
    private String names(){StringBuilder names=new StringBuilder();for(int n=0;n<4;n++)if((mask&(1<<n))!=0){if(names.length()>0)names.append(" + ");names.append("KEY ").append(n+1);}return names.toString();}
    private void message(String value,boolean error){if(status!=null){status.setText(value==null?I18n.t("Test non confirmé"):value);status.setTextColor(error?0xfff87171:ThemeUi.current(context).muted);}}
    private void hide(){generation++;releasing=false;cancel("Test annulé");handler.removeCallbacksAndMessages(null);LinearLayout old=panel;panel=null;params=null;if(old!=null)try{windows.removeView(old);}catch(IllegalArgumentException ignored){}test=release=null;status=maskLabel=null;}
    void shutdown(){closed=true;handler.post(()->{hide();io.shutdownNow();});}
    private int dp(float value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    private android.graphics.drawable.GradientDrawable background(int color){android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(10));return bg;}
    private TextView label(String value,int size,int color){TextView text=new TextView(context);text.setText(value);text.setTextSize(size);text.setTextColor(color);return text;}
    private Button button(String text,boolean primary){DashboardThemes.Palette t=ThemeUi.current(context);Button button=new Button(context);button.setText(text);button.setTextSize(14);button.setAllCaps(false);button.setTextColor(primary?t.background:t.text);button.setBackground(background(primary?t.accent:t.raised));button.setPadding(dp(10),0,dp(10),0);button.setMinWidth(0);button.setMinimumWidth(0);return button;}
}
