package io.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.io.File;

/**
 * An optional background picture for Home: background.jpg (or .png) in TJLauncher's files folder,
 * /sdcard/Android/data/io.lumen.tv/files/ (put there with adb push; delete it to go back).
 *
 * Kept cheap: decoded once at 1280x720 in 16-bit colour (~1.8 MB instead of ~8 MB at full size),
 * cropped to the screen's shape, and darkened as it's decoded so no overlay is drawn on top.
 * Home drops it while hidden and decodes it again on return.
 */
final class Wallpaper {
    private static final int W = 1280, H = 720;

    static File file(Context c) {
        File dir = c.getExternalFilesDir(null);
        if (dir == null) return null;
        for (String n : new String[]{"background.jpg", "background.jpeg", "background.png", "background.webp"}) {
            File f = new File(dir, n);
            if (f.isFile()) return f;
        }
        return null;
    }

    /** The picture ready to draw, or null if there is none or it can't be read. Off the UI thread. */
    static Drawable load(Context c) {
        File f = file(c);
        if (f == null) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= W && o.outHeight / (sample * 2) >= H) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap src = BitmapFactory.decodeFile(f.getPath(), o);
            if (src == null) return null;

            // Centre-crop to 16:9.
            Rect crop;
            if (src.getWidth() * H > src.getHeight() * W) {
                int cw = src.getHeight() * W / H;
                int x = (src.getWidth() - cw) / 2;
                crop = new Rect(x, 0, x + cw, src.getHeight());
            } else {
                int ch = src.getWidth() * H / W;
                int y = (src.getHeight() - ch) / 2;
                crop = new Rect(0, y, src.getWidth(), y + ch);
            }
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565);
            Canvas cv = new Canvas(out);
            cv.drawColor(Ui.BG);
            cv.drawBitmap(src, crop, new Rect(0, 0, W, H), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
            src.recycle();
            // Darken so text and cards stay readable: a little overall, more at the top (clock,
            // titles) and towards the bottom (rows), baked in here rather than drawn every frame.
            Paint shade = new Paint(Paint.DITHER_FLAG);
            shade.setShader(new LinearGradient(0, 0, 0, H,
                    new int[]{0xB3000000, 0x4D000000, 0x66000000, 0xA6000000},
                    new float[]{0f, 0.35f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, W, H, shade);
            BitmapDrawable d = new BitmapDrawable(c.getResources(), out);
            d.setFilterBitmap(true);
            return d;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }
}
