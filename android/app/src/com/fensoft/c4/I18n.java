package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.widget.LinearLayout;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Explicit presentation translation; callers must never pass arbitrary user content. */
final class I18n {
    private static volatile Context application;
    private static final Map<String,Map<String,String>> catalogs=new HashMap<>();
    private static Map<String,String> presetPageTitles;
    static void initialize(Context context){application=context.getApplicationContext();}
    private static Context context(Context value){if(value!=null)initialize(value);return application;}
    private static SharedPreferences preferences(Context c){return c.getSharedPreferences("canorama_i18n",Context.MODE_PRIVATE);}
    @SuppressWarnings("deprecation") // Configuration.locale is the API 23 fallback.
    static String language(Context value){
        Context c=context(value);if(c==null)return LocalePolicy.resolve("auto",Collections.singletonList(Locale.getDefault().toLanguageTag()));
        List<String> tags=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=24){android.os.LocaleList list=android.content.res.Resources.getSystem().getConfiguration().getLocales();for(int n=0;n<list.size();n++)tags.add(list.get(n).toLanguageTag());}
        else tags.add(android.content.res.Resources.getSystem().getConfiguration().locale.toLanguageTag());
        return LocalePolicy.resolve(preferences(c).getString("language","auto"),tags);
    }
    static Locale locale(Context c){return Locale.forLanguageTag(language(c));}
    static Locale locale(){return locale(null);}
    private static synchronized Map<String,String> catalog(Context c,String language){
        Map<String,String> values=catalogs.get(language);if(values!=null)return values;
        Map<String,String> loaded=new HashMap<>();
        if(c!=null)try(InputStream input=c.getAssets().open("i18n/"+language+".json")){
            ByteArrayOutputStream output=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int read;
            while((read=input.read(buffer))!=-1)output.write(buffer,0,read);
            JSONObject json=new JSONObject(output.toString("UTF-8"));Iterator<String> keys=json.keys();
            while(keys.hasNext()){String key=keys.next();loaded.put(key,json.getString(key));}
        }catch(Exception ignored){/* A missing locale falls back to the bundled English catalogue. */}
        values=Collections.unmodifiableMap(loaded);if(c!=null)catalogs.put(language,values);return values;
    }
    static String t(Context value,String source,Object... args){
        if(source==null)return null;Context c=context(value);String language=language(c);
        String translated=catalog(c,language).get(source);
        if(translated==null)translated=catalog(c,"en").get(source);
        if(translated==null)translated=source;
        return args.length==0?translated:String.format(locale(c),translated,args);
    }
    static String t(String source,Object... args){return t(null,source,args);}
    /** Known application status prefixes only; unknown technical detail is kept verbatim. */
    static String message(String source){return message(source,0);}
    private static String message(String source,int depth){
        if(source==null||depth>5)return source;
        Map<String,String> english=catalog(application,"en");
        if(english.containsKey(source))return t(source);
        if(source.indexOf('\n')>=0){String[] lines=source.split("\n",-1);StringBuilder result=new StringBuilder();for(int n=0;n<lines.length;n++){if(n>0)result.append('\n');result.append(message(lines[n],depth+1));}return result.toString();}
        String prefix="";
        for(String key:english.keySet())if(key.length()>prefix.length()&&key.trim().length()>=8&&key.length()<source.length()&&source.startsWith(key)&&(Character.isWhitespace(key.charAt(key.length()-1))||key.endsWith(":")))prefix=key;
        return prefix.isEmpty()?source:t(prefix)+message(source.substring(prefix.length()),depth+1);
    }
    static String[] labels(String[] values){String[] translated=new String[values.length];for(int n=0;n<values.length;n++)translated[n]=t(values[n]);return translated;}
    static String filterDescription(DecodedValueFilter filter){
        if(filter.operator.equals("any"))return t("toutes les valeurs");
        if(filter.operator.equals("between"))return numberText(filter.first)+t(" ≤ valeur ≤ ")+numberText(filter.second);
        int index=0;for(int n=0;n<DecodedValueFilter.OPERATORS.length;n++)if(DecodedValueFilter.OPERATORS[n].equals(filter.operator))index=n;
        return t("valeur ")+DecodedValueFilter.LABELS[index]+" "+numberText(filter.first);
    }
    static List<String> labels(List<String> values){List<String> translated=new ArrayList<>();for(String value:values)translated.add(t(value));return translated;}
    static char decimalSeparator(){return java.text.DecimalFormatSymbols.getInstance(locale()).getDecimalSeparator();}
    static String number(double value,int decimals){return numberText(DashboardLayout.format(value,decimals));}
    static String numberText(String value){
        if(value!=null&&value.matches("-?\\d+(?:[,.]\\d+)?"))return value.replace(',',decimalSeparator()).replace('.',decimalSeparator());
        return value;
    }
    static String widgetTitle(DashboardLayout.Item item){return item.title!=null&&item.title.equals(DashboardLayout.type(item.type).name)?t(item.title):item.title;}
    static synchronized String pageTitle(JSONArray pages,int index){
        String title=DashboardPages.title(pages,index),id=DashboardPages.id(pages,index);
        if(DashboardLayout.HOME_PAGE.equals(id)&&"Accueil".equals(title))return t(title);
        if(presetPageTitles==null){
            presetPageTitles=new HashMap<>();
            if(application!=null)try{
                JSONArray defaults=C4DashboardProfiles.load(application).pages;
                for(int n=0;n<defaults.length();n++)presetPageTitles.put(DashboardPages.id(defaults,n),DashboardPages.title(defaults,n));
            }catch(Exception ignored){/* Imported/custom names remain untouched. */}
        }
        return title.equals(presetPageTitles.get(id))?t(title):title;
    }
    static String widgetStateText(DashboardLayout.Item item,boolean on){
        String value=on?item.onText:item.offText;
        String initial=item.type.equals("alarm")?(on?"ALERTE":"Normal"):(on?"Actif":"Inactif");
        return initial.equals(value)?t(value):value;
    }
    static String panelDisplay(PortablePanels.Panel panel,String key){
        String value=panel.display(key);
        if(panel.isState(key))return panel.usesDefaultStateText(key)?t(value):value;
        return panel.isTextual(key)?value:numberText(value);
    }
    static void settings(Activity activity,LinearLayout parent,Runnable refresh){
        initialize(activity);String preference=preferences(activity).getString("language","auto");
        String[] codes={"auto","en","fr","de","es","it"};
        String[] names={t("Automatic (system language)"),"English","Français","Deutsch","Español","Italiano"};
        int selected=0;for(int n=0;n<codes.length;n++)if(codes[n].equals(preference))selected=n;
        final int current=selected;
        SettingsUi.action(activity,parent,t("Language")+" · "+names[selected],()->{
            AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(t("Language")).setSingleChoiceItems(names,current,(d,index)->{
                preferences(activity).edit().putString("language",codes[index]).apply();d.dismiss();refresh.run();
            }).setNegativeButton(t("Cancel"),null).create();dialog.show();UiNavigation.track(dialog);
        });
    }
    private I18n(){}
}
