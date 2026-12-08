package com.fensoft.c4;
import java.util.*;
/** Fresh decoded values; absent input never becomes zero. */
final class SignalCache {
    private static final class Sample {
        String value;
        long time, ttl;
        Sample(String v, long t, long age) {
            value = v;
            time = t;
            ttl = age;
        }
    }
    private final Map<String, Sample> samples = new HashMap<>();
    synchronized void put(String key, String value, long now, long ttl) {
        samples.put(key, new Sample(value, now, ttl));
    }
    synchronized Map<String, String> snapshot(long now) {
        Map<String, String> result = new HashMap<>();
        for (Iterator<Map.Entry<String, Sample>> it = samples.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String, Sample> e = it.next();
            Sample s = e.getValue();
            if (now < s.time || now - s.time >= s.ttl)
                it.remove();
            else
                result.put(e.getKey(), s.value);
        }
        return result;
    }
    synchronized void clear() {
        samples.clear();
    }
}
