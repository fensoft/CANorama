package com.fensoft.c4;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Pure vector presentation of a portable panel snapshot; no platform-service access. */
final class PortablePanelRenderer {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int OPEN = 0xffef6268;

    void draw(Canvas canvas, DashboardLayout.Item item, PortablePanels.Panel panel, float w, float h,
        DashboardThemes.Palette theme, int accent, float scaledDensity) {
        if (w <= 0 || h <= 0)
            return;
        float density = scaledDensity > 0 ? scaledDensity : 1;
        int save = canvas.save();
        canvas.clipRect(0, 0, w, h);
        if ("portableOpenings".equals(item.type) && w >= 100 * density && h >= 95 * density) {
            openings(canvas, item, panel, w, h, theme, accent, density);
        } else if ("portableSeatbelts".equals(item.type) && panel != null && w >= 100 * density && h >= 95 * density) {
            seatbelts(canvas, panel, w, h, theme, accent, density);
        } else if ("portableTyres".equals(item.type) && panel != null && panel.configuredKeys().length > 0
            && w >= 120 * density && h >= 95 * density) {
            tyres(canvas, panel, w, h, theme, accent, density);
        } else {
            instruments(canvas, item, panel, w, h, theme, accent, density);
        }
        canvas.restoreToCount(save);
    }
    private void seatbelts(Canvas canvas, PortablePanels.Panel panel, float w, float h, DashboardThemes.Palette theme,
        int accent, float density) {
        String[] keys = {"frontLeft", "frontRight", "rearLeft", "rearCenter", "rearRight"};
        String[] names = {I18n.t("Avant gauche"), I18n.t("Avant droit"), I18n.t("Arrière gauche"), I18n.t("Arrière centre"), I18n.t("Arrière droit")};
        for (int n = 0; n < keys.length; n++) {
            float cx = w * (n < 2 ? (n == 0 ? .3f : .7f) : .18f + (n - 2) * .32f), cy = h * (n < 2 ? .23f : .72f),
                  sw = Math.min(w * .16f, h * .23f), sh = sw * 1.1f;
            double state = panel.value(keys[n]);
            boolean known = DashboardLayout.finite(state);
            int colour = !known ? theme.muted : state == 1 ? 0xfffbbf24 : accent;
            rounded(canvas, cx - sw * .5f, cy - sh * .5f, cx + sw * .5f, cy + sh * .5f, sw * .16f, theme.raised);
            rounded(canvas, cx - sw * .32f, cy - sh * .75f, cx + sw * .32f, cy - sh * .50f, sw * .09f, theme.raised);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2, sw * .065f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(colour);
            if (known && state == 0)
                canvas.drawLine(cx - sw * .32f, cy - sh * .28f, cx + sw * .28f, cy + sh * .31f, paint);
            else {
                canvas.drawLine(cx - sw * .32f, cy - sh * .28f, cx - sw * .02f, cy, paint);
                canvas.drawLine(cx + sw * .14f, cy + sh * .17f, cx + sw * .28f, cy + sh * .31f, paint);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            caption(canvas, I18n.t(names[n]), cx - w * .14f, cy + sh * .58f, cx + w * .14f, cy + sh * .8f,
                Math.min(16 * density, sh * .20f), theme.muted);
            fit(canvas, I18n.panelDisplay(panel,keys[n]), cx - w * .14f, cy + sh * .82f, cx + w * .14f, cy + sh * 1.08f,
                Math.min(20 * density, sh * .24f), colour);
        }
    }
    private void tyres(Canvas canvas, PortablePanels.Panel panel, float w, float h, DashboardThemes.Palette theme,
        int accent, float density) {
        // A neutral top view is a spatial legend, never a vehicle-specific binding.
        float cx = w * .5f, top = h * .1f, bottom = h * .9f, bodyWidth = w * .17f;
        float left = cx - bodyWidth * .5f, right = cx + bodyWidth * .5f;
        float radius = Math.min(bodyWidth * .34f, h * .08f);
        rounded(canvas, left, top, right, bottom, radius, theme.raised);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, w * .003f));
        paint.setColor(blend(theme.raised, theme.muted, .6f));
        canvas.drawRoundRect(new RectF(left, top, right, bottom), radius, radius, paint);
        rounded(canvas, left + bodyWidth * .13f, h * .27f, right - bodyWidth * .13f, h * .42f, radius * .4f,
            theme.background);
        rounded(canvas, left + bodyWidth * .13f, h * .64f, right - bodyWidth * .13f, h * .76f, radius * .35f,
            theme.background);
        float wheelWidth = w * .026f, wheelHeight = h * .13f;
        String[] keys = panel.configuredKeys();
        for (String key : keys) {
            boolean front = key.equals("frontLeft") || key.equals("frontRight");
            boolean isLeft = key.equals("frontLeft") || key.equals("rearLeft");
            float wheelX = isLeft ? left - wheelWidth * .55f : right - wheelWidth * .45f;
            float wheelY = h * (front ? .25f : .69f);
            rounded(canvas, wheelX, wheelY, wheelX + wheelWidth, wheelY + wheelHeight, wheelWidth * .25f,
                panel.known(key) ? accent : theme.muted);
            float cardX = isLeft ? w * .025f : w * .66f, cardY = front ? h * .045f : h * .535f;
            card(canvas, panel, key, cardX, cardY, w * .315f, h * .42f, theme, accent, density);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, w * .0025f));
            paint.setColor(blend(theme.raised, theme.muted, .5f));
            float from = isLeft ? cardX + w * .315f : wheelX + wheelWidth, to = isLeft ? wheelX : cardX;
            canvas.drawLine(from, wheelY + wheelHeight * .5f, to, wheelY + wheelHeight * .5f, paint);
        }
    }
    private void instruments(Canvas canvas, DashboardLayout.Item item, PortablePanels.Panel panel, float w, float h,
        DashboardThemes.Palette theme, int accent, float density) {
        String[] keys = panel == null ? new String[0] : panel.configuredKeys();
        float pad = Math.min(w, h) * .035f, gap = Math.max(2, Math.min(w, h) * .045f);
        if (keys.length == 0) {
            rounded(canvas, pad, pad, w - pad, h - pad, Math.min(w, h) * .09f, theme.raised);
            float cx = w / 2, cy = h * .37f, r = Math.min(w, h) * .11f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, r * .14f));
            paint.setColor(theme.muted);
            canvas.drawCircle(cx, cy, r, paint);
            canvas.drawLine(cx - r * .45f, cy, cx + r * .45f, cy, paint);
            canvas.drawLine(cx, cy - r * .45f, cx, cy + r * .45f, paint);
            fit(canvas, I18n.t("Associer une source"), pad * 2, h * .6f, w - pad * 2, h * .85f, 14 * density, theme.muted);
            return;
        }
        // A compact instrument matrix, not a row of concatenated labels and values.
        // Wide panels gain columns; narrow tiles retain two columns only when that
        // avoids excessively short rows. Every configured field remains visible.
        int columns = keys.length == 1 ? 1 : (w >= h * 1.65f ? Math.min(3, keys.length) : 2);
        if (w < h * .7f)
            columns = 1;
        int rows = (keys.length + columns - 1) / columns;
        float cw = (w - pad * 2 - gap * (columns - 1)) / columns, ch = (h - pad * 2 - gap * (rows - 1)) / rows;
        for (int n = 0; n < keys.length; n++) {
            int row = n / columns, column = n % columns;
            float left = pad + column * (cw + gap), top = pad + row * (ch + gap);
            // A final singleton spans the row instead of leaving an empty hole.
            float width = n == keys.length - 1 && column == 0 ? w - pad * 2 : cw;
            card(canvas, panel, keys[n], left, top, width, ch, theme, accent, density);
        }
    }
    private void card(Canvas canvas, PortablePanels.Panel panel, String key, float x, float y, float w, float h,
        DashboardThemes.Palette theme, int accent, float density) {
        if (w <= 0 || h <= 0)
            return;
        float radius = Math.min(w, h) * .13f, inset = Math.min(w, h) * .1f;
        rounded(canvas, x, y, x + w, y + h, radius, theme.raised);
        boolean known = panel.known(key), state = panel.isState(key);
        int signal = known ? accent : theme.muted;
        rounded(canvas, x + inset, y + inset, x + inset + Math.max(2, w * .018f), y + h - inset, radius,
            blend(theme.raised, signal, .55f));
        float left = x + inset * 1.9f, right = x + w - inset;
        float size = Math.min(15 * density, h * .19f);
        caption(canvas, panel.hasCustomName(key)?panel.name(key):I18n.t(panel.name(key)), left, y + h * .06f, right, y + h * .29f, size, theme.muted);
        String value = I18n.panelDisplay(panel,key), unit = panel.unit(key);
        boolean bars = "barres".equals(unit);
        boolean percent = "%".equals(unit) && ("fanLevel".equals(key) || "quality".equals(key));
        float valueBottom = y + h * ((bars || percent) ? .73f : .94f);
        float preferred = Math.min(34 * density, h * .49f);
        if (state) {
            float pillTop = y + h * .38f, pillBottom = y + h * .84f;
            rounded(canvas, left, pillTop, right, pillBottom, (pillBottom - pillTop) / 2,
                blend(theme.raised, signal, .14f));
            float dot = Math.min(h * .045f, 4 * density), cx = left + Math.min(w * .1f, 12 * density);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(signal);
            canvas.drawCircle(cx, (pillTop + pillBottom) / 2, dot, paint);
            fit(canvas, value, cx + dot * 2, pillTop, right - inset * .35f, pillBottom,
                Math.min(21 * density, h * .29f), known ? theme.text : theme.muted);
        } else {
            float unitWidth =
                unit.isEmpty() || bars ? 0 : Math.min((right - left) * .32f, unit.length() * 8 * density + 8 * density);
            fit(canvas, value, left, y + h * .30f, right - unitWidth, valueBottom, preferred,
                known ? theme.text : theme.muted);
            if (unitWidth > 0)
                fit(canvas, unit, right - unitWidth, y + h * .43f, right, valueBottom, Math.min(13 * density, h * .19f),
                    signal);
        }
        if (bars || percent) {
            double valueNumber = panel.value(key);
            double amount =
                DashboardLayout.finite(valueNumber) ? Math.max(0, Math.min(1, valueNumber / (bars ? 7 : 100))) : 0;
            segments(canvas, left, y + h * .81f, right, y + h * .91f, bars ? 7 : 10, amount, theme, signal);
        }
    }
    private void segments(Canvas canvas, float left, float top, float right, float bottom, int count, double fraction,
        DashboardThemes.Palette theme, int accent) {
        float gap = Math.max(1, (right - left) * .018f), width = (right - left - gap * (count - 1)) / count;
        if (width <= 0)
            return;
        for (int n = 0; n < count; n++)
            rounded(canvas, left + n * (width + gap), top, left + n * (width + gap) + width, bottom,
                Math.min(width, bottom - top) * .22f,
                n < fraction * count ? accent : blend(theme.raised, theme.muted, .19f));
    }
    private void rounded(Canvas canvas, float left, float top, float right, float bottom, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(new RectF(left, top, right, bottom), radius, radius, paint);
    }
    private static int blend(int base, int tint, float fraction) {
        int red = (int) (((base >> 16) & 255) * (1 - fraction) + ((tint >> 16) & 255) * fraction);
        int green = (int) (((base >> 8) & 255) * (1 - fraction) + ((tint >> 8) & 255) * fraction);
        int blue = (int) ((base & 255) * (1 - fraction) + (tint & 255) * fraction);
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }
    private void caption(
        Canvas canvas, String text, float left, float top, float right, float bottom, float size, int color) {
        if (text == null)
            return;
        paint.setTypeface(android.graphics.Typeface.DEFAULT);
        paint.setTextSize(size);
        String shown = text.replace('\n', ' ').replace('\r', ' ');
        // Captions truncate at their readable size; the primary reading owns the space.
        while (shown.length() > 1 && paint.measureText(shown) > right - left)
            shown = shown.substring(0, shown.length() - 1);
        if (shown.length() < text.length() && shown.length() > 1)
            shown = shown.substring(0, shown.length() - 1) + "\u2026";
        fit(canvas, shown, left, top, right, bottom, size, color);
    }
    private void openings(Canvas canvas, DashboardLayout.Item item, PortablePanels.Panel panel, float w, float h,
        DashboardThemes.Palette theme, int accent, float density) {
        // A normalized top view leaves side space for independently opening door wings.
        int save = canvas.save();
        float scale = Math.min(w / 440f, h / 420f);
        canvas.translate((w - 440 * scale) / 2, (h - 420 * scale) / 2);
        canvas.scale(scale, scale);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(theme.raised);
        canvas.drawRoundRect(new RectF(145, 30, 295, 390), 45, 45, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(theme.muted);
        canvas.drawRoundRect(new RectF(145, 30, 295, 390), 45, 45, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(theme.background);
        canvas.drawRoundRect(new RectF(160, 115, 280, 280), 25, 25, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(theme.muted);
        canvas.drawLine(165, 156, 275, 156, paint);
        canvas.drawLine(165, 246, 275, 246, paint);
        door(canvas, panel, "frontLeft", true, 155, 242, item.doors == 3, theme, accent);
        door(canvas, panel, "frontRight", false, 155, 242, item.doors == 3, theme, accent);
        if (item.doors != 3) {
            door(canvas, panel, "rearLeft", true, 247, 318, false, theme, accent);
            door(canvas, panel, "rearRight", false, 247, 318, false, theme, accent);
        }
        hatch(canvas, panel, "bonnet", 70, theme, accent);
        hatch(canvas, panel, "trunk", 350, theme, accent);
        double fuel = panel == null ? Double.NaN : panel.value("fuelCap");
        fit(canvas, I18n.t("Trappe"), 310, 330, 435, 352, 18, theme.muted);
        fit(canvas,
            !DashboardLayout.finite(fuel) ? "?"
                : fuel == 1               ? I18n.t("Ouverte")
                                          : I18n.t("Fermée"),
            310, 354, 435, 382, 20,
            !DashboardLayout.finite(fuel) ? theme.muted
                : fuel == 1               ? OPEN
                                          : accent);
        fit(canvas, I18n.t("AV"), 194, 7, 246, 30, 17, theme.muted);
        fit(canvas, I18n.t("0 fermé · 1 ouvert · ? inconnu"), 12, 395, 428, 418, 16, theme.muted);
        canvas.restoreToCount(save);
    }
    private void door(Canvas canvas, PortablePanels.Panel panel, String key, boolean left, float top, float bottom,
        boolean longDoor, DashboardThemes.Palette theme, int accent) {
        double value = panel == null ? Double.NaN : panel.value(key);
        boolean unknown = !DashboardLayout.finite(value), open = value == 1;
        float x = left ? 145 : 295, direction = left ? -1 : 1;
        if (longDoor)
            bottom = 318;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(open ? 7 : 5);
        paint.setColor(unknown ? theme.muted : open ? OPEN : accent);
        float tip = x + (open ? direction * 60 : 0);
        canvas.drawLine(x, top, tip, bottom, paint);
        if (open)
            canvas.drawLine(tip, bottom, x, bottom, paint);
        float cx = x + direction * (open ? 80 : 47);
        fit(canvas,
            unknown    ? "?"
                : open ? "1"
                       : "0",
            cx - 19, (top + bottom) / 2 - 15, cx + 19, (top + bottom) / 2 + 15, 23,
            unknown    ? theme.muted
                : open ? OPEN
                       : accent);
    }
    private void hatch(
        Canvas canvas, PortablePanels.Panel panel, String key, float y, DashboardThemes.Palette theme, int accent) {
        double value = panel == null ? Double.NaN : panel.value(key);
        boolean unknown = !DashboardLayout.finite(value), open = value == 1;
        paint.setColor(unknown ? theme.muted : open ? OPEN : accent);
        paint.setStrokeWidth(open ? 7 : 5);
        paint.setStyle(Paint.Style.STROKE);
        Path path = new Path();
        path.moveTo(163, y + 10);
        path.lineTo(175, y - (open ? 15 : 0));
        path.lineTo(265, y - (open ? 15 : 0));
        path.lineTo(277, y + 10);
        canvas.drawPath(path, paint);
        fit(canvas,
            unknown    ? "?"
                : open ? "1"
                       : "0",
            194, y + 8, 246, y + 39, 22,
            unknown    ? theme.muted
                : open ? OPEN
                       : accent);
    }
    private void fit(
        Canvas canvas, String text, float left, float top, float right, float bottom, float preferred, int color) {
        if (text == null || text.isEmpty())
            text = "—";
        // Single-line physical slots prevent long metadata or quoted text overflowing adjacent fields.
        text = text.replace('\n', ' ').replace('\r', ' ');
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(android.graphics.Typeface.DEFAULT);
        paint.setTextSize(preferred);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float ratio = Math.min(1,
            Math.min(Math.max(0, right - left - 3) / Math.max(1, paint.measureText(text)),
                Math.max(0, bottom - top - 3) / Math.max(1, metrics.bottom - metrics.top)));
        paint.setTextSize(preferred * ratio);
        metrics = paint.getFontMetrics();
        canvas.drawText(text, (left + right) / 2, (top + bottom - metrics.top - metrics.bottom) / 2, paint);
    }
}
