package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Software updates, the same way the TechyTJ games do it: Settings → Updates checks the
 * newest GitHub release, and "Update now" downloads its APK, refuses it unless it matches
 * the release's SHA256SUMS file, then hands it to Android's installer (which asks you to
 * confirm). Nothing is sent except the requests themselves.
 */
final class Updater {
    static final String REPO = "techytj/tjlauncher";
    static final String PAGE = "https://github.com/" + REPO + "/releases/latest";

    enum Phase { IDLE, CHECKING, LATEST, FOUND, DOWNLOADING, INSTALLING, FAILED }

    interface Listener { void changed(); }

    private static Phase phase = Phase.IDLE;
    private static String newer, notes, apkUrl, apkName, sumsUrl, error;
    private static long size, got;
    private static volatile boolean cancel;
    private static Listener listener;

    private Updater() {}

    static synchronized Phase phase() { return phase; }
    static synchronized String newer() { return newer; }
    static synchronized String notes() { return notes; }
    static synchronized String error() { return error; }
    static synchronized long size() { return size; }
    static synchronized long got() { return got; }
    static synchronized boolean busy() { return phase == Phase.CHECKING || phase == Phase.DOWNLOADING || phase == Phase.INSTALLING; }

    /** Who to tell (on the UI thread) when the phase or progress changes; null to stop. */
    static synchronized void listen(Listener l) { listener = l; }

    private static void set(Phase p) {
        synchronized (Updater.class) { phase = p; }
        Bg.ui(() -> {
            Listener l;
            synchronized (Updater.class) { l = listener; }
            if (l != null) l.changed();
        });
    }

    private static void fail(String msg) {
        synchronized (Updater.class) { error = msg; }
        set(Phase.FAILED);
    }

    static String current(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Back to idle after the card is closed (a found update is remembered for the tile). */
    static synchronized void dismiss() {
        if (!busy()) phase = Phase.IDLE;
    }

    static void cancel() { cancel = true; }

    // ---------------------------------------------------------------- check

    static void check(Context c) {
        synchronized (Updater.class) {
            if (busy()) return;
            error = null;
        }
        set(Phase.CHECKING);
        String cur = current(c);
        new Thread(() -> {
            try {
                JSONObject r = new JSONObject(new String(get(api("releases/latest"), 1 << 20), "UTF-8"));
                String tag = r.optString("tag_name", "");
                String ver = tag.startsWith("v") ? tag.substring(1) : tag;
                String apk = null, apkN = null, sums = null;
                long sz = 0;
                JSONArray a = r.optJSONArray("assets");
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject f = a.getJSONObject(i);
                    String n = f.optString("name");
                    if (n.endsWith(".apk") && n.startsWith("tjlauncher")) {
                        apk = f.optString("browser_download_url");
                        apkN = n;
                        sz = f.optLong("size");
                    } else if (n.equals("SHA256SUMS-" + ver + ".txt")) {
                        sums = f.optString("browser_download_url");
                    }
                }
                if (!isNewer(ver, cur)) {
                    set(Phase.LATEST);
                    return;
                }
                synchronized (Updater.class) {
                    newer = ver;
                    notes = plain(r.optString("body", ""));
                    apkUrl = apk;
                    apkName = apkN;
                    sumsUrl = sums;
                    size = sz;
                }
                set(Phase.FOUND);
            } catch (Exception e) {
                fail(netErr(e));
            }
        }, "tj-update").start();
    }

    /** Can this release be installed from here (an APK and its checksum file are attached)? */
    static synchronized boolean installable() { return apkUrl != null && sumsUrl != null; }

    // ---------------------------------------------------------------- install

