package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Picture-in-picture helpers. A launcher can't put another app into PiP or move its window:
 * the playing app enters PiP itself (usually when you press Home), and the system owns the
 * PiP window. TJLauncher can tell whether the device supports PiP, which installed apps can use it,
 * and open the system page where PiP is allowed per app.
 */
final class Pip {
    /** ActivityInfo.FLAG_SUPPORTS_PICTURE_IN_PICTURE (hidden in the SDK, stable since Android 7). */
    private static final int FLAG_SUPPORTS_PIP = 0x400000;
    private static final String SETTINGS = "android.settings.PICTURE_IN_PICTURE_SETTINGS";

    private static List<AppInfo> cache;
    private static int cacheVersion = -1;

    private Pip() {}

    static boolean supported(Context c) {
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    /** Installed apps with at least one activity that can go into picture-in-picture. */
    static synchronized List<AppInfo> apps(Context c) {
        if (cache != null && cacheVersion == AppRepo.version()) return cache;
        PackageManager pm = c.getPackageManager();
        List<AppInfo> out = new ArrayList<>();
        for (AppInfo a : AppRepo.all(c)) {
            try {
                PackageInfo pi = pm.getPackageInfo(a.pkg, PackageManager.GET_ACTIVITIES);
                if (pi.activities == null) continue;
                for (ActivityInfo ai : pi.activities) {
                    if ((ai.flags & FLAG_SUPPORTS_PIP) != 0) { out.add(a); break; }
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                // Uninstalled meanwhile, or the package manager balked: just skip it.
            }
        }
        cache = out;
        cacheVersion = AppRepo.version();
        return out;
    }

    /** Opens the system page where picture-in-picture is allowed or blocked per app. */
    static boolean openSettings(Activity a) {
        return Nav.startAny(a, Nav.action(SETTINGS));
    }
}
