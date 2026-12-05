package com.fensoft.c4;
import java.util.*;

public final class DashboardLayoutTest {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        List<DashboardLayout.Item> items=new ArrayList<>();
        DashboardLayout.Item first=DashboardLayout.create("dial");first.x=0;first.y=0;first.w=2;first.h=2;items.add(first);
        DashboardLayout.Item second=DashboardLayout.create("digital");second.w=2;second.h=2;
        check(DashboardLayout.place(items,second),"Place next independent widget");
        check(second.x==2&&second.y==0,"First free location skips occupied cells");items.add(second);
        check(!DashboardLayout.fits(items,second.id,1,1,2,2),"Reject overlap when editing");
        check(DashboardLayout.fits(items,first.id,0,0,2,2),"Ignore own current footprint");
        check(!DashboardLayout.fits(items,"",7,4,2,1),"Reject right edge overflow");
        check(!DashboardLayout.fits(items,"",0,4,1,2),"Reject bottom edge overflow");
        check(!DashboardLayout.fits(items,"",0,0,0,1),"Reject zero width");
        DashboardLayout.Item full=DashboardLayout.create("digital");full.x=0;full.y=0;full.w=8;full.h=5;
        check(!DashboardLayout.place(Collections.singletonList(full),second),"Full grid does not add widget");
        check(second.x==2&&second.y==0,"Failed placement preserves previous position");
        DashboardLayout.Item anotherPage=DashboardLayout.create("dial");anotherPage.page="engine";
        check(DashboardLayout.place(Collections.singletonList(full),anotherPage),"New page has its own free grid");
        check(anotherPage.x==0&&anotherPage.y==0,"First cell on a second page");
        check(anotherPage.copy().page.equals("engine"),"Draft preserves page identity");
        check(!DashboardLayout.fits(Collections.singletonList(full),anotherPage.id,"home",0,0,2,2),"Moving onto an occupied destination is rejected");
        check(DashboardLayout.fits(Collections.singletonList(full),anotherPage.id,"engine",0,0,2,2),"Other pages never collide");
        DashboardLayout.Source source=new DashboardLayout.Source("dbc");source.dbc="abc";source.bus="Confort";source.signal="42:Speed";source.factor=2;source.offset=-5;
        Map<String,String> values=new HashMap<>();values.put("Confort;42:Speed","10.5");
        check(source.read(Collections.emptyMap(),values,"abc")==16,"Apply source scale and offset");
        check(Double.isNaN(source.read(Collections.emptyMap(),values,"other")),"Never reuse a different DBC");
        values.clear();check(Double.isNaN(source.read(Collections.emptyMap(),values,"abc")),"Unknown stays unknown, not zero");
        values.put("Confort;42:Speed","Infinity");check(Double.isNaN(source.read(Collections.emptyMap(),values,"abc")),"Reject non-finite values");
        source.bounded=true;source.min=0;source.max=100;source.guardSignal="42:Valid";source.guardValue=0;values.put("Confort;42:Speed","10");
        check(Double.isNaN(source.read(Collections.emptyMap(),values,"abc")),"A guarded measure waits for its validity signal");values.put("Confort;42:Valid","0");check(source.read(Collections.emptyMap(),values,"abc")==15,"A valid guarded measure is converted once");values.put("Confort;42:Valid","1");check(Double.isNaN(source.read(Collections.emptyMap(),values,"abc")),"Invalid flag hides a previously known measurement");values.put("Confort;42:Valid","0");values.put("Confort;42:Speed","101");check(Double.isNaN(source.read(Collections.emptyMap(),values,"abc")),"DBC sentinels outside declared bounds stay unavailable");
        DashboardLayout.Item speed=DashboardLayout.create("speed");speed.source=source.copy();DashboardLayout.Item otherSpeed=DashboardLayout.create("speed");otherSpeed.source=source.copy();otherSpeed.source.signal="99:Speed";
        check(speed.unit.equals("auto"),"New widgets default to automatic units");
        check(DashboardLayout.unit(speed,"abc","km/h").equals("km/h"),"Auto reads the bound DBC signal unit");
        check(DashboardLayout.unit(speed,"other","mph").isEmpty(),"Another DBC never supplies a misleading unit");
        check(DashboardLayout.unit(speed,"abc","").isEmpty(),"Unitless DBC signals stay unitless");
        speed.unit="mph";check(DashboardLayout.unit(speed,"abc","km/h").equals("mph"),"Manual unit overrides DBC metadata");
        speed.unit="";check(DashboardLayout.unit(speed,"abc","km/h").isEmpty(),"Explicit empty unit remains hidden");speed.unit="auto";
        DashboardLayout.Item internal=DashboardLayout.create("digital");internal.source=new DashboardLayout.Source("speed");check(DashboardLayout.unit(internal,"","").equals("km/h"),"Auto uses internal measurement unit without a DBC");
        List<DashboardLayout.Item> channels=Arrays.asList(speed,otherSpeed);
        check(DashboardLayout.channels(channels).get("speed").signal.equals("42:Speed"),"First configured owner is stable across CAN frames");
        DashboardLayout.Source oldSource=DashboardLayout.channels(channels).get("speed");speed.title="New title";speed.color=123;
        check(oldSource.same(DashboardLayout.channels(channels).get("speed")),"Cosmetic edits preserve source identity and live trip data");
        speed.enabled=false;check(DashboardLayout.channels(channels).get("speed").signal.equals("99:Speed"),"Disabled owner yields channel to next configured source");
        OverlayRule rule=new OverlayRule();DashboardLayout.Item overlay=DashboardLayout.create("volume");overlay.trigger="change";overlay.seconds=3;
        check(!rule.visible(overlay,10,false,1000),"Initial value does not flash on service start");
        check(rule.visible(overlay,11,false,1100),"Changed value shows overlay");
        check(rule.visible(overlay,11,false,4099),"Overlay remains for configured duration");
        check(!rule.visible(overlay,11,false,4100),"Overlay expires using monotonic time");
        check(!rule.visible(overlay,Double.NaN,false,4200),"Unknown hides immediately");
        check(!rule.visible(overlay,12,false,4300),"Reconnect establishes new baseline");
        overlay.trigger="above";overlay.threshold=90;
        check(!rule.visible(overlay,90,false,5000),"Strict threshold excludes equality");
        check(rule.visible(overlay,91,false,5000),"Above threshold shows");
        overlay.enabled=false;check(!rule.visible(overlay,91,false,5001),"Disabled overlay never shows");
        overlay.enabled=true;overlay.trigger="reverse";
        check(rule.visible(overlay,Double.NaN,true,6000),"Reverse trigger does not require primary numeric source");
        check(!rule.visible(overlay,0,false,6001),"Reverse trigger hides on exit");
        System.out.println("PASS dashboard placement, sources and overlay lifecycle");
    }
}
