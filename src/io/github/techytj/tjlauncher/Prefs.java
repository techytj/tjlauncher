package io.github.techytj.tjlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Home screen contents (one or more named rows of apps) and launcher options. */
final class Prefs {
    private static final String FAV = "favorites";      // Pre-0.2 single row, migrated into ROWS.
    private static final String ROWS = "rows";
    private static final int SEED_COUNT = 10;

    /** Never auto-pinned: reachable elsewhere in TJLauncher already. */
    private static final List<String> EXCLUDE = Arrays.asList(
            "com.android.tv.settings", "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx");

    /** Popular TV apps, used to top up the Home row on first run. */
    private static final List<String> DEFAULTS = Arrays.asList(
            "org.jellyfin.androidtv", "com.google.android.youtube.tv", "com.netflix.ninja",
            "com.disney.disneyplus", "ca.bellmedia.cravetv", "com.amazon.amazonvideo.livingroom",
            "com.apple.atve.androidtv.appletv", "com.plexapp.android", "org.xbmc.kodi",
            "com.nvidia.tegrazone3", "com.spotify.tv.android", "tv.pluto.android");

    /** A named row of apps on Home. */
    static final class Row {
        String name;
        final List<String> pkgs;

        Row(String name, List<String> pkgs) {
            this.name = name;
            this.pkgs = pkgs;
        }
    }

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("tjlauncher", Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- rows

    static List<Row> rows(Context c) {
        SharedPreferences p = sp(c);
        List<Row> out = new ArrayList<>();
        String json = p.getString(ROWS, null);
        if (json != null) {
            try {
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    JSONArray ps = o.getJSONArray("apps");
                    List<String> l = new ArrayList<>();
                    for (int j = 0; j < ps.length(); j++) l.add(ps.getString(j));
                    out.add(new Row(o.getString("name"), l));
                }
            } catch (JSONException ignored) {
                out.clear();
            }
        }
        if (out.isEmpty()) {
            List<String> first = new ArrayList<>();
            if (p.contains(FAV)) {
                for (String s : p.getString(FAV, "").split(",")) if (!s.isEmpty()) first.add(s);
            } else {
                first = seed(c);
            }
            out.add(new Row("Your apps", first));
            saveRows(c, out);
        }
        return out;
    }

    static void saveRows(Context c, List<Row> rows) {
        JSONArray a = new JSONArray();
        try {
            for (Row r : rows) {
                JSONObject o = new JSONObject();
                o.put("name", r.name);
                o.put("apps", new JSONArray(r.pkgs));
                a.put(o);
            }
        } catch (JSONException ignored) {
            return;
        }
        sp(c).edit().putString(ROWS, a.toString()).apply();
    }

    /** Apps of one row in display order (installed ones only). */
    static List<AppInfo> rowApps(Context c, Row r) {
        List<AppInfo> out = new ArrayList<>();
        for (String p : r.pkgs) {
            AppInfo a = AppRepo.find(c, p);
            if (a != null) out.add(a);
        }
        if (sortByUsage(c)) Collections.sort(out, (x, y) -> Long.compare(y.usageMs, x.usageMs));
        return out;
    }

    /** Every app on Home, across all rows, in order. */
    static List<String> favoritePkgs(Context c) {
        List<String> out = new ArrayList<>();
        for (Row r : rows(c)) for (String p : r.pkgs) if (!out.contains(p)) out.add(p);
        return out;
    }

    static List<AppInfo> favorites(Context c) {
        List<AppInfo> out = new ArrayList<>();
        for (String p : favoritePkgs(c)) {
            AppInfo a = AppRepo.find(c, p);
            if (a != null) out.add(a);
        }
        if (sortByUsage(c)) Collections.sort(out, (x, y) -> Long.compare(y.usageMs, x.usageMs));
        return out;
    }

