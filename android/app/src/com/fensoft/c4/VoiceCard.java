package com.fensoft.c4;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Compact transient assistant surface, independent of the dashboard's page layout. */
final class VoiceCard extends LinearLayout {
    enum Stage {PREPARING,LISTENING,PROCESSING,RESULT,ERROR}
    static final int ACCENT=Color.rgb(113,222,199),MUTED=Color.rgb(168,192,196);
    final TextView status,transcript;
    private final TextView finish,cancel;
    private final ProgressBar progress;
    private final ImageView mic;
    private final Meter meter;
    private Stage stage;
    VoiceCard(Context c,Runnable stopListening,Runnable close){
        super(c);setTag("voice-card");setOrientation(VERTICAL);setPadding(dp(20),dp(16),dp(20),dp(14));setElevation(dp(16));setBackground(shape(Color.rgb(17,34,41),22,Color.argb(95,113,222,199)));
        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);addView(header,new LayoutParams(-1,-2));
        FrameLayout circle=new FrameLayout(c);circle.setBackground(shape(Color.rgb(30,67,66),24,Color.TRANSPARENT));LayoutParams cp=new LayoutParams(dp(48),dp(48));cp.setMargins(0,0,dp(14),0);header.addView(circle,cp);
        mic=new ImageView(c);int icon=getResources().getIdentifier("lucide_mic","drawable",c.getPackageName());if(icon!=0)mic.setImageDrawable(c.getDrawable(icon));mic.setColorFilter(ACCENT);FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER);circle.addView(mic,ip);mic.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout titles=new LinearLayout(c);titles.setOrientation(VERTICAL);header.addView(titles,new LayoutParams(0,-2,1));TextView eyebrow=text(VoiceUi.t(getContext(),"CANORAMA  ·  VOCAL"),11,MUTED);eyebrow.setLetterSpacing(.10f);titles.addView(eyebrow);
        status=text(VoiceUi.t(getContext(),"Préparation…"),22,Color.rgb(238,247,247));status.setTypeface(null,Typeface.BOLD);status.setTag("voice-status");status.setMaxLines(3);titles.addView(status);
        progress=new ProgressBar(c);progress.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));LayoutParams pp=new LayoutParams(dp(22),dp(22));pp.setMargins(dp(10),0,0,0);header.addView(progress,pp);
        meter=new Meter(c);LayoutParams mp=new LayoutParams(-1,dp(40));mp.setMargins(0,dp(6),0,0);addView(meter,mp);
        transcript=text("",16,MUTED);transcript.setTag("voice-transcript");transcript.setMaxLines(3);transcript.setLineSpacing(dp(2),1f);LayoutParams tp=new LayoutParams(-1,-2);tp.setMargins(0,dp(8),0,dp(10));addView(transcript,tp);
        View divider=new View(c);divider.setBackgroundColor(Color.argb(30,168,192,196));addView(divider,new LayoutParams(-1,dp(1)));
        LinearLayout buttons=new LinearLayout(c);LayoutParams bp=new LayoutParams(-1,-2);bp.setMargins(0,dp(12),0,0);addView(buttons,bp);
        cancel=action(VoiceUi.t(getContext(),"Annuler"),false,close);cancel.setTag("voice-close");LayoutParams cancelParams=new LayoutParams(0,dp(40),1);cancelParams.setMargins(0,0,dp(10),0);buttons.addView(cancel,cancelParams);
        finish=action(VoiceUi.t(getContext(),"Terminer"),true,stopListening);buttons.addView(finish,new LayoutParams(0,dp(40),1));setStage(Stage.PREPARING);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius,int border){GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));if(border!=Color.TRANSPARENT)bg.setStroke(dp(1),border);return bg;}
    private TextView text(String value,int size,int color){TextView t=new TextView(getContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    private TextView action(String label,boolean primary,Runnable callback){TextView t=text(label,15,primary?Color.rgb(13,36,36):Color.rgb(224,239,239));t.setGravity(Gravity.CENTER);t.setTypeface(null,Typeface.BOLD);GradientDrawable bg=shape(primary?ACCENT:Color.rgb(30,48,55),11,primary?Color.TRANSPARENT:Color.argb(70,168,192,196));t.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(45,255,255,255)),bg,null));t.setFocusable(true);t.setClickable(true);t.setOnClickListener(v->callback.run());t.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");}});return t;}
    void setStage(Stage value){stage=value;boolean listening=value==Stage.LISTENING;meter.setVisibility(listening?VISIBLE:GONE);progress.setVisibility(value==Stage.PREPARING||value==Stage.PROCESSING?VISIBLE:GONE);finish.setEnabled(listening);finish.setAlpha(listening?1f:.35f);cancel.setText(value==Stage.RESULT||value==Stage.ERROR?VoiceUi.t(getContext(),"Fermer"):VoiceUi.t(getContext(),"Annuler"));mic.setColorFilter(value==Stage.ERROR?Color.rgb(244,145,145):ACCENT);}
    void rms(float value){if(stage==Stage.LISTENING){meter.level=Math.max(0,Math.min(1,(value+2)/12f));meter.invalidate();}}
    private final class Meter extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);float level;
        Meter(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){float center=getWidth()/2f,y=getHeight()/2f;paint.setColor(ACCENT);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(dp(4));for(int i=-3;i<=3;i++){float factor=1-Math.abs(i)*.19f,height=dp(3)+(dp(13)*level*factor);float x=center+i*dp(10);paint.setAlpha((int)(125+130*factor));canvas.drawLine(x,y-height,x,y+height,paint);}}
    }
}
