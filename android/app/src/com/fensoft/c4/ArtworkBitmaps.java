package com.fensoft.c4;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.IOException;
import java.io.InputStream;

/** Prepare at layout time, then draw one bitmap pixel per screen pixel. */
final class ArtworkBitmaps {
    private ArtworkBitmaps() {}

    static Bitmap cover(Context context, String asset, int width, int height) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getAssets().open(asset)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid artwork: " + asset);
        options.inSampleSize = 1;
        // Decode previews cheaply, but never subsample below the actual display size.
        while (options.outWidth / (options.inSampleSize * 2) >= width
                && options.outHeight / (options.inSampleSize * 2) >= height) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap decoded;
        try (InputStream input = context.getAssets().open(asset)) {
            decoded = BitmapFactory.decodeStream(input, null, options);
        }
        if (decoded == null) throw new IOException("Cannot decode artwork: " + asset);
        float scale = Math.max(width / (float) decoded.getWidth(), height / (float) decoded.getHeight());
        int cropWidth = Math.max(1, Math.min(decoded.getWidth(), Math.round(width / scale)));
        int cropHeight = Math.max(1, Math.min(decoded.getHeight(), Math.round(height / scale)));
        Bitmap cropped = Bitmap.createBitmap(decoded, (decoded.getWidth() - cropWidth) / 2,
                (decoded.getHeight() - cropHeight) / 2, cropWidth, cropHeight);
        if (cropped != decoded) decoded.recycle();
        Bitmap result = resize(cropped, width, height);
        if (result != cropped) cropped.recycle();
        return result;
    }

    /** Progressive filtered halving avoids aliasing/lost details in a large single-step reduction.
     * The caller owns source; only intermediate allocations are recycled here. */
    static Bitmap resize(Bitmap source, int width, int height) {
        Bitmap current = source;
        while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
            Bitmap next = Bitmap.createScaledBitmap(current, Math.max(width, current.getWidth() / 2),
                    Math.max(height, current.getHeight() / 2), true);
            if (current != source) current.recycle();
            current = next;
        }
        Bitmap result = Bitmap.createScaledBitmap(current, width, height, true);
        if (current != source && current != result) current.recycle();
        result.setDensity(Bitmap.DENSITY_NONE);
        return result;
    }
}
