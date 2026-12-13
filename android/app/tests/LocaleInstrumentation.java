package com.fensoft.c4.localetest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.LinearLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Emulator-only integration coverage: actual assets, native views and data boundaries. */
public final class LocaleInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static Field field(Class<?> type,String name)throws Exception{Field value=type.getDeclaredField(name);value.setAccessible(true);return value;}
    private static Method method(Class<?> type,String name,Class<?>... parameters)throws Exception{Method value=type.getDeclaredMethod(name,parameters);value.setAccessible(true);return value;}
    private static void texts(View view,List<String> result){if(view instanceof TextView)result.add(((TextView)view).getText().toString());if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int n=0;n<group.getChildCount();n++)texts(group.getChildAt(n),result);}}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle output=new Bundle();SharedPreferences preferences=getTargetContext().getSharedPreferences("canorama_i18n",0);String previous=preferences.getString("language",null);Activity activity=null;
        try{
            Context context=getTargetContext();ClassLoader loader=context.getClassLoader();Class<?> i18n=loader.loadClass("com.fensoft.c4.I18n");
            Method translate=method(i18n,"t",Context.class,String.class,Object[].class);
            Class<?> layout=loader.loadClass("com.fensoft.c4.DashboardLayout");Object item=method(layout,"create",String.class).invoke(null,"speed");
            Field title=field(item.getClass(),"title");title.set(item,"Annuler");Method widgetTitle=method(i18n,"widgetTitle",item.getClass());
            Intent open=new Intent(Intent.ACTION_MAIN).setClassName(context,"com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);activity=startActivitySync(open);waitForIdleSync();
            final Activity current=activity;Field page=field(current.getClass(),"page");String oldPage=(String)page.get(current);
            Object state=field(current.getClass(),"settingsState").get(current);Field category=field(state.getClass(),"category");String oldCategory=(String)category.get(state);
            Method show=method(current.getClass(),"showScreen");Class<?> service=loader.loadClass("com.fensoft.c4.SimulationService");Field bridge=field(service,"canBridge");Object originalBridge=bridge.get(null);
            String[] languages={"en","fr","de","es","it"},cancel={"Cancel","Annuler","Abbrechen","Cancelar","Annulla"};
            for(int n=0;n<languages.length;n++){
                final String language=languages[n];preferences.edit().putString("language",language).commit();
                runOnMainSync(()->{try{page.set(current,"Réglages");category.set(state,"appearance");show.invoke(current);}catch(Exception e){throw new RuntimeException(e);}});waitForIdleSync();
                String actual=(String)translate.invoke(null,context,"Annuler",new Object[0]);check(cancel[n].equals(actual),language+" actual asset translation: "+actual);
                final LinearLayout pluginAction=new LinearLayout(current);final TextView pluginText=new TextView(current);runOnMainSync(()->pluginAction.addView(pluginText));Method pluginState=method(loader.loadClass("com.fensoft.c4.EspPluginsSettings"),"actionLabel",View.class,String.class);
                runOnMainSync(()->{try{pluginState.invoke(null,pluginAction,"Lancer");}catch(Exception e){throw new RuntimeException(e);}});check(translate.invoke(null,context,"Lancer",new Object[0]).equals(pluginText.getText().toString()),language+" plugin start state not translated");if("en".equals(language))check("Run".equals(pluginText.getText().toString()),"Plugin start must say Run, never Throw");
                runOnMainSync(()->{try{pluginState.invoke(null,pluginAction,"Arrêter");}catch(Exception e){throw new RuntimeException(e);}});check(translate.invoke(null,context,"Arrêter",new Object[0]).equals(pluginText.getText().toString()),language+" plugin stop state not translated");
                Class<?> reference=loader.loadClass("com.fensoft.c4.ReferenceDetails"),translator=loader.loadClass("com.fensoft.c4.ReferenceDetails$Translator");Object referenceTranslator=java.lang.reflect.Proxy.newProxyInstance(loader,new Class<?>[]{translator},(proxy,called,args)->translate.invoke(null,context,args[0],args[1]));
                String rawNotes="PSA-RE abc\nVéhicule Citroën C5 / v1\nArchitecture AEE2004\nBus LS.CONF\n0x4A8 : définitions concurrentes exclues\nLes transports ISO-TP restent bruts dans la DBC.";
                String localizedNotes=(String)method(reference,"format",String.class,translator).invoke(null,rawNotes,referenceTranslator);
                check(localizedNotes.contains((String)translate.invoke(null,context,"Véhicule %s",new Object[]{"Citroën C5 / v1"})),language+" cached reference vehicle label not localized");
                check(localizedNotes.contains((String)translate.invoke(null,context,"%s : définitions concurrentes exclues",new Object[]{"0x4A8"})),language+" dynamic reference warning not localized");
                check(localizedNotes.contains("Citroën C5 / v1")&&localizedNotes.contains("AEE2004")&&localizedNotes.contains("LS.CONF")&&rawNotes.startsWith("PSA-RE abc\nVéhicule"),language+" reference identifiers/source notes changed");
                String settings=(String)translate.invoke(null,context,"Réglages",new Object[0]);List<String> shown=new ArrayList<>();runOnMainSync(()->texts(current.getWindow().getDecorView(),shown));
                check(shown.contains(settings),language+" native settings heading missing: "+settings);
                String appearance=(String)translate.invoke(null,context,"Langue et apparence",new Object[0]);check(shown.contains(appearance),language+" native category not refreshed");
                Class<?> firmwareTexts=loader.loadClass("com.fensoft.c4.C5UpdateTexts");Method firmwareLabel=method(firmwareTexts,"get",Context.class,String.class);
                for(String key:(String[])field(firmwareTexts,"KEYS").get(null)){String label=(String)firmwareLabel.invoke(null,context,key);check(!label.matches("(?s).*\\b(?:C5|ESP|Windows)\\b.*"),language+" hardware implementation exposed in firmware label: "+key);}
                Class<?> gatewayTexts=loader.loadClass("com.fensoft.c4.CanLinkTexts");Method gatewayLabel=method(gatewayTexts,"get",Context.class,String.class);
                for(String key:new String[]{"firmware","c5_info","usb_none","usb_hint","usb_ambiguous","usb_detected","usb_handshake_missing","captures","capture_explanation","can_title"}){String label=(String)gatewayLabel.invoke(null,context,key);check(!label.matches("(?s).*\\b(?:C5|ESP|Windows)\\b.*"),language+" hardware implementation exposed in gateway label: "+key);}
                String vehicleName="Citroën C5";check(vehicleName.equals(method(i18n,"message",String.class).invoke(null,vehicleName)),language+" vehicle model must not be renamed");
                for(String gatewayRoute:new String[]{"can","esp_info","esp_firmware","plugins","exports","updates"}){
                    runOnMainSync(()->{try{category.set(state,gatewayRoute);show.invoke(current);}catch(Exception e){throw new RuntimeException(e);}});waitForIdleSync();List<String> gatewayShown=new ArrayList<>();runOnMainSync(()->texts(current.getWindow().getDecorView().findViewWithTag("settings-leaf-"+gatewayRoute),gatewayShown));
                    for(String text:gatewayShown)check(!text.matches("(?s).*\\b(?:C5|ESP|Windows)\\b.*"),language+" gateway page exposes implementation: "+gatewayRoute+" / "+text);
                }
                check("Annuler".equals(widgetTitle.invoke(null,item)),language+" custom user title was translated");
                Method stateText=method(i18n,"widgetStateText",item.getClass(),boolean.class);
                check(translate.invoke(null,context,"Actif",new Object[0]).equals(stateText.invoke(null,item,true)),language+" default LED state not translated");
                Field onText=field(item.getClass(),"onText");onText.set(item,"Annuler");check("Annuler".equals(stateText.invoke(null,item,true)),language+" custom LED state was translated");onText.set(item,"Actif");
                check(bridge.get(null)==originalBridge,language+" locale change restarted CAN bridge");
                runOnMainSync(()->{try{category.set(state,"associations");show.invoke(current);}catch(Exception e){throw new RuntimeException(e);}});waitForIdleSync();
                List<String> associationTexts=new ArrayList<>();runOnMainSync(()->texts(current.getWindow().getDecorView(),associationTexts));
                String heading=(String)translate.invoke(null,context,"Commandes et automatismes",new Object[0]);
                check(!associationTexts.contains("Commandes et automatismes")||heading.equals("Commandes et automatismes"),language+" untranslated association heading");
                check(associationTexts.contains((String)translate.invoke(null,context,"Association",new Object[0])),language+" association screen was not rendered");
                if(language.equals("en")){
                    check("Reconnecting: CAN Gateway handshake required: Handshake required".equals(method(i18n,"message",String.class).invoke(null,"Reconnexion : Handshake ESP requis : Handshake requis")),"Nested connection status is not fully English");
                    Class<?> pages=loader.loadClass("com.fensoft.c4.DashboardPages");
                    Method pageTitle=method(i18n,"pageTitle",org.json.JSONArray.class,int.class);
                    org.json.JSONArray defaults=new org.json.JSONArray().put(new org.json.JSONObject().put("id","vehicle-p01").put("title","Conduite"));
                    check("Driving".equals(pageTitle.invoke(null,defaults,0)),"English built-in page title");
                    defaults.getJSONObject(0).put("title","My dashboard");check("My dashboard".equals(pageTitle.invoke(null,defaults,0)),"renamed built-in page changed");
                    defaults.getJSONObject(0).put("id","custom").put("title","Conduite");check("Conduite".equals(pageTitle.invoke(null,defaults,0)),"custom page title translated");
                    Class<?> filter=loader.loadClass("com.fensoft.c4.DecodedValueFilter");
                    java.lang.reflect.Constructor<?> constructor=filter.getDeclaredConstructor(String.class,String.class,String.class);constructor.setAccessible(true);
                    Method description=method(i18n,"filterDescription",filter);
                    check("all values".equals(description.invoke(null,constructor.newInstance("any","",""))),"English all-values filter");
                    check("1.5 ≤ value ≤ 3".equals(description.invoke(null,constructor.newInstance("between","1.5","3"))),"English range filter and decimal point");
                    check("value = 1.5".equals(description.invoke(null,constructor.newInstance("eq","1.5",""))),"English comparison filter");
                }
                Class<?> picker=loader.loadClass("com.fensoft.c4.DbcSignalPicker");Method busKey=method(picker,"canonicalBus",android.widget.Spinner.class);
                final android.widget.Spinner[] buses={null};runOnMainSync(()->{buses[0]=new android.widget.Spinner(current);buses[0].setAdapter(new android.widget.ArrayAdapter<String>(current,android.R.layout.simple_spinner_item,new String[]{"Translated comfort","Translated CD"}));});
                for(int index=0;index<2;index++){final int selected=index;runOnMainSync(()->buses[0].setSelection(selected));check((index==0?"Confort":"Chargeur CD").equals(busKey.invoke(null,buses[0])),language+" translated bus label leaked into canonical source key");}
            }
            preferences.edit().putString("language","auto").commit();String automatic=(String)method(i18n,"language",Context.class).invoke(null,context);
            preferences.edit().putString("language","zz").commit();check(automatic.equals(method(i18n,"language",Context.class).invoke(null,context)),"unsupported preference must negotiate the same supported system language as Auto");
            if(previous==null)preferences.edit().remove("language").commit();else preferences.edit().putString("language",previous).commit();
            runOnMainSync(()->{try{page.set(current,oldPage);category.set(state,oldCategory);show.invoke(current);}catch(Exception e){throw new RuntimeException(e);}});
            output.putString("stream","PASS "+checks+" native locale UI, actual assets, custom data and CAN lifecycle checks\n");finish(Activity.RESULT_OK,output);
        }catch(Throwable failure){output.putString("stream","FAIL locale integration: "+failure+"\n");finish(Activity.RESULT_CANCELED,output);}
        finally{if(previous==null)preferences.edit().remove("language").commit();else preferences.edit().putString("language",previous).commit();}
    }
}
