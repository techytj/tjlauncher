package io.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.text.format.DateFormat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Home screen contents and launcher options. */
final class Prefs {
    private static final String FAV = "favorites";
    private static final int SEED_COUNT = 8;

    /** Never auto-pinned: reachable elsewhere in Lumen already. */
    private static final List<String> EXCLUDE = Arrays.asList(
            "com.android.tv.settings", "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx");

    /** Popular TV apps, used to top up the Home row on first run. */
    private static final List<String> DEFAULTS = Arrays.asList(
            "org.jellyfin.androidtv", "com.google.android.youtube.tv", "com.netflix.ninja",
            "com.disney.disneyplus", "ca.bellmedia.cravetv", "com.amazon.amazonvideo.livingroom",
            "com.apple.atve.androidtv.appletv", "com.plexapp.android", "org.xbmc.kodi",
            "com.nvidia.tegrazone3", "com.spotify.tv.android", "tv.pluto.android");

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("lumen", Context.MODE_PRIVATE);
    }

    static List<String> favoritePkgs(Context c) {
        SharedPreferences p = sp(c);
        if (!p.contains(FAV)) {
            List<String> seed = seed(c);
            setFavoritePkgs(c, seed);
            return seed;
        }
        List<String> out = new ArrayList<>();
        for (String s : p.getString(FAV, "").split(",")) if (!s.isEmpty()) out.add(s);
        return out;
    }

    static void setFavoritePkgs(Context c, List<String> pkgs) {
        sp(c).edit().putString(FAV, TextUtils.join(",", pkgs)).apply();
    }

    static void saveOrder(Context c, List<AppInfo> apps) {
        List<String> pkgs = new ArrayList<>();
        for (AppInfo a : apps) pkgs.add(a.pkg);
        // Keep pinned apps that are temporarily missing (e.g. mid-update) at the end.
        for (String p : favoritePkgs(c)) if (!pkgs.contains(p)) pkgs.add(p);
        setFavoritePkgs(c, pkgs);
    }

    /** Home row apps in display order. */
    static List<AppInfo> favorites(Context c) {
        List<AppInfo> out = new ArrayList<>();
        for (String p : favoritePkgs(c)) {
            AppInfo a = AppRepo.find(c, p);
            if (a != null) out.add(a);
        }
        if (sortByUsage(c)) Collections.sort(out, (a, b) -> Long.compare(b.usageMs, a.usageMs));
        return out;
    }

    static boolean isFavorite(Context c, String pkg) {
        return favoritePkgs(c).contains(pkg);
    }

    static void add(Context c, String pkg) {
        List<String> l = favoritePkgs(c);
        if (!l.contains(pkg)) {
            l.add(pkg);
            setFavoritePkgs(c, l);
        }
    }

    static void remove(Context c, String pkg) {
        List<String> l = favoritePkgs(c);
        if (l.remove(pkg)) setFavoritePkgs(c, l);
    }

    static void rebuildFromUsage(Context c) {
        setFavoritePkgs(c, seed(c));
    }

    /** Most-used apps first, then well-known TV apps that are installed. */
    static List<String> seed(Context c) {
        List<String> out = new ArrayList<>();
        for (AppInfo a : AppRepo.byUsage(c)) {
            if (a.usageMs < 60_000 || out.size() >= SEED_COUNT) break;
            if (!EXCLUDE.contains(a.pkg)) out.add(a.pkg);
        }
        for (String p : DEFAULTS) {
            if (out.size() >= SEED_COUNT) break;
            if (!out.contains(p) && AppRepo.find(c, p) != null) out.add(p);
        }
        return out;
    }

    static boolean sortByUsage(Context c) { return sp(c).getBoolean("sort_usage", false); }

    static void setSortByUsage(Context c, boolean v) { sp(c).edit().putBoolean("sort_usage", v).apply(); }

    static boolean clock24(Context c) { return sp(c).getBoolean("clock24", DateFormat.is24HourFormat(c)); }

    static void setClock24(Context c, boolean v) { sp(c).edit().putBoolean("clock24", v).apply(); }
}
