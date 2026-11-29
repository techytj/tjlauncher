package io.lumen.tv;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

/** One launchable app. Artwork is shared; views must use {@link #newBanner()} / {@link #newIcon()}. */
final class AppInfo {
    final String pkg;
    final ComponentName component;
    final String label;
    final boolean leanback;
    final boolean system;
    final Drawable banner;
    final Drawable icon;
    final int accent;
    long usageMs;
    private Bitmap soft;

    AppInfo(String pkg, ComponentName component, String label, boolean leanback, boolean system,
            Drawable banner, Drawable icon) {
        this.pkg = pkg;
        this.component = component;
        this.label = label;
        this.leanback = leanback;
        this.system = system;
        this.banner = banner;
        this.icon = icon;
        this.accent = Ui.accentOf(banner != null ? banner : icon);
    }

    Drawable newBanner() { return Ui.copy(banner); }

    Drawable newIcon() { return Ui.copy(icon); }

    Bitmap soft() {
        if (soft == null) soft = Ui.soft(banner != null ? banner : icon, accent);
        return soft;
    }
}
