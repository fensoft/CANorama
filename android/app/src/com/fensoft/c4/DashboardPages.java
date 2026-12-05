package com.fensoft.c4;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Stable page identities: renaming/reordering never changes a widget's destination. */
final class DashboardPages {
    // Creation stays capped at 16; recovery needs room for each existing widget's orphaned page.
    static final int MAX_STORED_PAGES=DashboardLayout.MAX_PAGES+DashboardLayout.MAX_WIDGETS;
    static JSONObject page(String id,String title){try{return new JSONObject().put("id",id).put("title",title);}catch(JSONException e){throw new IllegalArgumentException(e);}}
    static JSONArray defaults(){return new JSONArray().put(page(DashboardLayout.HOME_PAGE,"Accueil"));}
    static JSONArray load(Context c){DashboardConfig.initialize(c);try{JSONArray a=new JSONArray(DashboardConfig.prefs(c).getString("pages",defaults().toString()));return a.length()>0?a:defaults();}catch(JSONException e){return defaults();}}
    static String id(JSONArray pages,int index){return pages.optJSONObject(index).optString("id");}
    static String title(JSONArray pages,int index){return pages.optJSONObject(index).optString("title");}
    static int index(JSONArray pages,String id){for(int n=0;n<pages.length();n++)if(id(pages,n).equals(id))return n;return -1;}
    static String selected(Context c,JSONArray pages){String id=DashboardConfig.prefs(c).getString("selected_page",id(pages,0));return index(pages,id)>=0?id:id(pages,0);}
    /** Repair local metadata, not imported files. Keep every widget's identity and coordinates. */
    static void recoverLocal(SharedPreferences preferences){
        if(!preferences.contains(DashboardConfig.WIDGETS))return;
        try{
            JSONArray pages=new JSONArray(preferences.getString("pages",defaults().toString()));validate(pages);String original=pages.toString();
            JSONArray widgets=new JSONArray(preferences.getString(DashboardConfig.WIDGETS,"[]"));
            for(int n=0;n<widgets.length();n++){
                JSONObject widget=widgets.getJSONObject(n);String page=widget.has("page")?widget.getString("page"):DashboardLayout.HOME_PAGE;
                if(index(pages,page)<0)pages.put(page(page,page.equals(DashboardLayout.HOME_PAGE)?"Accueil":"Page récupérée "+(pages.length()+1)));
            }
            validate(pages);String selected=preferences.getString("selected_page",id(pages,0));if(index(pages,selected)<0)selected=id(pages,0);
            boolean changed=!pages.toString().equals(original),selectionChanged=!selected.equals(preferences.getString("selected_page",""));
            if(changed||selectionChanged){SharedPreferences.Editor editor=preferences.edit();if(changed)editor.putString("pages",pages.toString());if(selectionChanged)editor.putString("selected_page",selected);editor.apply();}
        }catch(JSONException|IllegalArgumentException e){android.util.Log.w("Dashboard","Métadonnées des pages non récupérables",e);}
    }
    static void validate(JSONArray pages)throws JSONException{
        if(pages==null||pages.length()<1||pages.length()>MAX_STORED_PAGES)throw new IllegalArgumentException("Nombre de pages invalide");
        Set<String> ids=new HashSet<>();for(int n=0;n<pages.length();n++){JSONObject p=pages.getJSONObject(n);Object id=p.get("id"),title=p.get("title");if(!(id instanceof String)||((String)id).isEmpty()||((String)id).length()>128||!ids.add((String)id)||!(title instanceof String)||((String)title).trim().isEmpty()||((String)title).length()>60)throw new IllegalArgumentException("Page invalide ou identifiant en double");}
    }
    private DashboardPages(){}
}
