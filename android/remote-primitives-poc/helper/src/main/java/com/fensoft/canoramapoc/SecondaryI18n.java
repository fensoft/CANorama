package com.fensoft.canoramapoc;
import android.app.*;
import android.content.*;
import android.os.Build;
import java.util.*;

/** Persisted app language, independent of demonstration/transport state. */
final class SecondaryI18n {
 private static Context app;
 static void init(Context c){app=c.getApplicationContext();}
 static String language(){List<String> tags=new ArrayList<>();android.content.res.Configuration config=android.content.res.Resources.getSystem().getConfiguration();if(Build.VERSION.SDK_INT>=24)for(int n=0;n<config.getLocales().size();n++)tags.add(config.getLocales().get(n).toLanguageTag());else tags.add(config.locale.toLanguageTag());return SecondaryStrings.language(app==null?"auto":app.getSharedPreferences("secondary_i18n",0).getString("language","auto"),tags.toArray(new String[0]));}
 static String t(String source){return SecondaryStrings.t(language(),source);}
 static String status(String source){if(SecondaryStrings.sources().contains(source))return t(source);for(String prefix:new String[]{"Connexion à ","Démarrage émetteur TCP ","EMETTEUR TCP :","Liaison : "})if(source.startsWith(prefix)){String tail=source.substring(prefix.length());String suffix=" (données simulées)";if(tail.endsWith(suffix))return t(prefix)+tail.substring(0,tail.length()-suffix.length())+t(suffix);return t(prefix)+tail;}return source;}
 static String event(String source){for(String prefix:new String[]{"Dessin","Barre"})if(source.startsWith(prefix+" : ")){String id=source.substring(prefix.length()+3);String label=id.equals("pause")?t("Pause"):id.equals("reset")?t("Reset"):id;return t(prefix)+" : "+label;}return t(source);}
 static void choose(Activity a,Runnable changed){init(a);String[] codes={"auto","en","fr","de","es","it"};String[] labels={t("Automatic (system)"),"English","Français","Deutsch","Español","Italiano"};String selected=app.getSharedPreferences("secondary_i18n",0).getString("language","auto");new AlertDialog.Builder(a).setTitle(t("Language")).setSingleChoiceItems(labels,Arrays.asList(codes).indexOf(selected),(dialog,index)->{app.getSharedPreferences("secondary_i18n",0).edit().putString("language",codes[index]).apply();dialog.dismiss();changed.run();}).setNegativeButton(t("Cancel"),null).show();}
}
