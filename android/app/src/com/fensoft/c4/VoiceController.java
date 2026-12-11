package com.fensoft.c4;

import android.Manifest;
import android.app.Service;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Idle means no window, recognizer, microphone or pending recognition request. */
final class VoiceController {
    static final String TOGGLE="com.fensoft.c4.VOICE_TOGGLE";
    private final Service context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final VoicePreferences config;
    private final VoiceActions actions;
    private final VoiceSession session=new VoiceSession();
    private final AudioManager audio;
    private SpeechRecognizer recognizer;
    private WindowManager windows;
    private VoiceCard card;
    private TextView status,transcript;
    private TextToSpeech tts;
    private boolean ttsReady,focus;
    private Runnable deadline;
    private boolean destroyed;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener;
    private final SharedPreferences languagePreferences;
    private final SharedPreferences.OnSharedPreferenceChangeListener languageListener;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    VoiceController(Service c,VoiceActions.Base base){context=c;config=new VoicePreferences(c);actions=new VoiceActions(c,config,base);audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);windows=(WindowManager)c.getSystemService(Context.WINDOW_SERVICE);preferenceListener=(p,key)->{if("enabled".equals(key)&&!p.getBoolean(key,true))main.post(this::close);};config.prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
        languagePreferences=c.getSharedPreferences("canorama_i18n",Context.MODE_PRIVATE);languageListener=(p,key)->{if("language".equals(key))main.post(()->{close();if(tts!=null){tts.shutdown();tts=null;}ttsReady=false;});};languagePreferences.registerOnSharedPreferenceChangeListener(languageListener);
    }
    static void request(Context c){Intent i=new Intent(c,SimulationService.class).setAction(TOGGLE);if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);}
    void toggle(){
        if(destroyed)return;
        if(card!=null){close();return;}
        if(SimulationService.learningButton){Toast.makeText(context,VoiceUi.t(context,"Terminez l'apprentissage CAN avant le vocal"),Toast.LENGTH_SHORT).show();return;}
        if(!config.prefs.getBoolean("enabled",true)){Toast.makeText(context,VoiceUi.t(context,"Le vocal est désactivé dans les réglages"),Toast.LENGTH_SHORT).show();return;}
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!Settings.canDrawOverlays(context)){
            try{context.startActivity(new Intent(context,VoicePermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(RuntimeException e){Toast.makeText(context,VoiceUi.t(context,"Autorisez le vocal dans Réglages > Vocal"),Toast.LENGTH_LONG).show();}return;
        }
        ComponentName google=null;for(ResolveInfo info:context.getPackageManager().queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE),0))if("com.google.android.googlequicksearchbox".equals(info.serviceInfo.packageName)){google=new ComponentName(info.serviceInfo.packageName,info.serviceInfo.name);break;}
        if(google==null){CockpitAndroidEvents.get(context).voice("unavailable","");Toast.makeText(context,VoiceUi.t(context,"Reconnaissance vocale Google indisponible"),Toast.LENGTH_LONG).show();return;}
        long token=session.begin();
        try{
            showCard();status.setText(VoiceUi.t(context,"Préparation du micro…"));transcript.setText("");
            CockpitAndroidEvents.get(context).voice("listening","");
            recognizer=SpeechRecognizer.createSpeechRecognizer(context,google);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle p){if(session.current(token)){card.setStage(VoiceCard.Stage.LISTENING);status.setText(VoiceUi.t(context,"J'écoute…"));}}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){if(session.current(token)&&card!=null)card.rms(rms);}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){if(session.current(token)){card.setStage(VoiceCard.Stage.PROCESSING);status.setText(VoiceUi.t(context,"Je cherche la commande…"));}}
                public void onEvent(int kind,Bundle data){}
                public void onPartialResults(Bundle data){if(!session.current(token)||data==null)return;ArrayList<String> words=data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(words!=null&&!words.isEmpty())transcript.setText(words.get(0));}
                public void onError(int code){if(!session.accept(token))return;releaseRecognizer();clearDeadline();card.setStage(VoiceCard.Stage.ERROR);CockpitAndroidEvents.get(context).voice("unavailable","");status.setText(VoiceUi.t(context,"Pas de commande exécutée"));transcript.setText(error(code));dismissLater(token,3000);}
                public void onResults(Bundle data){
                    if(!session.accept(token))return;releaseRecognizer();clearDeadline();ArrayList<String> words=data==null?null:data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(destroyed||SimulationService.learningButton||!config.prefs.getBoolean("enabled",true)){close();return;}
                    if(words==null||words.isEmpty()){card.setStage(VoiceCard.Stage.ERROR);status.setText(VoiceUi.t(context,"Je n'ai pas compris"));dismissLater(token,2500);return;}
                    VoiceCommands.Recognition recognition=VoiceCommands.recognize(words,config.grammar());
                    String text=recognition.text;CockpitAndroidEvents.get(context).voice("recognized",text);transcript.setText(text);VoiceCommands.Match match=recognition.match;
                    if(match.ids.size()!=1){card.setStage(VoiceCard.Stage.ERROR);status.setText(match.ids.isEmpty()?VoiceUi.t(context,"Commande non reconnue"):VoiceUi.t(context,"Plusieurs actions correspondent · précisez"));dismissLater(token,3500);return;}
                    if(match.id.equals("cancel")){close();return;}
                    VoiceActions.Reply reply=actions.execute(match);card.setStage(VoiceCard.Stage.RESULT);status.setText(reply.text);
                    if(config.prefs.getBoolean("tts",true)&&(reply.information||config.prefs.getBoolean("confirm",false)))speak(token,reply.text);else dismissLater(token,2500);
                }
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,I18n.locale(context).toLanguageTag()).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,10);
            deadline=()->{if(session.current(token)){close();Toast.makeText(context,VoiceUi.t(context,"Écoute annulée après 30 secondes"),Toast.LENGTH_SHORT).show();}};main.postDelayed(deadline,30000);recognizer.startListening(intent);
        }catch(RuntimeException e){close();Toast.makeText(context,VoiceUi.t(context,"Impossible de démarrer le vocal"),Toast.LENGTH_LONG).show();}
    }
    private int dp(int value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    private void showCard(){
        card=new VoiceCard(context,()->{if(recognizer!=null)try{recognizer.stopListening();}catch(RuntimeException ignored){close();}},this::close);
        status=card.status;transcript=card.transcript;
        int width=Math.min(dp(500),context.getResources().getDisplayMetrics().widthPixels-dp(24));int type=AndroidCompat.overlayType();
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,-2,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;p.y=dp(56);p.setTitle("CANorama voice card");windows.addView(card,p);
    }
    private void speak(long token,String text){
        if(!VoicePreferences.googleTtsAvailable(context)){status.setText(text+VoiceUi.t(context,"\nTTS Google indisponible"));dismissLater(token,3000);return;}
        dismissLater(token,15000);
        if(ttsReady&&tts!=null){speakReady(token,text);return;}
        try{tts=new TextToSpeech(context,result->main.post(()->{if(!session.same(token)||card==null)return;if(result!=TextToSpeech.SUCCESS){stopTts();dismissLater(token,2500);return;}ttsReady=true;speakReady(token,text);}),"com.google.android.tts");}catch(RuntimeException e){dismissLater(token,2500);}
    }
    @SuppressWarnings("deprecation") // Legacy focus pairs with releaseFocus on API 23; onError(String) is abstract.
    private void speakReady(long token,String text){
        if(!session.same(token)||card==null)return;
        String chosen=config.voice();int applied=TextToSpeech.ERROR;
        if(chosen.isEmpty())applied=tts.setLanguage(I18n.locale(context));else{Set<Voice> voices=tts.getVoices();if(voices!=null)for(Voice v:voices)if(chosen.equals(v.getName())&&v.getLocale().getLanguage().equals(I18n.language(context))){applied=tts.setVoice(v);break;}}
        Voice selected=tts.getVoice();if(applied<0||(!chosen.isEmpty()&&(selected==null||!chosen.equals(selected.getName())))){status.setText(text+VoiceUi.t(context,"\nVoix choisie indisponible"));dismissLater(token,3000);return;}
        focusListener=change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)main.post(()->{if(session.same(token))close();});};
        focus=audio.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if(!focus){dismissLater(token,2500);return;}
        final String id="canorama-voice-"+token;
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            public void onStart(String utterance){}
            public void onDone(String utterance){if(id.equals(utterance))main.post(()->{if(session.same(token)){releaseFocus();dismissLater(token,1000);}});}
            public void onError(String utterance){if(id.equals(utterance))main.post(()->{if(session.same(token)){releaseFocus();dismissLater(token,2500);}});}
        });
        if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id)==TextToSpeech.ERROR){releaseFocus();dismissLater(token,2500);}
    }
    @SuppressWarnings("deprecation") // Paired with the legacy focus request for API 23 compatibility.
    private void releaseFocus(){if(focus){audio.abandonAudioFocus(focusListener);focus=false;}focusListener=null;}
    private void clearDeadline(){if(deadline!=null){main.removeCallbacks(deadline);deadline=null;}}
    private void dismissLater(long token,long ms){clearDeadline();deadline=()->{if(session.same(token))close();};main.postDelayed(deadline,ms);}
    private void releaseRecognizer(){SpeechRecognizer old=recognizer;recognizer=null;if(old!=null)try{old.cancel();old.destroy();}catch(RuntimeException ignored){}}
    private void stopTts(){if(tts!=null){try{tts.stop();}catch(RuntimeException ignored){}if(!ttsReady){tts.shutdown();tts=null;}}}
    void close(){if(recognizer!=null)CockpitAndroidEvents.get(context).voice("cancelled","");session.cancel();clearDeadline();releaseRecognizer();stopTts();releaseFocus();if(card!=null){try{windows.removeView(card);}catch(RuntimeException ignored){}card=null;}status=null;transcript=null;}
    void destroy(){destroyed=true;config.prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);languagePreferences.unregisterOnSharedPreferenceChangeListener(languageListener);close();if(tts!=null){tts.shutdown();tts=null;}ttsReady=false;}
    private String error(int code){switch(code){case 1:case 2:return VoiceUi.t(context,"Connexion Google indisponible");case 6:case 7:return VoiceUi.t(context,"Aucune phrase comprise");case 9:return VoiceUi.t(context,"Autorisation microphone requise");case 8:return VoiceUi.t(context,"Microphone occupé");default:return VoiceUi.t(context,"Reconnaissance indisponible (")+code+")";}}
}
