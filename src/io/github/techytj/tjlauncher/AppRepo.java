package io.github.techytj.tjlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Installed, launchable apps (TV apps first, phone-style apps as a fallback), cached in memory. */
final class AppRepo {
    private static List<AppInfo> cache;
    private static int version;
    private static long usageAt;

    private AppRepo() {}

    static synchronized List<AppInfo> all(Context c) {
        if (cache == null) {
            cache = load(c.getApplicationContext());
            version++;
        }
        return cache;
    }

    /** Bumps whenever the app list is reloaded, so screens know to rebuild. */
    static synchronized int version() { return version; }

    static synchronized void invalidate() { cache = null; }

    static AppInfo find(Context c, String pkg) {
        for (AppInfo a : all(c)) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    /** Drops cached artwork for every app except {@code keep}; it's reloaded when next shown. */
    static synchronized void trimArtwork(java.util.Collection<String> keep) {
        if (cache == null) return;
        for (AppInfo a : cache) if (keep == null || !keep.contains(a.pkg)) a.release();
    }

    /** Re-reads usage time, at most every five minutes (30 days of stats isn't a cheap query). */
    static synchronized void refreshUsage(Context c) {
        if (cache == null || System.currentTimeMillis() - usageAt < 5 * 60_000) return;
        Map<String, Long> u = Usage.totals(c);
        for (AppInfo a : cache) {
            Long v = u.get(a.pkg);
            a.usageMs = v == null ? 0 : v;
        }
        usageAt = System.currentTimeMillis();
    }

    static List<AppInfo> byUsage(Context c) {
        List<AppInfo> l = new ArrayList<>(all(c));
        Collections.sort(l, (a, b) -> Long.compare(b.usageMs, a.usageMs));
        return l;
    }

    /** 1-based rank by usage, or 0 when the app has not really been used. */
    static int rank(Context c, AppInfo app) {
        if (app.usageMs < 60_000) return 0;
        int r = 1;
        for (AppInfo a : all(c)) if (a.usageMs > app.usageMs) r++;
        return r;
    }

    private static List<AppInfo> load(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, AppInfo> map = new LinkedHashMap<>();
        Map<String, Long> usage = Usage.totals(c);
        collect(c, pm, map, usage, Intent.CATEGORY_LEANBACK_LAUNCHER, true);
        collect(c, pm, map, usage, Intent.CATEGORY_LAUNCHER, false);
        List<AppInfo> list = new ArrayList<>(map.values());
        Collator col = Collator.getInstance();
        Collections.sort(list, (a, b) -> col.compare(a.label, b.label));
        usageAt = System.currentTimeMillis();
        return list;
    }

    private static void collect(Context c, PackageManager pm, Map<String, AppInfo> map,
                                Map<String, Long> usage, String category, boolean leanback) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || map.containsKey(pkg)) continue;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            String label = String.valueOf(ri.loadLabel(pm)).trim();
            boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            // Artwork isn't loaded here: only when a screen shows the app (see AppInfo).
            AppInfo app = new AppInfo(c, ri.activityInfo, label, leanback, system);
            Long u = usage.get(pkg);
            app.usageMs = u == null ? 0 : u;
            map.put(pkg, app);
        }
    }
}
