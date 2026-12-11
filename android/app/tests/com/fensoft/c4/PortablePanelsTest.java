package com.fensoft.c4;
import java.util.*;

/** Host-only behavioral checks; no vehicle database or Android runtime. */
public final class PortablePanelsTest {
    static int checks;
    static void check(boolean ok, String message) {
        checks++;
        if (!ok)
            throw new AssertionError(message);
    }
    static void equal(double actual, double expected, String message) {
        check(Double.isNaN(expected) ? Double.isNaN(actual) : actual == expected, message + ": " + actual);
    }
    static DashboardLayout.Item item(String type) {
        DashboardLayout.Item i = new DashboardLayout.Item();
        i.type = type;
        i.source = new DashboardLayout.Source("");
        PortablePanels.configure(i);
        return i;
    }
    static PortablePanels.Panel read(DashboardLayout.Item i, String... pairs) {
        Map<String, String> values = new HashMap<>();
        for (int n = 0; n < pairs.length; n += 2) {
            i.inputs.get(pairs[n]).key = pairs[n];
            values.put(pairs[n], pairs[n + 1]);
        }
        return PortablePanels.read(i, s -> values.get(s.key));
    }
    public static void main(String[] args) {
        for(String missing:new String[]{"—","-","", "NaN","Infinity","-Infinity"}){
            PortablePanels.Panel absent=read(item("portableMedia"),"title",missing);
            check(!absent.available(),"Unavailable text is not a known media field: "+missing);
            equal(absent.trigger("nonzero"),Double.NaN,"Unavailable text never activates a trigger");
        }
        for (String type :
            new String[] {"portableOpenings", "portableClimate", "portableValues", "portableAlerts", "portableTrip",
                "portableMedia", "portableCall", "portableNavigation", "portableTyres", "portableConnection"}) {
            DashboardLayout.Item i = item(type);
            check(PortablePanels.isPanel(type), "Recognized model");
            check("portable_panel".equals(i.renderer), "Generic renderer");
            for (DashboardLayout.Source s : i.inputs.values())
                check(s.key.isEmpty() && s.dbc.isEmpty() && s.signal.isEmpty(), "No implicit vehicle binding");
            PortablePanels.Panel p = read(i);
            check(!p.available(), "Unbound is unavailable");
            equal(p.signature(), Double.NaN, "Unknown signature");
        }
        DashboardLayout.Item a = item("portableValues"), b = item("portableValues");
        a.inputs.get("value1").key = "custom";
        a.inputs.get("value1").label = "Battery";
        PortablePanels.configure(a);
        check(a.inputs.get("value1").key.equals("custom"), "Configure preserves binding");
        check(b.inputs.get("value1").key.isEmpty(), "Instances independent");
        PortablePanels.Panel p = read(a, "value1", "12.7", "value2", "48");
        equal(p.value("value1"), 12.7, "First input");
        equal(p.value("value2"), 48, "Second input");
        check(p.lines()[0].startsWith("Battery"), "Custom display alias");
        double signature = p.signature();
        equal(read(a, "value1", "12.7", "value2", "48").signature(), signature, "Stable signature");
        check(read(a, "value1", "12.7", "value2", "49").signature() != signature, "Secondary input triggers change");
        check(read(a, "value1", "12.7").signature() != signature, "Known to unknown changes");
        equal(p.trigger("above"), 12.7, "Threshold uses first numeric, not hash");
        equal(p.trigger("change"), signature, "Change uses signature");
        DashboardLayout.Item opening = item("portableOpenings");
        p = read(opening, "frontLeft", "2", "frontRight", "0");
        check(p.available(), "Partial availability");
        equal(p.value("frontLeft"), Double.NaN, "Invalid boolean unknown");
        equal(p.value("frontRight"), 0, "Closed known");
        check(p.text("frontLeft").equals("—"), "Unknown not closed");
        DashboardLayout.Item buckles = item("portableSeatbelts");
        p = read(buckles, "frontLeft", "1", "frontRight", "0");
        check(p.display("frontLeft").equals("Ouverte") && p.display("frontRight").equals("Bouclée"),
            "Open latch is a neutral state, never an occupancy or reminder alert");
        equal(read(opening, "frontLeft", "0", "frontRight", "1").trigger("nonzero"), 1,
            "Secondary active opening triggers");
        equal(read(opening, "frontLeft", "0").trigger("nonzero"), Double.NaN, "Partial zero never implies inactive");
        equal(read(opening, "frontLeft", "0", "frontRight", "0", "rearLeft", "0", "rearRight", "0", "trunk", "0",
                  "bonnet", "0")
                  .trigger("nonzero"),
            0, "All closed is inactive");
        opening.doors = 3;
        double three = read(opening, "frontLeft", "0", "rearLeft", "0").signature();
        equal(read(opening, "frontLeft", "0", "rearLeft", "1").signature(), three, "Three door ignores rear");
        p = read(item("portableClimate"), "leftTemp", "21.5", "rightTemp", "garbage", "compressorOn", "7");
        equal(p.value("leftTemp"), 21.5, "Actual temperature no coded setpoint");
        equal(p.value("rightTemp"), Double.NaN, "Bad temperature unknown");
        equal(p.value("compressorOn"), Double.NaN, "Bad compressor state unknown");
        check(p.lines()[0].contains("°C"), "Temperature unit");
        String title = "A \"quoted\" title\\artist <name>";
        p = read(item("portableMedia"), "title", title);
        check(p.text("title").equals(title), "Text preserved literally");
        equal(p.trigger("nonzero"), 1, "Known text triggers");
        p = read(item("portableAlerts"), "alert1", "garbage");
        check(!p.available(), "Unknown alert never normal");
        DashboardLayout.Item climate = item("portableClimate");
        climate.inputs.get("leftTemp").unit = "°F";
        p = read(climate, "leftTemp", "72");
        check(p.lines()[0].contains("°F") && !p.lines()[0].contains("°C"), "Explicit source unit takes precedence");
        climate.inputs.get("leftTemp").unit = "";
        check(!read(climate, "leftTemp", "72").lines()[0].contains("°"), "Empty explicit unit hides unit");
        DashboardLayout.Item tyres = item("portableTyres");
        tyres.autoPrecision = true;
        tyres.decimals = 1;
        tyres.inputs.get("frontLeft").key = "leftPressure";
        tyres.inputs.get("frontRight").key = "rightPressure";
        PortablePanels.Reader stepped = new PortablePanels.Reader() {
            public String read(DashboardLayout.Source s) {
                return s.key.equals("leftPressure") ? "2.45" : s.key.equals("rightPressure") ? "2.375" : null;
            }
            public int precision(DashboardLayout.Source s, int fallback) {
                return s.key.equals("leftPressure") ? 2 : s.key.equals("rightPressure") ? 3 : fallback;
            }
        };
        p = PortablePanels.read(tyres, stepped);
        check(p.lines()[0].contains("2,45 bar"), "Auto preserves hundredth pressure step");
        check(p.lines()[1].contains("2,375 bar"), "Auto precision belongs to each input");
        tyres.autoPrecision = false;
        p = PortablePanels.read(tyres, stepped);
        check(p.lines()[0].contains("2,5 bar") && p.lines()[1].contains("2,4 bar"),
            "Manual decimals override input precision");
        DashboardLayout.Item localized = item("portableSeatbelts");
        PortablePanels.Panel statePanel = read(localized, "frontLeft", "1");
        check(statePanel.usesDefaultStateText("frontLeft"), "Built-in seatbelt text can be localized");
        localized.onText = "Annuler";
        localized.inputs.get("frontLeft").label = "Annuler";
        statePanel = read(localized, "frontLeft", "1");
        check(!statePanel.usesDefaultStateText("frontLeft"), "Custom state text must stay verbatim even if it is a translation key");
        check(statePanel.hasCustomName("frontLeft") && statePanel.name("frontLeft").equals("Annuler"), "Custom field name must retain its data identity");
        System.out.println("PASS " + checks + " portable panel checks");
    }
}
