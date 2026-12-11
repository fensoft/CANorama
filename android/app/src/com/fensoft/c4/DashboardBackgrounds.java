package com.fensoft.c4;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import java.io.IOException;

/** Independent HD wallpapers, decoded and resampled for their actual display bounds. */
final class DashboardBackgrounds {
    static final String PREFERENCE = "dashboard_background";
    static final String[] IDS = {
        "carbon", "midnight", "turquoise", "topography", "metal", "horizon",
        "obsidian", "slate", "honeycomb", "carbon_red", "electric_blue", "copper_mesh",
        "graphite", "amber_circuit", "emerald", "aurora", "night_forest", "black_dunes",
        "crimson_ridge", "abyss", "nebula",
        "pearl", "aluminium", "ivory_marble", "glacier", "linen", "champagne",
        "white_dunes", "alpine_mist", "sage", "porcelain"
    };
    static final String[] NAMES = {
        "Carbone", "Bleu nuit", "Lignes turquoise", "Topographie", "Métal brossé", "Horizon",
        "Obsidienne", "Ardoise", "Nid d’abeille", "Carbone rouge", "Bleu électrique", "Maillage cuivre",
        "Graphite diagonal", "Circuit ambre", "Vagues émeraude", "Aurore boréale", "Forêt brumeuse", "Dunes noires",
        "Horizon pourpre", "Océan abyssal", "Nébuleuse",
        "Perle satinée", "Aluminium brossé", "Marbre ivoire", "Bleu glacier", "Lin naturel", "Vagues champagne",
        "Dunes blanches", "Brume alpine", "Lignes sauge", "Porcelaine hexagonale"
    };

    static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 1;
    }

    static Drawable drawable(Context context, int index) {
        return new Wallpaper(context.getApplicationContext(), IDS[index >= 0 && index < IDS.length ? index : 1]);
    }

    private static final class Wallpaper extends Drawable {
        private final Context context;
        private final String asset;
        private Bitmap bitmap;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

        Wallpaper(Context context, String id) { this.context = context; asset = "backgrounds/" + id + ".png"; }

        @Override protected void onBoundsChange(Rect bounds) {
            if (bounds.isEmpty()) return;
            if (bitmap != null && bitmap.getWidth() == bounds.width() && bitmap.getHeight() == bounds.height()) return;
            try {
                // Each preview only retains its thumbnail, not a decoded full-size wallpaper.
                // Let Android release the previous bitmap after queued GPU draws have completed.
                bitmap = ArtworkBitmaps.cover(context, asset, bounds.width(), bounds.height());
            } catch (IOException e) {
                bitmap = null;
                android.util.Log.w("DashboardBackgrounds", "Wallpaper unavailable: " + asset, e);
            }
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            if (bitmap == null) { canvas.drawColor(Color.rgb(11, 17, 24)); return; }
            canvas.drawBitmap(bitmap, bounds.left, bounds.top, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @SuppressWarnings("deprecation") // Abstract Drawable contract on the oldest supported Android versions.
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
