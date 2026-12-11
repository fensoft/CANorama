package com.fensoft.c4.dashboardtest;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import org.json.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public final class DashboardUiInstrumentation extends Instrumentation {
    Activity activity;
    String editorLayout="";
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void main(Runnable r){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{r.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());waitForIdleSync();}
    Object field(Object o,String n){try{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(Exception e){throw new AssertionError(e);}}
    void page(String n){main(()->{try{Field f=activity.getClass().getDeclaredField("page");f.setAccessible(true);f.set(activity,n);Method m=activity.getClass().getDeclaredMethod("showScreen");m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new AssertionError(e);}});}
    AccessibilityNodeInfo find(AccessibilityNodeInfo root,String value){if(root==null)return null;if(value.equals(String.valueOf(root.getContentDescription()))||value.equalsIgnoreCase(String.valueOf(root.getText())))return root;for(int n=0;n<root.getChildCount();n++){AccessibilityNodeInfo r=find(root.getChild(n),value);if(r!=null)return r;}return null;}
    AccessibilityNodeInfo editable(AccessibilityNodeInfo root,String value){if(root==null)return null;if(root.isEditable()&&value.equals(String.valueOf(root.getContentDescription())))return root;for(int n=0;n<root.getChildCount();n++){AccessibilityNodeInfo r=editable(root.getChild(n),value);if(r!=null)return r;}return null;}
    AccessibilityNodeInfo prefix(AccessibilityNodeInfo root,String value){if(root==null)return null;if(String.valueOf(root.getText()).startsWith(value))return root;for(int n=0;n<root.getChildCount();n++){AccessibilityNodeInfo r=prefix(root.getChild(n),value);if(r!=null)return r;}return null;}
    AccessibilityNodeInfo description(AccessibilityNodeInfo root,String value){if(root==null)return null;if(value.equals(String.valueOf(root.getContentDescription())))return root;for(int n=0;n<root.getChildCount();n++){AccessibilityNodeInfo r=description(root.getChild(n),value);if(r!=null)return r;}return null;}
    AccessibilityNodeInfo node(String value){for(int n=0;n<20;n++){waitForIdleSync();AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow(),found=description(root,value);if(found==null)found=find(root,value);if(found!=null)return found;SystemClock.sleep(150);}return null;}
    void click(String value){AccessibilityNodeInfo n=node(value);check(n!=null,"Missing control: "+value);n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());SystemClock.sleep(90);waitForIdleSync();n=node(value);while(n!=null&&!n.isClickable())n=n.getParent();check(n!=null&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Cannot click "+value);SystemClock.sleep(220);waitForIdleSync();}
    void addWidget()throws Exception{click("Ajouter un élément");click("Ajouter un widget");if(description(getUiAutomation().getRootInActiveWindow(),"Catalogue de widgets")!=null)editorScreenshot("widget-catalogue");}
    void editorScreenshot(String name)throws Exception{SystemClock.sleep(250);waitForIdleSync();android.graphics.Bitmap bitmap=getUiAutomation().takeScreenshot();java.io.File dir=new java.io.File(getTargetContext().getExternalFilesDir(null),"dashboard-previews");dir.mkdirs();try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(dir,name+".png"))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    void widgetEditor()throws Exception{
        check(node("Aperçu du widget : Valeur numérique")!=null,"Widget editor has a live preview");
        check(node("EXEMPLE VISUEL")!=null,"Unconfigured widget preview shows explicit representative example");
        check(node("Onglet Signaux").isSelected(),"Editor starts on signal selection");click("Onglet Valeurs");
        check(node("Unité automatique (DBC)").isChecked(),"Unit defaults to automatic checkbox in the editor");
        editorScreenshot("editor-data");
        click("Onglet Apparence");click("Présentation");click("Arc");
        edit("Minimum de la jauge","-20");edit("Maximum de la jauge","180");click("Couleur : Rouge");check(node("Couleur : Rouge").isSelected(),"Color selected with visual swatch");
        editorScreenshot("editor-appearance");
        click("Onglet Valeurs");click("Précision");click("-1 · pas de 10");
        click("Onglet Signaux");edit("Titre du widget","Ma vitesse");check(node("Aperçu du widget : Ma vitesse")!=null,"Title edits update preview before saving");
        check(items(getTargetContext().getSharedPreferences("dashboard_layout",0),"widgets").length()==0,"Preview never saves an unfinished widget");
    }
    void overlayEditor()throws Exception{
        check(node("Aperçu de l’overlay : Radar de recul")!=null,"Overlay uses preview-first editor");
        click("Onglet Déclenchement");click("Déclencheur");click("Sur changement de valeur");edit("Durée sur changement (secondes)","5");click("Onglet Disposition");
        click("Position : Bas gauche");check(node("Position : Bas gauche").isSelected(),"Overlay anchor selected visually");
        AccessibilityNodeInfo slider=null;for(int n=0;n<6&&slider==null;n++){slider=find(getUiAutomation().getRootInActiveWindow(),"Taille de l’overlay");if(slider==null){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();java.util.List<AccessibilityNodeInfo> pending=new java.util.ArrayList<>();pending.add(root);for(int j=0;j<pending.size();j++){AccessibilityNodeInfo current=pending.get(j);if(current==null)continue;if(current.isScrollable()&&current.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))break;for(int k=0;k<current.getChildCount();k++)pending.add(current.getChild(k));}SystemClock.sleep(120);waitForIdleSync();}}
        check(slider!=null&&slider.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD),"Overlay scale uses a working slider");editorScreenshot("overlay-editor-display");
        click("Onglet Signaux");check(editable(getUiAutomation().getRootInActiveWindow(),"Titre de l’overlay")!=null,"Overlay title remains visible across tabs");
        check(items(getTargetContext().getSharedPreferences("dashboard_layout",0),"overlays").length()==0,"Overlay preview never persists a draft");
    }
    void editorOwnerDestroyed(SharedPreferences prefs)throws Exception{
        String before=prefs.getString("widgets","");click("Configurer Cadran à aiguille");edit("Titre du widget","Brouillon non enregistré");
        Field callbacks=Application.class.getDeclaredField("mActivityLifecycleCallbacks");callbacks.setAccessible(true);Object[] listeners=((java.util.List<?>)callbacks.get(activity.getApplication())).toArray();Object editor=null;
        for(Object listener:listeners)if(listener.getClass().getName().startsWith("com.fensoft.c4.DashboardWidgetEditor$")){editor=field(listener,"this$0");break;}
        check(editor!=null,"Editor tracks owning activity lifecycle");Dialog oldDialog=(Dialog)field(editor,"dialog");Handler oldHandler=(Handler)field(editor,"handler");
        AtomicReference<Activity> recreated=new AtomicReference<>();Application.ActivityLifecycleCallbacks capture=new Application.ActivityLifecycleCallbacks(){public void onActivityResumed(Activity a){recreated.set(a);}public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}};
        activity.getApplication().registerActivityLifecycleCallbacks(capture);main(()->activity.recreate());for(int n=0;n<50&&recreated.get()==null;n++)SystemClock.sleep(100);check(recreated.get()!=null,"Recreated with editor open");activity=recreated.get();activity.getApplication().unregisterActivityLifecycleCallbacks(capture);waitForIdleSync();
        check(!oldDialog.isShowing()&&!oldHandler.hasMessages(0),"Destroyed owner dismisses editor and stops preview callbacks");check(before.equals(prefs.getString("widgets","")),"Recreation discards draft without modifying saved widget");page("Trajet");
    }
    void compactEditor()throws Exception{
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},true);}catch(Exception e){throw new AssertionError(e);}});
        if(editorLayout.startsWith("overlay-")){page("Réglages");click("Overlay");click("Ajouter un overlay");click("Radar de recul");AccessibilityNodeInfo field=editable(getUiAutomation().getRootInActiveWindow(),"Titre de l’overlay");check(field!=null&&field.isVisibleToUser(),"Compact overlay data form visible");click("Onglet Apparence");check(node("Couleur : Rouge").isVisibleToUser(),"Compact overlay appearance usable");click("Onglet Déclenchement");check(node("Déclencheur").isVisibleToUser()&&node("Enregistrer").isVisibleToUser(),"Compact overlay trigger and fixed Save accessible");editorScreenshot("editor-"+editorLayout);click("Annuler");return;}
        page("Trajet");addWidget();click("Valeur numérique");
        AccessibilityNodeInfo input=editable(getUiAutomation().getRootInActiveWindow(),"Titre du widget");check(input!=null&&input.isVisibleToUser(),"Compact editor keeps form visible");check(node("Enregistrer").isVisibleToUser(),"Compact editor keeps Save visible");
        click("Onglet Apparence");check(node("Présentation").isVisibleToUser(),"Compact appearance tab usable");click("Onglet Disposition");node("Largeur (cases)").performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());SystemClock.sleep(120);check(node("Largeur (cases)").isVisibleToUser(),"Compact layout tab scrolls past presets to manual size");editorScreenshot("editor-"+editorLayout);click("Annuler");
    }
    View view(View root,String description){if(description.equals(String.valueOf(root.getContentDescription())))return root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int n=0;n<group.getChildCount();n++){View found=view(group.getChildAt(n),description);if(found!=null)return found;}}return null;}
    void pagePicker(SharedPreferences prefs)throws Exception{
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},false);}catch(Exception e){throw new AssertionError(e);}});
        prefs.edit().putString("widgets","[]").putString("pages","[{\"id\":\"home\",\"title\":\"Accueil\"},{\"id\":\"engine\",\"title\":\"Moteur\"},{\"id\":\"trip\",\"title\":\"Voyage\"},{\"id\":\"extra\",\"title\":\"Autres\"}]").putString("selected_page","home").commit();
        page("CAN logger");
        main(()->view(activity.getWindow().getDecorView(),"Trajet").performClick());
        check("Trajet".equals(field(activity,"page")),"Single click still opens dashboard immediately");
        SystemClock.sleep(ViewConfiguration.getDoubleTapTimeout()+80);
        main(()->{view(activity.getWindow().getDecorView(),"Trajet").performClick();view(activity.getWindow().getDecorView(),"Trajet").performClick();});
        check(node("Choisir une page")!=null,"Double click opens page picker");
        android.graphics.Rect[] bounds=new android.graphics.Rect[4];String[] names={"Accueil","Moteur","Voyage","Autres"};
        for(int n=0;n<4;n++){AccessibilityNodeInfo cell=node("Choisir la page "+names[n]);check(cell!=null,"Picker contains "+names[n]);bounds[n]=new android.graphics.Rect();cell.getBoundsInScreen(bounds[n]);if(n==0)check(cell.isSelected(),"Current page highlighted");}
        check(bounds[0].top==bounds[1].top&&bounds[1].top==bounds[2].top&&bounds[0].left<bounds[1].left&&bounds[1].left<bounds[2].left,"First row has three columns");
        check(bounds[3].top>=bounds[0].bottom&&bounds[3].left==bounds[0].left,"Fourth page starts next row");
        click("Choisir la page Moteur");check("engine".equals(prefs.getString("selected_page","")),"Picker switches and persists selected page");check(find(getUiAutomation().getRootInActiveWindow(),"Choisir une page")==null,"Selection closes picker");
        SystemClock.sleep(ViewConfiguration.getDoubleTapTimeout()+80);
        page("CAN logger");main(()->{view(activity.getWindow().getDecorView(),"Trajet").performClick();view(activity.getWindow().getDecorView(),"Trajet").performClick();});
        check(node("Choisir la page Moteur").isSelected(),"Double click also works from another screen");click("Fermer");check("engine".equals(prefs.getString("selected_page","")),"Closing does not change selection");
        main(()->view(activity.getWindow().getDecorView(),"Trajet").performLongClick());check((Boolean)field(activity,"layoutEditing"),"Car long press still enables layout mode");
    }
    void menuMode()throws Exception{
        View grid=(View)field(activity,"dashboardGrid");check(grid.getTop()==0,"Home grid must start at top without header");
        check(description(getUiAutomation().getRootInActiveWindow(),"Ajouter un élément")==null,"Plus hidden outside layout mode");
        AccessibilityNodeInfo menu=node("Barre de menu");check(menu!=null&&menu.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK),"Menu long press enables layout mode");SystemClock.sleep(250);waitForIdleSync();
        click("Ajouter un élément");click("Ajouter une icône");check(node("Ajouter un raccourci")!=null,"Icon branch opens shortcut chooser");click("Annuler");
        page("Réglages");click("Apparence");click("Mode Disposition");check(description(getUiAutomation().getRootInActiveWindow(),"Ajouter un élément")==null,"Settings can disable layout mode");click("Mode Disposition");check(node("Ajouter un élément")!=null,"Settings can enable layout mode");page("Trajet");
    }
    void lockedWidgets(SharedPreferences prefs)throws Exception{
        AccessibilityNodeInfo menu=node("Barre de menu");check(menu.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK),"Disable layout mode");SystemClock.sleep(250);waitForIdleSync();
        String before=prefs.getString("widgets","");ViewGroup grid=(ViewGroup)field(activity,"dashboardGrid");
        main(()->{View tile=grid.getChildAt(0);check(!tile.isClickable()&&!tile.isLongClickable(),"Read-only metric exposes no edit actions");tile.performClick();});
        check(editable(getUiAutomation().getRootInActiveWindow(),"Titre du widget")==null,"Tap cannot open configuration outside layout mode");check(before.equals(prefs.getString("widgets","")),"Read-only click leaves widget unchanged");
        JSONArray temporary=items(prefs,"widgets");temporary.put(new JSONObject("{\"id\":\"readonly-shortcut\",\"type\":\"logger\",\"x\":6,\"y\":4,\"w\":2,\"h\":1}"));prefs.edit().putString("widgets",temporary.toString()).commit();page("Trajet");
        click("Ouvrir Raccourci CAN logger");check("CAN logger".equals(field(activity,"page")),"Shortcut still launches its target outside layout mode");
        prefs.edit().putString("widgets",before).commit();page("Trajet");menu=node("Barre de menu");check(menu.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK),"Re-enable layout mode");SystemClock.sleep(250);waitForIdleSync();
        click("Configurer Ma vitesse");check(editable(getUiAutomation().getRootInActiveWindow(),"Titre du widget")!=null,"Configuration available again in layout mode");click("Annuler");
    }
    void edit(String name,String value){waitForIdleSync();AccessibilityNodeInfo n=editable(getUiAutomation().getRootInActiveWindow(),name);check(n!=null,"Missing editor: "+name);Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);check(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b),"Cannot edit "+name);waitForIdleSync();}
    JSONArray items(SharedPreferences p,String key)throws Exception{return new JSONArray(p.getString(key,"[]"));}
    Object call(Object o,String name,Class<?>[] types,Object... args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);}
    void migration()throws Exception{
        Context isolated=new ContextWrapper(getTargetContext()){@Override public SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences("dashboard_test_"+name,mode);}};
        String[] stores={"dashboard_layout","MainActivity","rt3_associations","rt3_association_names"};for(String name:stores)isolated.getSharedPreferences(name,0).edit().clear().commit();
        try{
            Object dbc=call(field(activity,"vehicleDbc"),"catalogue",new Class<?>[0]);String hash=(String)field(dbc,"fingerprint");List<?> signals=(List<?>)call(dbc,"signalDefinitions",new Class<?>[0]);Object signal=signals.get(0);String key="SIGNAL · "+hash+" · Confort · "+field(signal,"key");
            SharedPreferences legacy=isolated.getSharedPreferences("rt3_associations",0);legacy.edit().putString(key+" · one","@assoc1|SET Vitesse|any||").putString(key+" · two","@assoc1|SET Volume|eq|1|").commit();
            Class<?> config=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardConfig");Method migrate=config.getDeclaredMethod("migrateDisplays",Context.class);migrate.setAccessible(true);migrate.invoke(null,isolated);
            SharedPreferences p=isolated.getSharedPreferences("dashboard_layout",0);JSONArray widgets=items(p,"widgets");boolean source=false;for(int n=0;n<widgets.length();n++){JSONObject item=widgets.getJSONObject(n);if(item.getString("type").equals("speed"))source=item.getJSONObject("source").getString("signal").equals(field(signal,"key"));}
            check(source,"Display source transferred to owning speed widget");check(p.getStringSet("migrated_display_associations",Collections.emptySet()).contains(key+" · one"),"Unfiltered display association archived");check(!p.getStringSet("migrated_display_associations",Collections.emptySet()).contains(key+" · two"),"Filtered rule remains a global association");check(legacy.getAll().size()==2,"Original associations retained");String before=p.getString("widgets","");migrate.invoke(null,isolated);check(before.equals(p.getString("widgets","")),"Migration is idempotent");
        }finally{for(String name:stores)isolated.getSharedPreferences(name,0).edit().clear().commit();}
    }
    void overlayLifecycle(SharedPreferences p)throws Exception{
        check(android.provider.Settings.canDrawOverlays(activity),"Emulator requires overlay permission for window lifecycle test");
        Class<?> service=activity.getClassLoader().loadClass("com.fensoft.c4.SimulationService");Field running=service.getDeclaredField("running");running.setAccessible(true);Object manager=field(running.get(null),"dashboardOverlays");
        JSONObject overlay=new JSONObject("{\"id\":\"lifecycle-test\",\"type\":\"digital\",\"title\":\"Test overlay\",\"trigger\":\"always\",\"source\":{\"key\":\"tripDistance\"}}");p.edit().putString("overlays",new JSONArray().put(overlay).toString()).putLong("preview_until",0).commit();
        main(()->{try{call(manager,"update",new Class<?>[0]);}catch(Exception e){throw new AssertionError(e);}});Map<?,?> slots=(Map<?,?>)field(manager,"slots");View view=(View)field(slots.get("lifecycle-test"),"view");check(view!=null&&view.isAttachedToWindow(),"Actual Android overlay window attached");
        overlay.put("enabled",false);p.edit().putString("overlays",new JSONArray().put(overlay).toString()).commit();main(()->{try{call(manager,"update",new Class<?>[0]);}catch(Exception e){throw new AssertionError(e);}});check(!view.isAttachedToWindow(),"Disabling removes actual window");
        p.edit().putString("overlays","[]").commit();main(()->{try{call(manager,"update",new Class<?>[0]);}catch(Exception e){throw new AssertionError(e);}});check(((Map<?,?>)field(manager,"slots")).isEmpty(),"Deletion removes per-instance trigger state");
    }
    void renderCatalogue(SharedPreferences prefs)throws Exception{
        Class<?> layout=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardLayout");Field types=layout.getDeclaredField("TYPES");types.setAccessible(true);Object[] all=(Object[])types.get(null);Method create=layout.getDeclaredMethod("create",String.class);create.setAccessible(true);
        Class<?> config=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardConfig");Method json=config.getDeclaredMethod("json",activity.getClassLoader().loadClass("com.fensoft.c4.DashboardLayout$Item"));json.setAccessible(true);
        for(int start=0;start<all.length;start+=8){JSONArray batch=new JSONArray();for(int n=start;n<Math.min(start+8,all.length);n++){JSONObject item=(JSONObject)json.invoke(null,create.invoke(null,field(all[n],"id")));item.put("x",(n-start)%4*2).put("y",(n-start)/4*2).put("w",2).put("h",2);if(item.getJSONObject("source").optString("key").isEmpty())item.getJSONObject("source").put("key","tripDistance").put("factor",0).put("offset",42);batch.put(item);}
            prefs.edit().putString("widgets",batch.toString()).commit();page("Trajet");SystemClock.sleep(250);ViewGroup grid=(ViewGroup)field(activity,"dashboardGrid");check(grid.getChildCount()==batch.length(),"Every catalogue renderer attached");
            main(()->{android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(grid.getWidth(),grid.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);grid.draw(new android.graphics.Canvas(bitmap));bitmap.recycle();});
            android.graphics.Bitmap screenshot=getUiAutomation().takeScreenshot();java.io.File directory=new java.io.File(getTargetContext().getExternalFilesDir(null),"dashboard-previews");directory.mkdirs();try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(directory,"catalogue-"+start+".png"))){screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}screenshot.recycle();
        }
    }
    void dragWidgetTo(int column,int row,boolean cancel)throws Exception{
        SystemClock.sleep(350);ViewGroup grid=(ViewGroup)field(activity,"dashboardGrid");int[] location=new int[2],origin=new int[2];float[] start=new float[2];
        main(()->{grid.getLocationOnScreen(location);View tile=null;for(int n=0;n<grid.getChildCount();n++)if("Configurer Ma vitesse".equals(grid.getChildAt(n).getContentDescription()))tile=grid.getChildAt(n);check(tile!=null,"Draggable widget");tile.getLocationOnScreen(origin);start[0]=origin[0]+tile.getWidth()/2f;start[1]=origin[1]+tile.getHeight()/2f;});
        float x=location[0]+(column+.5f)*grid.getWidth()/8f,y=location[1]+(row+.5f)*grid.getHeight()/5f;long down=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,start[0],start[1],0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);check(getUiAutomation().injectInputEvent(e,true),"Inject touchscreen down");e.recycle();SystemClock.sleep(40);
        for(int n=1;n<=10;n++){e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_MOVE,start[0]+(x-start[0])*n/10,start[1]+(y-start[1])*n/10,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);check(getUiAutomation().injectInputEvent(e,true),"Inject direct drag");e.recycle();SystemClock.sleep(20);}
        e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x,y,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);check(getUiAutomation().injectInputEvent(e,true),"Finish direct drag");e.recycle();SystemClock.sleep(350);waitForIdleSync();
    }
    void pageSwipe(boolean left)throws Exception{
        View grid=(View)field(activity,"dashboardGrid");int[] origin=new int[2];main(()->grid.getLocationOnScreen(origin));
        float y=origin[1]+grid.getHeight()*.25f,from=origin[0]+grid.getWidth()*(left?.8f:.2f),to=origin[0]+grid.getWidth()*(left?.2f:.8f);long down=SystemClock.uptimeMillis();
        for(int n=0;n<=12;n++){MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),n==0?MotionEvent.ACTION_DOWN:n==12?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,from+(to-from)*n/12,y,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);check(getUiAutomation().injectInputEvent(e,true),"Swipe dashboard page");e.recycle();SystemClock.sleep(20);}SystemClock.sleep(250);waitForIdleSync();
    }
    void multiPages(SharedPreferences p)throws Exception{
        p.edit().putString("pages","[{\"id\":\"home\",\"title\":\"Accueil\"}]").putString("selected_page","home").putString("widgets","[{\"id\":\"full-home\",\"type\":\"digital\",\"title\":\"Principal\",\"x\":0,\"y\":0,\"w\":8,\"h\":5}]").commit();page("Trajet");
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},true);}catch(Exception e){throw new AssertionError(e);}});
        String overlays=p.getString("overlays","[]");click("Ajouter un élément");click("Ajouter une page");edit("Nom de la page","Moteur");click("Enregistrer");
        JSONArray pages=new JSONArray(p.getString("pages","[]"));check(pages.length()==2,"Page added through plus menu");String engine=pages.getJSONObject(1).getString("id");check(engine.equals(p.getString("selected_page","")),"New page selected");check(((ViewGroup)field(activity,"dashboardGrid")).getChildCount()==0,"New page has its own empty grid");
        addWidget();click("Valeur numérique");edit("Titre du widget","Pression");click("Enregistrer");check(items(p,"widgets").length()==2,"Full first page never blocks adding to second");check(items(p,"widgets").getJSONObject(1).getString("page").equals(engine),"Widget belongs to selected page");
        click("Configurer Pression");click("Onglet Disposition");click("Page du widget");click("Accueil");click("Enregistrer");check(items(p,"widgets").getJSONObject(1).getString("page").equals(engine),"Occupied destination page rejects move");click("Annuler");
        click("Gérer les pages");click("Renommer cette page");edit("Nom de la page","Instruments");click("Enregistrer");check(new JSONArray(p.getString("pages","[]")).getJSONObject(1).getString("id").equals(engine),"Rename preserves stable page identity");
        click("Gérer les pages");click("Déplacer à gauche");check(new JSONArray(p.getString("pages","[]")).getJSONObject(0).getString("id").equals(engine),"Page reordered without remapping widgets");
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},false);}catch(Exception e){throw new AssertionError(e);}});
        check(description(getUiAutomation().getRootInActiveWindow(),"Gérer les pages")==null,"No page management outside edit mode");check(description(getUiAutomation().getRootInActiveWindow(),"Ajouter un élément")==null,"No plus outside edit mode");
        ViewGroup liveGrid=(ViewGroup)field(activity,"dashboardGrid");View retained=liveGrid.getChildAt(0);Object sampledBefore=field(retained,"values");
        pageSwipe(true);check(p.getString("selected_page","").equals("home"),"Horizontal swipe selects next page across a widget");check(((ViewGroup)field(activity,"dashboardGrid")).getChildCount()==1,"Only selected page rendered");main(()->{try{call(liveGrid,"update",new Class<?>[0]);}catch(Exception e){throw new AssertionError(e);}});check(field(retained,"values")!=sampledBefore,"Hidden instruments continue sampling live values");pageSwipe(false);check(liveGrid.getChildAt(0)==retained,"Switching pages preserves tile history/minmax state");check(p.getString("selected_page","").equals(engine),"Reverse swipe selects previous page");
        click("Page Accueil");check(p.getString("selected_page","").equals("home"),"Direct page tab works outside edit mode");page("Réglages");page("Trajet");check(p.getString("selected_page","").equals("home"),"Selected page survives leaving dashboard");
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},true);}catch(Exception e){throw new AssertionError(e);}});
        click("Configurer Principal");click("Supprimer");click("Confirmer la suppression");click("Page Instruments");click("Configurer Pression");click("Onglet Disposition");click("Page du widget");click("Accueil");click("Enregistrer");check(items(p,"widgets").getJSONObject(0).getString("page").equals("home"),"Editor moves widget to free destination");check(p.getString("selected_page","").equals("home"),"Editor follows moved widget");
        editorScreenshot("dashboard-pages");click("Gérer les pages");click("Supprimer cette page");click("Annuler");check(items(p,"widgets").length()==1,"Cancelling page deletion preserves widgets");click("Gérer les pages");click("Supprimer cette page");click("Supprimer");check(new JSONArray(p.getString("pages","[]")).length()==1&&items(p,"widgets").length()==0,"Confirmed delete removes only that page and its widgets");check(overlays.equals(p.getString("overlays","[]")),"Page operations never touch global overlays");
        String remaining=p.getString("pages","");click("Gérer les pages");click("Supprimer cette page");check(remaining.equals(p.getString("pages","")),"Final page cannot be deleted");
        Class<?> layout=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardLayout");Field maximum=layout.getDeclaredField("MAX_WIDGETS");maximum.setAccessible(true);int capacity=maximum.getInt(null);
        JSONArray catalog=new JSONArray(),full=new JSONArray();
        for(int n=0;full.length()<capacity;n++){
            String id="capacity-"+n;catalog.put(new JSONObject().put("id",id).put("title","Page "+n));
            for(int cell=0;cell<40&&full.length()<capacity;cell++)full.put(new JSONObject().put("id",id+"-"+cell).put("type","digital").put("page",id).put("x",cell%8).put("y",cell/8).put("w",1).put("h",1));
        }
        catalog.put(new JSONObject().put("id","recovered").put("title","Récupération"));p.edit().putString("pages",catalog.toString()).putString("selected_page","recovered").putString("widgets",full.toString()).commit();page("Trajet");
        check(((ViewGroup)field(activity,"dashboardGrid")).getChildCount()==0,"Recovered page can be empty at total widget capacity");addWidget();check(description(getUiAutomation().getRootInActiveWindow(),"Catalogue de widgets")==null,"Creation stops at backup capacity even on recovered empty pages");check(items(p,"widgets").length()==capacity,"Capacity guard preserves every existing widget");
    }
    void c4Panels(SharedPreferences prefs)throws Exception{
        main(()->{try{call(activity,"setLayoutEditing",new Class<?>[]{boolean.class},true);}catch(Exception e){throw new AssertionError(e);}});page("Trajet");addWidget();click("Voiture et ouvrants");
        check(prefix(getUiAutomation().getRootInActiveWindow(),"Porte avant gauche :")!=null,"Composite sources are editable and preconfigured");click("Carrosserie");click("3 portes");click("Enregistrer");
        JSONObject saved=items(prefs,"widgets").getJSONObject(0);check(saved.getInt("doors")==3&&saved.getJSONObject("inputs").length()==7,"Three-door composite configuration persisted");check(saved.getJSONObject("inputs").getJSONObject("frontLeft").getString("signal").equals("544:FRONT_LEFT_DOOR_STATUS"),"Verified C4 source saved");
        click("Configurer Voiture et ouvrants");check(node("Carrosserie")!=null,"Composite configuration can reopen");click("Annuler");
        ClassLoader loader=activity.getClassLoader();Class<?> layout=loader.loadClass("com.fensoft.c4.DashboardLayout"),config=loader.loadClass("com.fensoft.c4.DashboardConfig"),values=loader.loadClass("com.fensoft.c4.DashboardValues"),tile=loader.loadClass("com.fensoft.c4.DashboardTile"),itemClass=loader.loadClass("com.fensoft.c4.DashboardLayout$Item");
        Method create=layout.getDeclaredMethod("create",String.class),json=config.getDeclaredMethod("json",itemClass),example=values.getDeclaredMethod("example",values,itemClass);create.setAccessible(true);json.setAccessible(true);example.setAccessible(true);Constructor<?> valuesCtor=values.getDeclaredConstructor(Context.class),tileCtor=tile.getDeclaredConstructor(Context.class,itemClass);valuesCtor.setAccessible(true);tileCtor.setAccessible(true);
        Class<?> backup=loader.loadClass("com.fensoft.c4.DashboardBackup");Method parse=backup.getDeclaredMethod("parse",String.class);parse.setAccessible(true);
        java.io.File directory=new java.io.File(getTargetContext().getExternalFilesDir(null),"c4-widget-previews");directory.mkdirs();int width=((View)field(activity,"dashboardGrid")).getWidth(),height=((View)field(activity,"dashboardGrid")).getHeight();
        for(String id:new String[]{"openings","exteriorLights","dualClimate","cruiseControl","tyres","maintenance","engineTemperatures","fuelRange","seatbelts","gearbox","ecuVoltage","acDiagnostics"}){
            Object item=create.invoke(null,id);JSONObject object=(JSONObject)json.invoke(null,item);parse.invoke(null,new JSONObject().put("format","CANorama.dashboard").put("version",1).put("columns",8).put("rows",5).put("widgets",new JSONArray().put(object)).put("overlays",new JSONArray()).toString());
            main(()->{try{Object live=valuesCtor.newInstance(activity),demo=example.invoke(null,live,item);View instrument=(View)tileCtor.newInstance(activity,item);int w=width*((Number)field(item,"w")).intValue()/8,h=height*((Number)field(item,"h")).intValue()/5;instrument.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));instrument.layout(0,0,w,h);call(instrument,"update",new Class<?>[]{values},demo);
                check((Boolean)call(call(demo,"panel",new Class<?>[]{itemClass},item),"available",new Class<?>[0]),"Every new panel has representative examples");android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);instrument.draw(new android.graphics.Canvas(image));try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(directory,id+".png"))){image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}image.recycle();
                for(Object source:((Map<?,?>)field(item,"inputs")).values()){Field hash=source.getClass().getDeclaredField("dbc");hash.setAccessible(true);hash.set(source,"0000000000000000000000000000000000000000000000000000000000000000");}call(instrument,"update",new Class<?>[]{values},live);check(!(Boolean)call(call(live,"panel",new Class<?>[]{itemClass},item),"available",new Class<?>[0]),"Foreign DBC never supplies composite values");check(((Map<?,?>)field(field(instrument,"vehicle"),"history")).isEmpty(),"Demo histories cannot leak into unknown live panel");
            }catch(Exception e){throw new AssertionError(e);}});
        }
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);editorLayout=b==null?"":b.getString("editor_layout","");start();}
    @Override public void onStart(){Bundle result=new Bundle();SharedPreferences p=getTargetContext().getSharedPreferences("dashboard_layout",0);Map<String,?> previous=new HashMap<>(p.getAll());int outcome=Activity.RESULT_CANCELED;
        try{
            activity=startActivitySync(new Intent().setClassName("com.fensoft.c4","com.fensoft.c4.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();Object catalogue=null;for(int n=0;n<50&&catalogue==null;n++){catalogue=call(field(activity,"vehicleDbc"),"catalogue",new Class<?>[0]);if(catalogue==null)SystemClock.sleep(100);}check(catalogue!=null,"DBC loaded");
            p.edit().putString("pages","[{\"id\":\"home\",\"title\":\"Accueil\"}]").putString("selected_page","home").putString("widgets","[]").putString("overlays","[]").putString("migrated_dbc",(String)field(catalogue,"fingerprint")).commit();page("Trajet");
            if(editorLayout.equals("c4")){c4Panels(p);result.putString("stream","PASS editor responsive c4 panels\n");outcome=Activity.RESULT_OK;return;}
            if(editorLayout.equals("catalogue")){renderCatalogue(p);result.putString("stream","PASS editor responsive catalogue\n");outcome=Activity.RESULT_OK;return;}
            if(editorLayout.equals("page-picker")){pagePicker(p);result.putString("stream","PASS editor responsive page-picker\n");outcome=Activity.RESULT_OK;return;}
            if(editorLayout.equals("pages")){multiPages(p);result.putString("stream","PASS editor responsive pages\n");outcome=Activity.RESULT_OK;return;}
            if(!editorLayout.isEmpty()){compactEditor();result.putString("stream","PASS editor responsive "+editorLayout+"\n");outcome=Activity.RESULT_OK;return;}
            menuMode();addWidget();click("Valeur numérique");widgetEditor();
            click("Source de la valeur : Aucune source");node("Favoris");click("Filtrer les signaux");click("Tous");
            List<?> definitions=(List<?>)call(catalogue,"signalDefinitions",new Class<?>[0]);Object signal=definitions.get(0);for(Object candidate:definitions)if(!String.valueOf(field(candidate,"unit")).isEmpty()){signal=candidate;break;}String idLabel=(String)call(signal,"idLabel",new Class<?>[0]);edit("Rechercher un signal DBC",idLabel+" "+field(signal,"message")+" "+field(signal,"name"));String rowPrefix=idLabel+" · "+field(signal,"message")+" > "+field(signal,"name");
            AccessibilityNodeInfo selected=prefix(getUiAutomation().getRootInActiveWindow(),rowPrefix);check(selected!=null,"DBC source row");while(selected!=null&&!selected.isClickable())selected=selected.getParent();check(selected!=null&&selected.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Select DBC signal");SystemClock.sleep(200);click("Utiliser ce signal");node("Aperçu du widget : Ma vitesse");click("Onglet Valeurs");node("Auto (DBC)");click("Conversion du signal");edit("Facteur du signal","2");edit("Décalage du signal","3");edit("Minimum du signal / capteur","10");edit("Maximum du signal / capteur","0");click("Enregistrer");check(items(p,"widgets").length()==0,"Invalid inline source range prevents widget save");edit("Minimum du signal / capteur","0");edit("Maximum du signal / capteur","200");click("Précision");click("-1 · pas de 10");click("Enregistrer");
            check(items(p,"widgets").length()==1,"One widget saved");check(items(p,"widgets").getJSONObject(0).getInt("decimals")==-1,"Negative precision saved from the widget editor");check(items(p,"widgets").getJSONObject(0).getInt("w")==2,"Default two-column footprint");
            JSONObject storedSource=items(p,"widgets").getJSONObject(0).getJSONObject("source");check(storedSource.getString("key").equals("dbc")&&storedSource.getDouble("factor")==2&&storedSource.getDouble("offset")==3,"DBC source and conversion saved in widget");
            check(items(p,"widgets").getJSONObject(0).getString("unit").equals("auto"),"Automatic unit mode persists with DBC source");
            Class<?> liveValues=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardValues");Constructor<?> constructor=liveValues.getDeclaredConstructor(Context.class);constructor.setAccessible(true);Object snapshot=constructor.newInstance(activity),widget=((List<?>)field(field(activity,"dashboardGrid"),"items")).get(0);check(call(snapshot,"unit",new Class<?>[]{widget.getClass()},widget).equals(field(signal,"unit")),"Rendered unit comes from actual selected DBC signal metadata");
            Map.class.getMethod("put",Object.class,Object.class).invoke(field(snapshot,"state"),"volume",12.34);Class<?> layout=activity.getClassLoader().loadClass("com.fensoft.c4.DashboardLayout");Method create=layout.getDeclaredMethod("create",String.class);create.setAccessible(true);Object volume=create.invoke(null,"volume");check(((Number)call(snapshot,"displayValue",new Class<?>[]{volume.getClass()},volume)).doubleValue()==12.34,"Display precision retains fractional volume");check(((Number)call(snapshot,"read",new Class<?>[]{volume.getClass()},volume)).doubleValue()==12,"Volume trigger rounding remains unchanged");
            lockedWidgets(p);
            addWidget();click("Cadran à aiguille");click("Enregistrer");
            Object runtime=((Map<?,?>)field(field(activity,"dashboardGrid"),"tiles")).get(items(p,"widgets").getJSONObject(1).getString("id"));check(field(field(runtime,"values"),"example")==null&&Double.isNaN(((Number)field(runtime,"value")).doubleValue()),"Saved unbound widgets never use demonstration telemetry");
            check(items(p,"widgets").getJSONObject(1).getInt("x")==2,"Next tile placed without overlap");
            click("Configurer Ma vitesse");click("Onglet Disposition");editorScreenshot("editor-layout");click("Largeur (cases)");click("3");click("Enregistrer");check(items(p,"widgets").getJSONObject(0).getInt("w")==2,"Overlapping resize rejected without changing saved widget");
            click("Largeur (cases)");click("1");click("Hauteur (cases)");click("1");click("Enregistrer");check(items(p,"widgets").getJSONObject(0).getInt("w")==1&&items(p,"widgets").getJSONObject(0).getInt("h")==1,"Widget resized through editor");
                        dragWidgetTo(0,4,false);check(items(p,"widgets").getJSONObject(0).getInt("x")==0&&items(p,"widgets").getJSONObject(0).getInt("y")==4,"Direct drag without holding persists snapped grid position");
            dragWidgetTo(2,0,false);check(items(p,"widgets").getJSONObject(0).getInt("x")==0&&items(p,"widgets").getJSONObject(0).getInt("y")==4,"Occupied drop preserves original position");
            dragWidgetTo(5,3,true);check(items(p,"widgets").getJSONObject(0).getInt("x")==0&&items(p,"widgets").getJSONObject(0).getInt("y")==4,"Cancelled drag preserves original position");
            check(editable(getUiAutomation().getRootInActiveWindow(),"Titre du widget")==null,"Dragging never opens configuration");
            click("Configurer Ma vitesse");edit("Titre du widget","Vitesse perso");click("Enregistrer");check(items(p,"widgets").getJSONObject(0).getString("title").equals("Vitesse perso"),"Edited independently");
            click("Configurer Vitesse perso");edit("Titre du widget","NE PAS GARDER");click("Annuler");check(items(p,"widgets").getJSONObject(0).getString("title").equals("Vitesse perso"),"Cancel leaves configuration intact");
            AtomicReference<Activity> recreated=new AtomicReference<>();Application.ActivityLifecycleCallbacks callbacks=new Application.ActivityLifecycleCallbacks(){public void onActivityResumed(Activity a){recreated.set(a);}public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityPaused(Activity a){}public void onActivityStopped(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}public void onActivityDestroyed(Activity a){}};
            activity.getApplication().registerActivityLifecycleCallbacks(callbacks);main(()->activity.recreate());for(int n=0;n<50&&recreated.get()==null;n++)SystemClock.sleep(100);check(recreated.get()!=null,"Recreation");activity=recreated.get();activity.getApplication().unregisterActivityLifecycleCallbacks(callbacks);page("Trajet");check(node("Configurer Vitesse perso")!=null,"Restored widget");check(node("Ajouter un élément")!=null,"Layout mode survives recreation");
            page("Réglages");click("Overlay");click("Ajouter un overlay");check(node("Catalogue d’overlays")!=null,"Visual overlay catalogue");edit("Rechercher un modèle","luminosite");check(node("Luminosité")!=null,"Accent-insensitive model search");edit("Rechercher un modèle","");editorScreenshot("overlay-catalogue");click("Radar de recul");overlayEditor();click("Enregistrer");check(items(p,"overlays").length()==1,"Radar saved");check(items(p,"overlays").getJSONObject(0).getInt("seconds")==5&&items(p,"overlays").getJSONObject(0).getString("position").equals("bottom_left")&&items(p,"overlays").getJSONObject(0).getInt("size")>100,"Overlay display configuration persisted");
            click("Ajouter un overlay");click("Volume");click("Enregistrer");check(items(p,"overlays").length()==2,"Independent volume overlay");editorScreenshot("overlay-list");
            String savedOverlays=p.getString("overlays","");click("Configurer l’overlay Volume");edit("Titre de l’overlay","Brouillon à annuler");click("Onglet Apparence");click("Couleur : Rouge");click("Annuler");check(savedOverlays.equals(p.getString("overlays","")),"Cancelling overlay changes preserves all saved fields");
            click("Configurer l’overlay Volume");click("Supprimer");click("Confirmer la suppression");check(items(p,"overlays").length()==1,"Overlay deleted");
            page("Trajet");click("Configurer Vitesse perso");click("Supprimer");click("Confirmer la suppression");check(items(p,"widgets").length()==1,"Widget deleted");
            editorOwnerDestroyed(p);migration();overlayLifecycle(p);renderCatalogue(p);multiPages(p);pagePicker(p);
            result.putString("stream","PASS dashboard add, configure, cancel, placement, recreation, overlays and deletion; migration, actual overlay windows and all catalogue renderers\n");outcome=Activity.RESULT_OK;
        }catch(Throwable e){try{editorScreenshot("editor-failure");}catch(Exception ignored){}result.putString("stream","FAIL "+e+"\n");outcome=Activity.RESULT_CANCELED;}
        finally{SharedPreferences.Editor e=p.edit().clear();for(Map.Entry<String,?> saved:previous.entrySet()){Object v=saved.getValue();String k=saved.getKey();if(v instanceof String)e.putString(k,(String)v);else if(v instanceof Integer)e.putInt(k,(Integer)v);else if(v instanceof Long)e.putLong(k,(Long)v);else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);else if(v instanceof Float)e.putFloat(k,(Float)v);else if(v instanceof Set){Set<String> strings=new HashSet<>();for(Object value:(Set<?>)v)strings.add((String)value);e.putStringSet(k,strings);}}check(e.commit(),"Restore original dashboard before finishing test");if(activity!=null)page("Trajet");finish(outcome,result);}
    }
}
