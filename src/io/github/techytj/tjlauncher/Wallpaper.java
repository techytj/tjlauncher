package io.github.techytj.tjlauncher;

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
 * Home's background picture, chosen in Settings → Background from the pictures in
 * /sdcard/Android/data/io.github.techytj.tjlauncher/files/backgrounds/ (copied there with adb push or a file
 * manager). A background.jpg directly in files/ (the first way of doing this) also counts.
 *
 * Kept cheap: decoded once at 1280x720 in 16-bit colour (~1.8 MB instead of ~8 MB at full size),
 * cropped to the screen's shape, and darkened as it's decoded so no overlay is drawn on top.
 * Home drops it while hidden and decodes it again on return.
 */
final class Wallpaper {
    private static final int W = 1280, H = 720;

    /** The folder pictures are added to (created if missing). */
    static File folder(Context c) {
        File dir = c.getExternalFilesDir(null);
        if (dir == null) return null;
        File f = new File(dir, "backgrounds");
        if (!f.isDirectory()) f.mkdirs();
        return f;
    }

    private static boolean isPicture(File f) {
        String n = f.getName().toLowerCase(java.util.Locale.ROOT);
        return f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"));
    }

    /** Every picture that can be chosen, by name. */
    static java.util.List<File> pictures(Context c) {
        java.util.List<File> out = new java.util.ArrayList<>();
        File dir = folder(c);
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : fs) if (isPicture(f)) out.add(f);
        }
        File root = c.getExternalFilesDir(null);
        if (root != null) for (String n : new String[]{"background.jpg", "background.jpeg", "background.png", "background.webp"}) {
            File f = new File(root, n);
            if (f.isFile()) out.add(f);
        }
        return out;
    }

    /** A picture's display name: its file name without the extension. */
    static String label(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** The chosen picture, or null for none. */
    static File file(Context c) {
        String want = Prefs.background(c);
        if ("".equals(want)) return null;
        java.util.List<File> all = pictures(c);
        if (want == null) return all.isEmpty() ? null : all.get(0);
        for (File f : all) if (f.getName().equals(want)) return f;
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
