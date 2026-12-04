package com.fensoft.c4;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import java.io.IOException;
import java.io.InputStream;

/** Six original previews, shared as one bitmap to avoid six decoded copies. */
final class DashboardBackgrounds {
    static final String PREFERENCE = "dashboard_background";
    static final String[] IDS = {"carbon", "midnight", "turquoise", "topography", "metal", "horizon"};
    static final String[] NAMES = {"Carbone", "Bleu nuit", "Lignes turquoise", "Topographie", "Métal brossé", "Horizon"};
    // Pixel bounds in the 1536 x 1024 original atlas; captions and gutters excluded.
    private static final Rect[] REGIONS = {
        new Rect(20, 50, 755, 337), new Rect(781, 50, 1516, 337),
        new Rect(20, 390, 755, 672), new Rect(781, 390, 1516, 672),
        new Rect(20, 726, 755, 1006), new Rect(781, 726, 1516, 1006)
    };
    private static Bitmap atlas;

    static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 1;
    }

    static Drawable drawable(Context context, int index) {
        if (atlas == null) {
            try (InputStream input = context.getAssets().open("backgrounds/backgrounds-atlas.png")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inScaled = false;
                atlas = BitmapFactory.decodeStream(input, null, options);
            } catch (IOException e) {
                android.util.Log.w("DashboardBackgrounds", "Background atlas unavailable", e);
            }
        }
        if (atlas == null) return new android.graphics.drawable.ColorDrawable(Color.rgb(11, 17, 24));
        return new Wallpaper(atlas, REGIONS[index >= 0 && index < REGIONS.length ? index : 1]);
    }

    private static final class Wallpaper extends Drawable {
        private final Bitmap bitmap;
        private final Rect source;
        private final RectF target = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Wallpaper(Bitmap bitmap, Rect source) { this.bitmap = bitmap; this.source = source; }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            float scale = Math.max(bounds.width() / (float) source.width(), bounds.height() / (float) source.height());
            float halfWidth = source.width() * scale / 2f, halfHeight = source.height() * scale / 2f;
            target.set(bounds.exactCenterX() - halfWidth, bounds.exactCenterY() - halfHeight,
                    bounds.exactCenterX() + halfWidth, bounds.exactCenterY() + halfHeight);
            int save = canvas.save();
            canvas.clipRect(bounds);
            canvas.drawBitmap(bitmap, source, target, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
