package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.*;

/** Dedicated, periodically refreshed signal selection screen. All UI state stays on the main thread. */
final class SignalLearningScreen {
    final LinearLayout view;
    private final Activity activity;
    private final VehicleDbc vehicleDbc;
    private final Handler handler=new Handler();
    private final LinkedHashMap<String,DbcSignalLearner.Candidate> selected=new LinkedHashMap<>();
    private final ArrayList<DbcSignalLearner.Candidate> visible=new ArrayList<>();
    private final ArrayList<String> labels=new ArrayList<>();
    private List<DbcSignalLearner.Candidate> latest=new ArrayList<>();
    private final TextView reference,status,preview;
    private final Button importButton,restartButton;
    private final EditText search;
    private final DecodedValueFilterEditor valueFilter;
    private final ListView list;
    private final ArrayAdapter<String> adapter;
    private DbcCatalogue catalogue;
    private boolean closed,observing,importing;
    private int analyses;
    private AlertDialog dialog;
    private TextView fullDecode;
    private final ArrayDeque<DbcCatalogue.DecodedSignal> importQueue=new ArrayDeque<>();

    SignalLearningScreen(Activity activity,VehicleDbc vehicleDbc,Runnable back){
        this.activity=activity;this.vehicleDbc=vehicleDbc;
        view=new LinearLayout(activity);view.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(activity);header.setGravity(android.view.Gravity.CENTER_VERTICAL);view.addView(header);
        header.addView(button(I18n.t("‹ Retour"),back));header.addView(text(I18n.t("Apprendre · Signaux favoris"),22),new LinearLayout.LayoutParams(0,-2,1));
        importButton=button(I18n.t("Ajouter aux favoris (0)"),()->beginImport());header.addView(importButton);
        reference=text("",14);view.addView(reference);
        LinearLayout tools=new LinearLayout(activity);tools.setGravity(android.view.Gravity.CENTER_VERTICAL);view.addView(tools);
        tools.addView(button(I18n.t("DBC et décodage"),()->showDecode()));restartButton=button(I18n.t("Recommencer"),()->{
            if(selected.isEmpty())restart();else {dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Recommencer l’observation ?")).setMessage(I18n.t("La sélection actuelle sera effacée.")).setPositiveButton(I18n.t("Recommencer"),(d,w)->restart()).setNegativeButton(I18n.t("Annuler"),null).create();dialog.show();}
        });tools.addView(restartButton);
        status=text("",14);tools.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        preview=text(I18n.t("En attente de trames CAN…"),13);preview.setMaxLines(2);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);view.addView(preview);
        LinearLayout filters=new LinearLayout(activity);filters.setGravity(android.view.Gravity.CENTER_VERTICAL);view.addView(filters);
        search=new EditText(activity);ThemeUi.styleInput(search);search.setSingleLine(true);search.setTextSize(15);search.setHint(I18n.t("Rechercher · message ou signal"));search.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);filters.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        valueFilter=new DecodedValueFilterEditor(activity,new DecodedValueFilter("any","",""),true);filters.addView(valueFilter,new LinearLayout.LayoutParams(0,-2,1));
        adapter=new ArrayAdapter<String>(activity,android.R.layout.simple_list_item_multiple_choice,labels){
            @Override public View getView(int position,View convertView,ViewGroup parent){TextView row=(TextView)super.getView(position,convertView,parent);row.setLayoutParams(new AbsListView.LayoutParams(-1,-2));row.setSingleLine(false);row.setTextSize(15);row.setTextColor(ThemeUi.current(activity).text);row.setPadding(12,9,12,9);return row;}
        };
        list=new ListView(activity);list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);list.setAdapter(adapter);view.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setEmptyView(emptyHint());
        list.setOnItemClickListener((parent,row,position,id)->{if(importing||closed)return;DbcSignalLearner.Candidate candidate=visible.get(position);if(list.isItemChecked(position))selected.put(candidate.signal.associationKey,candidate);else selected.remove(candidate.signal.associationKey);refreshList(false);});
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(android.text.Editable s){}public void onTextChanged(CharSequence s,int start,int before,int count){refreshList(true);}});
        valueFilter.setOnChanged(()->refreshList(true));
        restart();
    }
    private View emptyHint(){TextView empty=text(I18n.t("Appuyez exactement 5 fois sur le même bouton.\nLes signaux reçus exactement 5 fois apparaîtront ici.\nCochez les signaux à conserver, puis Ajouter aux favoris."),16);view.addView(empty);return empty;}
    private TextView text(String value,int size){TextView text=new TextView(activity);text.setText(value);text.setTextSize(size);text.setTextColor(ThemeUi.current(activity).muted);text.setPadding(8,4,8,4);return text;}
    private Button button(String label,Runnable task){Button button=new Button(activity);button.setText(label);button.setTextSize(14);button.setAllCaps(false);button.setTextColor(ThemeUi.current(activity).text);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(ThemeUi.current(activity).raised);bg.setCornerRadius(10);button.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(4,4,6,4);button.setLayoutParams(lp);button.setPadding(12,6,12,6);button.setOnClickListener(v->task.run());return button;}
    private boolean sameDbc(){DbcCatalogue current=vehicleDbc.catalogue();return current!=null&&catalogue!=null&&catalogue.fingerprint.equals(current.fingerprint);}
    private void restart(){
        if(closed)return;DbcCatalogue current=vehicleDbc.catalogue();if(current==null){Toast.makeText(activity,I18n.t("Attendez le chargement de la DBC"),Toast.LENGTH_SHORT).show();return;}
        handler.removeCallbacks(analyse);selected.clear();latest.clear();importQueue.clear();analyses=0;catalogue=current;observing=true;importing=false;
        SimulationService.learningButton=true;SimulationService.canLearner.start(catalogue);
        reference.setText(vehicleDbc.summary().split("\n")[0]+I18n.t(" · données simulées"));refreshList(true);refreshDecode();updateStatus();handler.postDelayed(analyse,2000);
    }
    private final Runnable analyse=new Runnable(){@Override public void run(){
        if(closed||!observing)return;
        if(!sameDbc()){stopObservation();status.setText(I18n.t("DBC modifiée · recommencez l’observation"));refreshList(false);return;}
        latest=SimulationService.canLearner.snapshot();analyses++;refreshList(false);refreshDecode();updateStatus();
        if(SimulationService.canLearner.hasOverflowed()){stopObservation();status.setText(I18n.t("Limite atteinte · recommencez une session plus courte"));return;}
        handler.postDelayed(this,2000);
    }};
    private String decodeText(){org.json.JSONObject state=SimulationService.snapshot();return vehicleDbc.summary()+"\n\n"+state.optString("lastCanFrame","En attente de trames CAN…")+"\n"+state.optString("decodedSummary","");}
    private void refreshDecode(){String decoded=decodeText();org.json.JSONObject state=SimulationService.snapshot();preview.setText(state.optString("lastCanFrame",I18n.t("En attente de trames CAN…"))+"\n"+state.optString("decodedSummary",""));if(fullDecode!=null)fullDecode.setText(decoded);}
    private void showDecode(){
        ScrollView scroll=new ScrollView(activity);fullDecode=text(decodeText(),15);scroll.addView(fullDecode);
        dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("DBC et décodage en direct")).setView(scroll).setPositiveButton(I18n.t("Fermer"),null).create();dialog.setOnDismissListener(d->fullDecode=null);dialog.show();
    }
    private void updateStatus(){status.setText((observing?I18n.t("Analyse automatique · 2 s"):I18n.t("Observation arrêtée"))+" · "+analyses+I18n.t(" analyse(s)\n")+SimulationService.canLearner.totalFrames()+I18n.t(" trames · ")+latest.size()+I18n.t(" candidat(s) · ")+selected.size()+I18n.t(" conservé(s)"));}
    private void refreshList(boolean resetScroll){
        if(closed)return;int position=list.getFirstVisiblePosition(),top=list.getChildAt(0)==null?0:list.getChildAt(0).getTop();
        TreeMap<String,DbcSignalLearner.Candidate> pool=new TreeMap<>();for(DbcSignalLearner.Candidate candidate:latest)pool.put(candidate.signal.associationKey,candidate);pool.putAll(selected);
        String query=search.getText().toString().toLowerCase(Locale.ROOT);visible.clear();adapter.setNotifyOnChange(false);adapter.clear();
        for(DbcSignalLearner.Candidate candidate:pool.values())if(candidate.signal.description().toLowerCase(Locale.ROOT).contains(query)&&valueFilter.matches(candidate.signal.exactValue)){
            visible.add(candidate);adapter.add(candidate.signal.description()+" · 5 réceptions"+(selected.containsKey(candidate.signal.associationKey)?" · conservé":""));
        }
        adapter.notifyDataSetChanged();list.clearChoices();for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.containsKey(visible.get(i).signal.associationKey));
        if(!resetScroll&&position<visible.size())list.setSelectionFromTop(position,top);
        importButton.setText(I18n.t("Ajouter aux favoris (")+selected.size()+")");importButton.setEnabled(!selected.isEmpty()&&!importing&&sameDbc());restartButton.setEnabled(!importing);list.setEnabled(!importing);updateStatus();
    }
    private void stopObservation(){handler.removeCallbacks(analyse);observing=false;SimulationService.canLearner.finish();SimulationService.learningButton=false;}
    private void beginImport(){
        if(closed||selected.isEmpty()||!sameDbc())return;stopObservation();importing=true;importQueue.clear();Set<String> seen=new HashSet<>();for(DbcSignalLearner.Candidate candidate:selected.values())if(seen.add(candidate.signal.bus+";"+candidate.signal.info.key))importQueue.add(candidate.signal);refreshList(false);importNext();
    }
    private void abortImport(){importing=false;importQueue.clear();refreshList(false);}
    private void importNext(){
        if(closed)return;if(!sameDbc()){abortImport();Toast.makeText(activity,I18n.t("DBC modifiée : import interrompu"),Toast.LENGTH_LONG).show();return;}
        if(importQueue.isEmpty()){importing=false;selected.clear();refreshList(false);Toast.makeText(activity,I18n.t("Signaux ajoutés aux favoris"),Toast.LENGTH_LONG).show();return;}
        DbcCatalogue.DecodedSignal signal=importQueue.peek();EditText name=new EditText(activity);name.setSingleLine(true);name.setTextSize(17);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});name.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);name.setText(FavoriteSignals.name(activity,catalogue.fingerprint,signal.bus,signal.info.key,signal.info.name));name.selectAll();
        dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Nom du signal favori")).setMessage(signal.description()).setView(name).setPositiveButton(I18n.t("Enregistrer"),null).setNegativeButton(I18n.t("Annuler"),(d,w)->abortImport()).setOnCancelListener(d->abortImport()).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String label=name.getText().toString().trim();if(label.isEmpty()){name.setError(I18n.t("Indiquez un nom"));return;}if(!sameDbc()){abortImport();dialog.dismiss();return;}try{FavoriteSignals.put(activity,catalogue.fingerprint,signal.bus,signal.info.key,label);dialog.dismiss();selected.remove(signal.associationKey);importQueue.remove();importNext();}catch(Exception e){name.setError(e.getMessage());}}));dialog.show();
    }
    void attach(LinearLayout parent){if(view.getParent() instanceof ViewGroup)((ViewGroup)view.getParent()).removeView(view);parent.addView(view,new LinearLayout.LayoutParams(-1,0,1));}
    void close(){if(closed)return;closed=true;handler.removeCallbacks(analyse);SimulationService.canLearner.cancel();SimulationService.learningButton=false;observing=false;if(dialog!=null)dialog.dismiss();fullDecode=null;}
}
