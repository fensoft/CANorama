package com.fensoft.c4;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

/** Internal, explicit onboarding. Neither granting an access nor reopening starts recording. */
public final class VoicePermissionActivity extends Activity {
    private TextView status;
    private Button start;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);setTitle("Assistant vocal");LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(24,16,24,16);box.setBackgroundColor(Color.rgb(17,34,41));
        TextView message=new TextView(this);message.setText("Autoriser le microphone et la petite carte au-dessus des applications. Google peut traiter la voix en ligne. L'écoute commence uniquement après un appui.");message.setTextColor(Color.WHITE);message.setTextSize(18);box.addView(message);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(0,16,0,16);box.addView(status);
        button(box,"Autoriser le microphone",()->{if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},71);});
        button(box,"Autoriser la petite carte",()->{if(!Settings.canDrawOverlays(this))startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));});
        start=button(box,"Parler maintenant",()->{VoiceController.request(this);finish();});button(box,"Fermer",this::finish);setContentView(box);
        getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-32,680),-2);
    }
    private Button button(LinearLayout parent,String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->action.run());parent.addView(b);return b;}
    @Override protected void onResume(){super.onResume();refresh();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);refresh();}
    private void refresh(){if(status==null)return;boolean mic=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED,overlay=Settings.canDrawOverlays(this);status.setText("Microphone : "+(mic?"autorisé":"à autoriser")+"\nPetite carte : "+(overlay?"autorisée":"à autoriser"));start.setEnabled(mic&&overlay);}
}
