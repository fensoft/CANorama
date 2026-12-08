package com.fensoft.c4;
import java.util.Map;
public final class CockpitNotificationDataTest {
    public static void main(String[] args) {
        CockpitNotificationData d = new CockpitNotificationData();
        d.put("song", "player", "transport", "One", "Artist", 100);
        Map<String, String> a = d.snapshot(101, "");
        check("One".equals(a.get("media.title")), "media title exposed");
        String id = a.get("media.id");
        d.put("song", "player", "transport", "One", "Artist", 200);
        check(id.equals(d.snapshot(201, "").get("media.id")), "notification refresh is not a new track");
        d.put("song", "player", "transport", "One", "01:24 / 04:00", 201);
        check(id.equals(d.snapshot(202, "").get("media.id")), "playback text changes do not cause track events");
        check(!d.snapshot(202, "").containsKey("media.artist"), "notification text is not assumed to be an artist");
        d.put("nav", "com.google.android.apps.maps", "navigation", "Turn right", "200 m", 200);
        check(!d.snapshot(201, "").containsKey("navigation.instruction"), "navigation requires explicit provider");
        a = d.snapshot(201, "com.google.android.apps.maps");
        check("Turn right — 200 m".equals(a.get("navigation.instruction")),
            "notification text preserved without invented structure");
        check(!a.containsKey("navigation.distance"), "unstructured notification has no distance");
        d.put("call", "dialer", "call", "Alice", "Incoming call", 201);
        check("notification".equals(d.snapshot(202, "").get("call.state")),
            "call category does not prove ringing state");
        d.remove("call");
        check(!d.snapshot(203, "").containsKey("call.state"), "removed call is unknown, not idle");
        check(d.snapshot(200000, "com.google.android.apps.maps").isEmpty(), "stale source expires");
        check("darkness".equals(CockpitNotificationData.voiceIntent("mode nuit")), "local whitelisted intent");
        check("".equals(CockpitNotificationData.voiceIntent("delete all")), "unknown commands not executed");
        System.out.println("CockpitNotificationDataTest: PASS");
    }
    private static void check(boolean value, String label) {
        if (!value)
            throw new AssertionError(label);
    }
}