    static void install(Activity a) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            // Android asks once whether TJLauncher may install apps; TVs often hide this
            // screen, so say how to allow it either way.
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()));
            if (!Nav.startAny(a, i)) {
                fail("Allow TJLauncher to install updates: Settings → Apps → Special app access → "
                        + "Install unknown apps → TJLauncher, then try again.");
            } else {
                Nav.longToast(a, "Turn on “Allow from this source”, then press Back and choose Update now again");
            }
            return;
        }
        String url, name, sums, ver;
        synchronized (Updater.class) {
            if (busy() || apkUrl == null) return;
            url = apkUrl;
            name = apkName;
            sums = sumsUrl;
            ver = newer;
            got = 0;
            error = null;
        }
        cancel = false;
        Context app = a.getApplicationContext();
        set(Phase.DOWNLOADING);
        new Thread(() -> {
            File dir = new File(app.getCacheDir(), "updates");
            File f = new File(dir, name);
            try {
                if (sums == null) throw new IOException("This release has no checksum file, so it can't be checked. Use the download page.");
                String want = expectedHash(new String(get(sums, 1 << 16), "UTF-8"), name);
                if (want == null) throw new IOException(name + " isn't listed in the release's checksums, so it won't be installed.");
                dir.mkdirs();
                for (File old : dir.listFiles()) old.delete();
                String have = download(url, f);
                if (have == null) {
                    f.delete();
                    set(Phase.FOUND);
                    return;
                }
                if (!have.equalsIgnoreCase(want)) {
                    f.delete();
                    throw new IOException("The download didn't match its checksum, so it was thrown away. Try again.");
                }
                set(Phase.INSTALLING);
                session(app, f, ver);
            } catch (Exception e) {
                f.delete();
                fail(netErr(e));
            }
        }, "tj-update").start();
    }

    /** Streams the APK to disk, returning its SHA-256 (hex), or null if cancelled. */
    private static String download(String url, File to) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        HttpURLConnection h = open(url);
        long total = h.getContentLengthLong();
        if (total > 0) synchronized (Updater.class) { size = total; }
        long last = 0;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            long sum = 0;
            while ((n = in.read(buf)) > 0) {
                if (cancel) return null;
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                sum += n;
                synchronized (Updater.class) { got = sum; }
                long now = System.currentTimeMillis();
                if (now - last > 150) {
                    last = now;
                    set(Phase.DOWNLOADING);
                }
            }
        } finally {
            h.disconnect();
        }
        return hex(md.digest());
    }

    /** Hands the checked APK to Android's installer; it shows its own confirm screen. */
    private static void session(Context c, File apk, String ver) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(apk.length());
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("tjlauncher.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 /* FLAG_MUTABLE */ : 0);
            Intent done = new Intent(c, Result.class).putExtra("ver", ver);
            s.commit(PendingIntent.getBroadcast(c, id, done, flags).getIntentSender());
        }
    }

    /** The installer's answer: show its confirm screen, or report why it refused. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(confirm);
                }
            } else if (st == PackageInstaller.STATUS_SUCCESS) {
                set(Phase.IDLE);
            } else {
                String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                fail(st == PackageInstaller.STATUS_FAILURE_ABORTED ? "The update was cancelled."
                        : st == PackageInstaller.STATUS_FAILURE_CONFLICT || st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                        ? "Android wouldn't install it over this copy (it was signed with a different key). "
                          + "Uninstall TJLauncher and install the new version from the download page."
                        : "Android couldn't install the update" + (m == null ? "." : ": " + m));
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    static boolean isNewer(String a, String b) {
        int[] x = parse(a), y = parse(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static int[] parse(String v) {
        String[] s = v.replaceAll("[^0-9.]", "").split("\\.");
        int[] r = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            try { r[i] = Integer.parseInt(s[i]); } catch (NumberFormatException e) { r[i] = 0; }
        }
        return r;
    }

    /** The hash listed for {@code name} in a sha256sum file, or null. */
    static String expectedHash(String sums, String name) {
        for (String line : sums.split("\n")) {
            String[] p = line.trim().split("\\s+\\*?", 2);
            if (p.length == 2 && p[1].trim().equals(name) && p[0].matches("[0-9a-fA-F]{64}")) return p[0];
        }
        return null;
    }

    private static String plain(String md) {
        return md.replaceAll("(?m)^#+\\s*", "").replace("**", "").replace("`", "").trim();
    }

    private static String api(String path) { return "https://api.github.com/repos/" + REPO + "/" + path; }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "TJLauncher-updater");
        h.setRequestProperty("Accept", url.contains("api.github.com") ? "application/vnd.github+json" : "*/*");
        int code = h.getResponseCode();
        if (code == 404) throw new IOException("No releases found.");
        if (code == 403 || code == 429) throw new IOException("GitHub is busy (rate limit). Try again in a few minutes.");
        if (code / 100 != 2) throw new IOException("GitHub answered " + code + ".");
        return h;
    }

    private static byte[] get(String url, int max) throws IOException {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
                if (b.size() > max) throw new IOException("Unexpectedly large reply.");
            }
            return b.toByteArray();
        } finally {
            h.disconnect();
        }
    }

    private static String netErr(Exception e) {
        if (e instanceof java.net.UnknownHostException) return "No internet connection (couldn't reach GitHub).";
        if (e instanceof java.net.SocketTimeoutException) return "GitHub didn't answer in time. Try again.";
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    private static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte x : d) s.append(String.format("%02x", x));
        return s.toString();
    }
}