    /** Index of the row holding {@code pkg}, or -1. */
    static int rowOf(Context c, String pkg) {
        List<Row> rows = rows(c);
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).pkgs.contains(pkg)) return i;
        return -1;
    }

    /** Saves a row's new order, keeping pinned apps that are temporarily missing at the end. */
    static void saveOrder(Context c, int row, List<AppInfo> apps) {
        List<Row> rows = rows(c);
        if (row < 0 || row >= rows.size()) return;
        List<String> pkgs = new ArrayList<>();
        for (AppInfo a : apps) pkgs.add(a.pkg);
        for (String p : rows.get(row).pkgs) if (!pkgs.contains(p)) pkgs.add(p);
        rows.get(row).pkgs.clear();
        rows.get(row).pkgs.addAll(pkgs);
        saveRows(c, rows);
    }

    /**
     * Saves every row at once after apps were moved between rows. {@code shown} is each row's
     * apps in display order; pinned apps that are temporarily missing stay in their row, at the end.
     */
    static void saveLayout(Context c, List<List<AppInfo>> shown) {
        List<Row> rows = rows(c);
        List<String> placed = new ArrayList<>();
        for (List<AppInfo> l : shown) for (AppInfo a : l) placed.add(a.pkg);
        for (int i = 0; i < rows.size() && i < shown.size(); i++) {
            List<String> pkgs = new ArrayList<>();
            for (AppInfo a : shown.get(i)) pkgs.add(a.pkg);
            for (String p : rows.get(i).pkgs) if (!placed.contains(p) && !pkgs.contains(p)) pkgs.add(p);
            rows.get(i).pkgs.clear();
            rows.get(i).pkgs.addAll(pkgs);
        }
        saveRows(c, rows);
    }

    /** Saves the order of all Home apps when they're shown as one list (single-row layouts). */
    static void saveOrder(Context c, List<AppInfo> apps) {
        if (rows(c).size() == 1) saveOrder(c, 0, apps);
    }

    static boolean isFavorite(Context c, String pkg) {
        return rowOf(c, pkg) >= 0;
    }

    static void add(Context c, String pkg) {
        add(c, pkg, 0);
    }

    static void add(Context c, String pkg, int row) {
        List<Row> rows = rows(c);
        for (Row r : rows) r.pkgs.remove(pkg);
        rows.get(Math.max(0, Math.min(row, rows.size() - 1))).pkgs.add(pkg);
        saveRows(c, rows);
    }

    static void remove(Context c, String pkg) {
        List<Row> rows = rows(c);
        boolean changed = false;
        for (Row r : rows) changed |= r.pkgs.remove(pkg);
        if (changed) saveRows(c, rows);
    }

    static void addRow(Context c, String name) {
        List<Row> rows = rows(c);
        rows.add(new Row(name, new ArrayList<>()));
        saveRows(c, rows);
    }

    static void renameRow(Context c, int i, String name) {
        List<Row> rows = rows(c);
        rows.get(i).name = name;
        saveRows(c, rows);
    }

    static void moveRow(Context c, int i, int d) {
        List<Row> rows = rows(c);
        int j = i + d;
        if (j < 0 || j >= rows.size()) return;
        rows.add(j, rows.remove(i));
        saveRows(c, rows);
    }

    /** Deletes a row; its apps move to the first remaining row. The last row can't be deleted. */
    static void deleteRow(Context c, int i) {
        List<Row> rows = rows(c);
        if (rows.size() < 2) return;
        Row gone = rows.remove(i);
        for (String p : gone.pkgs) if (!rows.get(0).pkgs.contains(p)) rows.get(0).pkgs.add(p);
        saveRows(c, rows);
    }

    static void rebuildFromUsage(Context c) {
        List<Row> rows = rows(c);
        List<String> seed = seed(c);
        for (Row r : rows) r.pkgs.clear();
        rows.get(0).pkgs.addAll(seed);
        saveRows(c, rows);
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

    // ---------------------------------------------------------------- options

    static boolean sortByUsage(Context c) { return sp(c).getBoolean("sort_usage", false); }

    static void setSortByUsage(Context c, boolean v) { sp(c).edit().putBoolean("sort_usage", v).apply(); }

    static boolean clock24(Context c) { return sp(c).getBoolean("clock24", DateFormat.is24HourFormat(c)); }

    static void setClock24(Context c, boolean v) { sp(c).edit().putBoolean("clock24", v).apply(); }

    /** Home background picture by file name, "" for none, null if never chosen (use the first one). */
    static String background(Context c) { return sp(c).getString("background", null); }

    static void setBackground(Context c, String name) { sp(c).edit().putString("background", name).apply(); }

    /** App opened automatically ("" for none), and when: at start-up and/or on waking. */
    static String startupPkg(Context c) { return sp(c).getString("startup_pkg", ""); }

    static boolean startupOnBoot(Context c) { return sp(c).getBoolean("startup_boot", true); }

    static boolean startupOnWake(Context c) { return sp(c).getBoolean("startup_wake", false); }

    static void setStartup(Context c, String pkg, boolean boot, boolean wake) {
        sp(c).edit().putString("startup_pkg", pkg == null ? "" : pkg)
                .putBoolean("startup_boot", boot).putBoolean("startup_wake", wake).apply();
    }

    static boolean showAudioPopup(Context c) { return sp(c).getBoolean("audio_popup", false); }

    static void setShowAudioPopup(Context c, boolean v) { sp(c).edit().putBoolean("audio_popup", v).apply(); }

    static String join(List<String> l) { return TextUtils.join(",", l); }
}
