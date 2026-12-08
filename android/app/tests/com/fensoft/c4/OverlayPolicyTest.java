package com.fensoft.c4;
import java.util.*;
public final class OverlayPolicyTest {
    static void check(boolean yes, String message) {
        if (!yes)
            throw new AssertionError(message);
    }
    public static void main(String[] args) {
        List<OverlayPolicy.Candidate> input = Arrays.asList(new OverlayPolicy.Candidate("low", 10, 0, 0, 100, 100),
            new OverlayPolicy.Candidate("high", 90, 10, 10, 100, 100),
            new OverlayPolicy.Candidate("other", 5, 200, 0, 100, 100));
        Set<String> selected = OverlayPolicy.visibleIds(input);
        check(selected.contains("high") && !selected.contains("low"),
            "overlapping lower priority yields to higher instance");
        check(selected.contains("other"), "non-overlapping instances remain independent");
        selected = OverlayPolicy.visibleIds(Arrays.asList(new OverlayPolicy.Candidate("one", 50, 0, 0, 100, 100),
            new OverlayPolicy.Candidate("two", 50, 0, 0, 100, 100)));
        check(selected.size() == 2,
            "equal priorities preserve legacy placement rather than silently deleting an overlay");
        check(OverlayPolicy.visibleIds(Collections.emptyList()).isEmpty(),
            "no configured overlay creates no automatic window");
        System.out.println("PASS per-instance overlay arbitration and legacy compatibility");
    }
}
