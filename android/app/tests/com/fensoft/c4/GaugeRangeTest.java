package com.fensoft.c4;

public final class GaugeRangeTest {
    static void check(boolean yes, String message) {
        if (!yes)
            throw new AssertionError(message);
    }
    static void range(DashboardLayout.GaugeRange r, double lo, double hi, String message) {
        check(r.valid && r.min == lo && r.max == hi, message + " got " + r.min + ".." + r.max);
    }
    public static void main(String[] args) {
        for (String type : new String[] {"volume", "brightness"}) {
            DashboardLayout.Item level = DashboardLayout.create(type);
            level.source.key = "dbc";
            level.source.dbc = "fixture";
            check(DashboardLayout.levelValue(level, 150.25, "fixture", 0, 255) == 150.25,
                "Direct retains decimals and values above 100");
            level.levelMode = "percent";
            check(DashboardLayout.levelValue(level, 16, "fixture", 0, 32) == 50, "16 of 0..32 becomes 50 percent");
            check(DashboardLayout.levelValue(level, 10, "fixture", -10, 30) == 50, "Nonzero minimum is subtracted");
            check(DashboardLayout.levelValue(level, -1, "fixture", 0, 32) == 0
                    && DashboardLayout.levelValue(level, 40, "fixture", 0, 32) == 100,
                "Percentage clamps out-of-range values");
            range(DashboardLayout.gaugeRange(level, false, "fixture", 0, 32), 0, 100,
                "Percentage dashboard scale follows display");
            range(DashboardLayout.gaugeRange(level, true, "fixture", 0, 32), 0, 100,
                "Percentage overlay scale follows display");
            check(DashboardLayout.unit(level, "fixture", "steps").equals("%"), "Percentage mode supplies percent unit");
            check(!DashboardLayout.finite(DashboardLayout.levelValue(level, 16, "wrong", 0, 32)),
                "Wrong DBC cannot normalize");
            check(!DashboardLayout.finite(DashboardLayout.levelValue(level, 16, "fixture", 3, 3)),
                "Constant DBC range is unavailable in percentage mode");
            level.source.factor = -2;
            level.source.offset = 10;
            check(DashboardLayout.levelValue(level, -22, "fixture", 0, 32) == 50,
                "Percentage respects additional inverted conversion");
            DashboardLayout.Item copy = level.copy();
            check(copy.levelMode.equals("percent"), "Copy retains mode");
            level.levelMode = "direct";
            range(DashboardLayout.gaugeRange(level, false, "fixture", 0, 32), -54, 10,
                "Direct dashboard uses physical converted range");
            check(DashboardLayout.unit(level, "fixture", "steps").equals("steps"), "Direct uses original unit");
            level.source.key = "volume";
            level.levelMode = "percent";
            check(DashboardLayout.levelValue(level, 72, "", Double.NaN, Double.NaN) == 72,
                "Built-in percentage is never scaled twice");
        }
        String text = "BO_ 100 TEST: 2 ECU\n SG_ TEMPERATURE : 0|16@1+ (0.5,-40) [-40|125] \"C\" ECU\n";
        DbcCatalogue dbc = new DbcCatalogue(text);
        DbcCatalogue.SignalInfo signal = dbc.signalInfo("100:TEMPERATURE");
        DashboardLayout.Item item = DashboardLayout.create("dial");
        item.min = 0;
        item.max = 100;
        item.source.key = "dbc";
        item.source.dbc = dbc.fingerprint;
        item.source.signal = signal.key;
        range(DashboardLayout.gaugeRange(item, true, dbc.fingerprint, signal.min, signal.max), -40, 125,
            "Overlay uses physical DBC limits, not generic0..100 or reapplied DBC factor");
        item.source.factor = 2;
        item.source.offset = 10;
        range(DashboardLayout.gaugeRange(item, true, dbc.fingerprint, signal.min, signal.max), -70, 260,
            "Additional display conversion applies to BOTH limits");
        item.source.factor = -2;
        range(DashboardLayout.gaugeRange(item, true, dbc.fingerprint, signal.min, signal.max), -240, 90,
            "Negative conversion reverses and normalizes endpoints");
        range(DashboardLayout.gaugeRange(item, false, dbc.fingerprint, signal.min, signal.max), 0, 100,
            "Dashboard widgets retain their intentional manual range");
        check(!DashboardLayout.gaugeRange(item, true, "different-dbc", 0, 9999).valid,
            "Wrong DBC never supplies plausible but wrong limits");
        check(!DashboardLayout.gaugeRange(item, true, dbc.fingerprint, Double.NaN, 125).valid,
            "Missing declaration never falls back to arbitrary0..100");
        check(!DashboardLayout.gaugeRange(item, true, dbc.fingerprint, 3, 3).valid,
            "Constant DBC signal has no drawable span");
        item.source.factor = 0;
        check(!DashboardLayout.gaugeRange(item, true, dbc.fingerprint, -40, 125).valid,
            "Zero conversion has no drawable span");
        item.source.key = "local.speed";
        range(DashboardLayout.gaugeRange(item, true, "", Double.NaN, Double.NaN), 0, 100,
            "Non-DBC sources retain editable manual limits");
        System.out.println("PASS overlay DBC gauge bounds, physical scaling, negative conversion, missing references "
                           + "and widget compatibility");
    }
}
