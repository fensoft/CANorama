package com.fensoft.c4;

import android.app.*;
import android.os.*;
import android.widget.*;
import java.io.IOException;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Private editor/chooser. Edits are durable before sync; only a destination tap opens GPS. */
public final class FavoriteAddressesActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private FavoriteAddressesStore store;
    private LinearLayout content;
    private TextView status;
    private Button refresh,discard;
    private long generation;
    private boolean loading,visible,again;
    private String displayedScope="";
    private final Runnable polling=new Runnable(){public void run(){if(!visible)return;load();main.postDelayed(this,20000);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new FavoriteAddressesStore(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(SettingsUi.dp(this,18),SettingsUi.dp(this,12),SettingsUi.dp(this,18),SettingsUi.dp(this,12));root.setBackgroundColor(SettingsUi.theme(this).background);
        LinearLayout heading=new LinearLayout(this);heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        heading.addView(button(I18n.t("Retour"),this::finish));heading.addView(SettingsUi.label(this,I18n.t("Adresses favorites"),24,SettingsUi.theme(this).text),new LinearLayout.LayoutParams(0,-2,1));root.addView(heading);
        root.addView(SettingsUi.label(this,I18n.t("Android ↔ Home Assistant · les changements sont conservés dans l'ordre jusqu'à confirmation du serveur. Un appui sur une adresse activée ouvre le GPS configuré dans Vocal."),16,SettingsUi.theme(this).text));
        LinearLayout actions=new LinearLayout(this);refresh=button(I18n.t("Synchroniser / réessayer"),this::load);actions.addView(refresh,new LinearLayout.LayoutParams(0,-2,1));actions.addView(button(I18n.t("Ajouter une adresse"),()->edit(null,null)),new LinearLayout.LayoutParams(0,-2,1));root.addView(actions);
        discard=button(I18n.t("Abandonner la file en attente…"),this::confirmDiscard);root.addView(discard);
        status=SettingsUi.label(this,"",16,SettingsUi.theme(this).text);root.addView(status);
        ScrollView scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(1);scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    private Button button(String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
    @Override protected void onResume(){super.onResume();visible=true;load();main.postDelayed(polling,20000);}
    @Override protected void onPause(){visible=false;main.removeCallbacks(polling);super.onPause();}
    private void show(FavoriteAddressesClient client,String message){
        content.removeAllViews();displayedScope=client==null?"":client.scope;
        if(client==null){status.setText(message);discard.setEnabled(false);return;}
        try{
            FavoriteAddressesStore.View view=store.view(client);discard.setEnabled(view.pending>0);
            String saved=view.confirmed==null?I18n.t("Aucune liste HA confirmée en cache."):I18n.t("Dernière liste HA confirmée : ")+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(view.confirmed.fetchedAt));
            status.setText(message+"\n"+view.pending+I18n.t(" modification(s) en attente")+(view.pending>0?I18n.t(" · aperçu local non confirmé"):"")+"\n"+saved+(view.error.isEmpty()?"":"\n"+view.error));
            if(view.items.isEmpty())SettingsUi.status(this,content,I18n.t("Aucune adresse. Ajoutez-en ici ou depuis Home Assistant."));
            for(FavoriteAddressesClient.Entry entry:view.items){
                String label=entry.name+(entry.enabled?"":I18n.t(" · désactivée"))+(view.pendingIds.contains(entry.id)?" · en attente":"")+"\n"+entry.address;
                LinearLayout row=new LinearLayout(this);row.setOrientation(1);content.addView(row,new LinearLayout.LayoutParams(-1,-2));
                SettingsUi.action(this,row,label,()->choose(client.scope,entry.id),entry.enabled);
                row.addView(button(I18n.t("Modifier / supprimer · ")+entry.name,()->edit(client.scope,entry)),new LinearLayout.LayoutParams(-1,-2));
            }
        }catch(IOException error){status.setText(message+"\n"+error.getMessage()+I18n.t("\nLa file n'a pas été effacée."));discard.setEnabled(true);}
    }
    private void load(){
        if(loading){if(!displayedScope.equals(store.currentScope()))show(null,I18n.t("Compte Home Assistant modifié. Chargement en cours…"));return;}
        final FavoriteAddressesClient client;try{client=store.client();}catch(IOException error){show(null,error.getMessage());return;}
        show(client,I18n.t("Synchronisation avec Home Assistant…"));loading=true;refresh.setEnabled(false);final long token=++generation;
        worker.execute(()->{
            String error=null;boolean ran=false;try{ran=store.sync(client);}catch(IOException failure){error=failure.getMessage();}final String resultError=error;final boolean completed=ran;
            runOnUiThread(()->{
                if(token!=generation||isFinishing()||isDestroyed())return;loading=false;refresh.setEnabled(true);
                if(!client.scope.equals(store.currentScope()))show(null,I18n.t("Compte Home Assistant modifié. Rechargez la liste."));
                else show(client,resultError==null?(completed?I18n.t("Échange terminé ; seuls les changements confirmés sont retirés de la file."):I18n.t("Synchronisation déjà en cours ; aperçu local.")):I18n.t("Synchronisation en attente. La tête de file sera réessayée sans changement d'identifiant."));
                if(again&&visible){again=false;main.postDelayed(()->{if(visible)load();},200);}
            });
        });
    }
    private void changed(){if(loading)again=true;else load();}
    private void edit(String expectedScope,FavoriteAddressesClient.Entry entry){
        final FavoriteAddressesClient client;try{client=store.client();}catch(IOException error){problem(error.getMessage());return;}
        if(expectedScope!=null&&!expectedScope.equals(client.scope)){show(null,I18n.t("Compte Home Assistant modifié. Rechargez la liste."));return;}
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(24,8,24,8);
        EditText name=new EditText(this);name.setSingleLine(true);name.setHint(I18n.t("Nom à prononcer · 80 caractères maximum"));form.addView(name);
        EditText address=new EditText(this);address.setMinLines(2);address.setMaxLines(4);address.setHint(I18n.t("Adresse / lieu · 500 caractères maximum, pas de lien"));form.addView(address);
        CheckBox enabled=new CheckBox(this);enabled.setText(I18n.t("Adresse activée (liste GPS et commandes vocales)"));enabled.setChecked(entry==null||entry.enabled);form.addView(enabled);
        if(entry!=null){name.setText(entry.name);address.setText(entry.address);}
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(entry==null?I18n.t("Ajouter une adresse"):entry.name).setView(form).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Enregistrer"),null);
        if(entry!=null)builder.setNeutralButton(I18n.t("Supprimer"),(d,w)->new AlertDialog.Builder(this).setTitle(I18n.t("Supprimer cette adresse ?")).setMessage(I18n.t("La suppression sera placée à la suite des changements déjà en attente.")).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Supprimer"),(dialog,which)->{
            try{store.change(client.scope,"remove",entry.id,null,null,false);changed();}catch(IOException error){problem(error.getMessage());}
        }).show());
        AlertDialog dialog=builder.create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{store.change(client.scope,entry==null?"add":"edit",entry==null?null:entry.id,name.getText().toString().trim(),address.getText().toString().trim(),enabled.isChecked());dialog.dismiss();changed();}
            catch(IOException error){address.setError(error.getMessage());}
        }));dialog.show();
    }
    private void confirmDiscard(){final String scope=displayedScope;new AlertDialog.Builder(this).setTitle(I18n.t("Abandonner tous les changements en attente ?")).setMessage(I18n.t("Les modifications locales non confirmées seront abandonnées, puis la liste Home Assistant sera rechargée. Un changement déjà reçu par le serveur ne peut pas être annulé ainsi.")).setNegativeButton(I18n.t("Conserver"),null).setPositiveButton(I18n.t("Abandonner et recharger"),(d,w)->{
        try{store.discard(scope);changed();}catch(IOException error){problem(error.getMessage());}
    }).show();}
    private void problem(String text){new AlertDialog.Builder(this).setMessage(text).setPositiveButton(I18n.t("Fermer"),null).show();}
    private void choose(String scope,String id){
        try{
            FavoriteAddressesClient client=store.client();if(!scope.equals(client.scope))throw new IOException(I18n.t("Compte modifié. Rechargez les adresses."));
            for(FavoriteAddressesClient.Entry entry:store.view(client).items)if(entry.enabled&&entry.id.equals(id)){
                if(!scope.equals(store.currentScope()))throw new IOException(I18n.t("Compte modifié. Rechargez les adresses."));
                VoiceActions.Reply reply=new VoiceActions(this,new VoicePreferences(this),action->{}).navigateAddress(entry.address,entry.name);Toast.makeText(this,reply.text,Toast.LENGTH_LONG).show();return;
            }throw new IOException("Cette adresse n'est plus disponible. Rechargez la liste.");
        }catch(IOException error){problem(error.getMessage());}
    }
    @Override protected void onDestroy(){generation++;main.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy();}
}
