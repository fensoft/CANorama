package com.fensoft.c4;
import java.util.*;

/** Arbitration depends only on configured instances, never a vehicle-specific event. */
final class OverlayPolicy {
    static final class Candidate {
        final String id;
        final int priority, x, y, w, h;
        Candidate(String id, int priority, int x, int y, int w, int h) {
            this.id = id;
            this.priority = priority;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
        boolean overlaps(Candidate other) {
            return x < (long) other.x + other.w && other.x < (long) x + w && y < (long) other.y + other.h
                && other.y < (long) y + h;
        }
    }
    static Set<String> visibleIds(List<Candidate> input) {
        List<Candidate> order = new ArrayList<>(input);
        Collections.sort(order, (a, b) -> Integer.compare(b.priority, a.priority));
        Set<String> ids = new HashSet<>();
        List<Candidate> accepted = new ArrayList<>();
        for (Candidate c : order) {
            boolean hidden = false;
            for (Candidate other : accepted)
                if (other.priority > c.priority && c.overlaps(other)) {
                    hidden = true;
                    break;
                }
            if (!hidden) {
                ids.add(c.id);
                accepted.add(c);
            }
        }
        return ids;
    }
    private OverlayPolicy() {}
}
