package com.fensoft.c4;

import java.util.*;

/** Portable navigation contracts: a misplaced/removed route must fail, not disappear silently. */
public final class SettingsRoutesTest {
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    private static void equal(Object expected,Object actual,String why){check(Objects.equals(expected,actual),why+": expected "+expected+", got "+actual);}
    private static Set<String> ids(List<SettingsRoutes.Route> routes){Set<String> ids=new LinkedHashSet<>();for(SettingsRoutes.Route r:routes)check(ids.add(r.id),"duplicate route "+r.id);return ids;}
    public static void main(String[] args){
        equal("overview",SettingsRoutes.normalize(null),"first visit");
        equal("overview",SettingsRoutes.normalize("not-a-route"),"unknown preference");
        equal("backup_save",SettingsRoutes.normalize("backup"),"legacy backup opens save, not unrelated settings");
        for(String legacy:new String[]{"can","plugins","vehicle","favorites","associations","appearance","overlays","sources","sync","permissions","applications","voice"})equal(legacy,SettingsRoutes.normalize(legacy),"legacy page retained");
        String[][] groups={
            {"vehicle_group","vehicle","favorites"},
            {"display_group","appearance","dashboard","overlays"},
            {"commands_group","associations","voice","plugins"},
            {"connections_group","can","sync","sources","esp_info"},
            {"data_group","backup_save","backup_restore","exports"},
            {"system_group","updates","permissions","applications","diagnostics","about"},
            {"updates","android_updates","esp_firmware"},
            {"voice","voice_preferences"},
            {"sync","sync_status"}
        };
        for(String[] group:groups)for(int i=1;i<group.length;i++){
            equal(group[0],SettingsRoutes.parent(group[i]),"canonical back parent of "+group[i]);
            check(ids(SettingsRoutes.children(group[0])).contains(group[i]),"child reachable from "+group[0]);
        }
        equal("system_group",SettingsRoutes.family("esp_firmware"),"nested update highlights system");
        equal("connections_group",SettingsRoutes.family("esp_info"),"info belongs to connections");
        equal(null,SettingsRoutes.parent("overview"),"overview back exits shell");
        Set<String> rail=ids(SettingsRoutes.rail());equal(7,rail.size(),"seven fixed rail entries");
        Set<String> reached=new LinkedHashSet<>();ArrayDeque<String> pending=new ArrayDeque<>(rail);
        while(!pending.isEmpty()){String route=pending.remove();if(reached.add(route))for(SettingsRoutes.Route child:SettingsRoutes.children(route))pending.add(child.id);}
        equal(ids(SettingsRoutes.all()),reached,"every registered route reachable without aliases");
        for(SettingsRoutes.Route route:SettingsRoutes.all()){
            equal(route.id,SettingsRoutes.normalize(route.id),"canonical ID never aliases another page");
            Set<String> parents=new HashSet<>();String cursor=route.id;
            while(cursor!=null){check(parents.add(cursor),"cyclic parent "+route.id);cursor=SettingsRoutes.parent(cursor);}
        }
        check(ids(SettingsRoutes.search("vehicule",s->s)).contains("vehicle"),"accent-insensitive French title");
        check(ids(SettingsRoutes.search("MISE A JOUR",s->s)).contains("android_updates"),"case/accent insensitive tokens");
        equal(Collections.singleton("esp_firmware"),ids(SettingsRoutes.search("firmware ESP",s->s)),"multi-token query selects firmware, not unrelated ESP pages");
        check(ids(SettingsRoutes.search("restore",s->s)).contains("backup_restore"),"useful alias");
        check(ids(SettingsRoutes.search("BERECHTIGUNGEN",s->s.startsWith("Autorisations")?"Berechtigungen":s)).contains("permissions"),"caller-localized titles searched");
        check(ids(SettingsRoutes.search("coeur",s->s.startsWith("Autorisations")?"Cœur":s)).contains("permissions"),"French ligature folds like its expanded spelling");
        check(SettingsRoutes.search("   ",s->s).isEmpty(),"blank query does not replace current page");
        check(SettingsRoutes.search("unmatchable-zebra",s->s).isEmpty(),"unknown query");
        System.out.println("PASS settings routes: migration, reachability, parents, localized accent-insensitive search");
    }
}
