package com.fensoft.c4;
public final class SignalCacheTest {
    static void check(boolean value, String why) {
        if (!value)
            throw new AssertionError(why);
    }
    public static void main(String[] args) {
        SignalCache cache = new SignalCache();
        cache.put("speed", "0", 100, 500);
        check("0".equals(cache.snapshot(100).get("speed")), "Received zero is retained");
        check(cache.snapshot(599).containsKey("speed"), "Value fresh before deadline");
        check(!cache.snapshot(600).containsKey("speed"), "Expired value absent, not zero");
        cache.put("x", "4", 900, 500);
        check(cache.snapshot(899).isEmpty(), "Clock reset invalidates values");
        cache.put("x", "2", 1000, 500);
        cache.clear();
        check(cache.snapshot(1000).isEmpty(), "Disconnect clears cache");
        System.out.println("SignalCacheTest: all checks passed");
    }
}
