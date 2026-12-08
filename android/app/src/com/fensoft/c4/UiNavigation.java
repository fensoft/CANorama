package com.fensoft.c4;
import android.app.*;
import android.view.*;
import java.util.*;
/** Generic modal and key navigation. */
final class UiNavigation {
    private static final List<java.lang.ref.WeakReference<Dialog>> dialogs = new ArrayList<>();
    static void track(Dialog dialog) {
        dialogs.add(new java.lang.ref.WeakReference<>(dialog));
        dialog.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                for (Iterator<java.lang.ref.WeakReference<Dialog>> i = dialogs.iterator(); i.hasNext();) {
                    Dialog d = i.next().get();
                    if (d == null || d == dialog)
                        i.remove();
                }
            }
        });
    }
    static boolean closeTop() {
        for (int n = dialogs.size() - 1; n >= 0; n--) {
            Dialog d = dialogs.get(n).get();
            if (d != null && d.isShowing()) {
                d.dismiss();
                return true;
            }
        }
        return false;
    }
    static void focus(Activity a, String action) {
        Window window = a.getWindow();
        for (int n = dialogs.size() - 1; n >= 0; n--) {
            Dialog d = dialogs.get(n).get();
            if (d != null && d.isShowing()) {
                window = d.getWindow();
                break;
            }
        }
        View focus = window.getDecorView().findFocus();
        if (action.equals("Focus valider")) {
            if (focus != null)
                focus.performClick();
            return;
        }
        int direction = action.equals("Focus précédent") ? View.FOCUS_BACKWARD : View.FOCUS_FORWARD;
        View next = focus == null ? null : focus.focusSearch(direction);
        if (next != null)
            next.requestFocus();
        else
            window.getDecorView().requestFocus(direction);
    }
    private UiNavigation() {}
}