package io.github.techytj.tjlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * One launchable app. Artwork is loaded only when a screen shows the app, scaled down to the
 * size it's drawn at, and can be released again ({@link #release()}) to keep memory low.
 * Views must use {@link #newBanner()} / {@link #newIcon()}, which share the cached bitmap.
 */
final class AppInfo {
    /** Largest size artwork is kept at: a bit above the biggest card TJLauncher draws. */
    private static final int BANNER_W = 480, BANNER_H = 270, ICON = 192;

    final String pkg;
    final ComponentName component;
    final String label;
    final boolean leanback;
    final boolean system;
    long usageMs;

    private final Context ctx;
    private final ActivityInfo info;
    private boolean loaded;
    private BitmapDrawable banner, icon;
    private int accent;
    private boolean accentKnown;
    private Bitmap soft;

    AppInfo(Context ctx, ActivityInfo info, String label, boolean leanback, boolean system) {
        this.ctx = ctx.getApplicationContext();
        this.info = info;
        this.pkg = info.packageName;
        this.component = new ComponentName(info.packageName, info.name);
        this.label = label;
        this.leanback = leanback;
        this.system = system;
    }

    private synchronized void load() {
        if (loaded) return;
        PackageManager pm = ctx.getPackageManager();
        try {
            android.content.res.Resources res = pm.getResourcesForApplication(info.applicationInfo);
            if (leanback) {
                int id = info.banner != 0 ? info.banner : info.applicationInfo.banner;
                banner = id != 0 ? fromResource(res, id, BANNER_W, BANNER_H) : null;
            }
            // Only cards without a banner show the icon; skip loading it otherwise.
            if (banner == null) {
                int id = info.getIconResource();
                icon = id != 0 ? fromResource(res, id, ICON, ICON) : null;
                if (icon == null) icon = scaled(info.loadIcon(pm), ICON, ICON);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            // A broken app resource shouldn't take the launcher down.
        }
        loaded = true;
    }

    /**
     * Loads an app's image resource at roughly the size TJLauncher draws it. Bitmap resources are
     * decoded straight to a small size (never full resolution, which can be several MB each);
     * vector and adaptive icons are drawn into a small bitmap.
     */
    private BitmapDrawable fromResource(android.content.res.Resources res, int id, int maxW, int maxH) {
        try {
            android.util.TypedValue tv = new android.util.TypedValue();
            res.getValue(id, tv, true);
            String file = tv.string == null ? "" : tv.string.toString();
            if (file.endsWith(".png") || file.endsWith(".jpg") || file.endsWith(".webp")) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeResource(res, id, o);
                int s = 1;
                while (o.outWidth / (s * 2) >= maxW && o.outHeight / (s * 2) >= maxH) s *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = s;
                o.inScaled = false;
                Bitmap b = BitmapFactory.decodeResource(res, id, o);
                if (b == null) return null;
                if (b.getWidth() > maxW || b.getHeight() > maxH) {
                    float f = Math.min(maxW / (float) b.getWidth(), maxH / (float) b.getHeight());
                    Bitmap sc = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * f), Math.round(b.getHeight() * f), true);
                    if (sc != b) b.recycle();
                    b = sc;
                }
                return new BitmapDrawable(ctx.getResources(), b);
            }
            return scaled(res.getDrawable(id, null), maxW, maxH);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Renders {@code d} into a bitmap no larger than needed, keeping its aspect ratio. */
    private BitmapDrawable scaled(Drawable d, int maxW, int maxH) {
        if (d == null) return null;
        int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
        if (w <= 0 || h <= 0) { w = maxW; h = maxH; }
        float s = Math.min(1f, Math.min(maxW / (float) w, maxH / (float) h));
        int bw = Math.max(1, Math.round(w * s)), bh = Math.max(1, Math.round(h * s));
        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Drawable c = Ui.copy(d);
        c.setBounds(0, 0, bw, bh);
        c.draw(new Canvas(bmp));
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    boolean hasBanner() {
        load();
        return banner != null;
    }

    Drawable newBanner() {
        load();
        return banner == null ? null : new BitmapDrawable(ctx.getResources(), banner.getBitmap());
    }

    Drawable newIcon() {
        load();
        if (icon == null && banner != null) {
            // Icon wasn't needed for the card; load it now (e.g. for a list).
            try {
                android.content.res.Resources res = ctx.getPackageManager().getResourcesForApplication(info.applicationInfo);
                int id = info.getIconResource();
                icon = id != 0 ? fromResource(res, id, ICON, ICON) : null;
            } catch (Exception ignored) {}
        }
        return icon == null ? null : new BitmapDrawable(ctx.getResources(), icon.getBitmap());
    }

    synchronized int accent() {
        if (!accentKnown) {
            load();
            accent = Ui.accentOf(banner != null ? banner : icon);
            accentKnown = true;
        }
        return accent;
    }

    synchronized Bitmap soft() {
        if (soft == null) {
            load();
            soft = Ui.soft(banner != null ? banner : icon, accent());
        }
        return soft;
    }

    /**
     * Drops the cached artwork; it's reloaded the next time it's needed. Views that still show
     * it keep their own reference, so this is safe to call at any time. The accent colour is
     * tiny and stays.
     */
    synchronized void release() {
        banner = null;
        icon = null;
        soft = null;
        loaded = false;
    }
}
