package io.github.techytj.tjlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A tiny Jellyfin client: sign in with Quick Connect, read "Continue watching",
 * fetch small thumbnails, and open an item in the Jellyfin app. Plain HttpURLConnection, no
 * libraries. All network calls must run off the UI thread (see {@link Bg}).
 */
final class Jellyfin {
    static final String APP = "org.jellyfin.androidtv";
    private static final String APP_STARTUP = "org.jellyfin.androidtv.ui.startup.StartupActivity";
    private static final int TIMEOUT = 6000;

    /** One item on a Jellyfin row. */
    static final class Item {
        String id, title, subtitle, imageUrl;
        double progress;      // 0..1, how much has been watched
        long remainingMs;
    }

    static final class Lists {
        final List<Item> resume = new ArrayList<>();

        /** Same items with the same progress: nothing on Home needs to change. */
        boolean sameAs(Lists o) {
            if (o == null || o.resume.size() != resume.size()) return false;
            for (int i = 0; i < resume.size(); i++) {
                Item a = resume.get(i), b = o.resume.get(i);
                if (!a.id.equals(b.id) || Math.abs(a.progress - b.progress) > 0.005) return false;
            }
            return true;
        }
    }

    /** A few decoded thumbnails, so Home rebuilds don't download and decode them again. */
    private static final android.util.LruCache<String, Bitmap> THUMBS = new android.util.LruCache<String, Bitmap>(3 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    static Bitmap cachedImage(String url) { return url == null ? null : THUMBS.get(url); }

    static void trim() { THUMBS.evictAll(); }

    private Jellyfin() {}

    // ---------------------------------------------------------------- settings

    private static SharedPreferences sp(Context c) { return Prefs.sp(c); }

    static String server(Context c) { return sp(c).getString("jf_server", ""); }
    static String token(Context c) { return sp(c).getString("jf_token", ""); }
    static String userId(Context c) { return sp(c).getString("jf_user", ""); }
    static String userName(Context c) { return sp(c).getString("jf_user_name", ""); }

    static boolean signedIn(Context c) { return !token(c).isEmpty() && !userId(c).isEmpty() && !server(c).isEmpty(); }

    static boolean enabled(Context c) { return signedIn(c) && sp(c).getBoolean("jf_rows", true); }

    static void setRowsShown(Context c, boolean v) { sp(c).edit().putBoolean("jf_rows", v).apply(); }

    static void signOut(Context c) {
        sp(c).edit().remove("jf_token").remove("jf_user").remove("jf_user_name").apply();
    }

    /** Normalises what the user typed: adds http:// and strips a trailing slash. */
    static String normalise(String url) {
        String u = url.trim();
        if (u.isEmpty()) return u;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private static String deviceId(Context c) {
        String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        return "tjlauncher-" + (id == null ? "tv" : id);
    }

    private static String auth(Context c, String token) {
        String dev = Build.MODEL.replace("\"", "");
        String h = "MediaBrowser Client=\"TJLauncher\", Device=\"" + dev + "\", DeviceId=\"" + deviceId(c)
                + "\", Version=\"1.0\"";
        return token == null || token.isEmpty() ? h : h + ", Token=\"" + token + "\"";
    }

    // ---------------------------------------------------------------- http

    private static String http(Context c, String method, String url, String body, String token) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(TIMEOUT);
            h.setReadTimeout(TIMEOUT);
            h.setRequestMethod(method);
            h.setRequestProperty("Authorization", auth(c, token));
            h.setRequestProperty("Accept", "application/json");
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = h.getResponseCode();
            if (code >= 400) throw new IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) { return read(in); }
        } finally {
            h.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        return new String(bytes(in), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    // ---------------------------------------------------------------- discovery

    /**
     * Finds Jellyfin servers on the local network (Jellyfin answers a UDP broadcast on port 7359).
     * Returns working addresses with their names, as "address\tname". Takes about two seconds.
     */
    static List<String> discover(Context c) {
        List<String> out = new ArrayList<>();
        try (java.net.DatagramSocket sock = new java.net.DatagramSocket()) {
            sock.setBroadcast(true);
            sock.setSoTimeout(1500);
            byte[] msg = "Who is JellyfinServer?".getBytes(StandardCharsets.UTF_8);
            sock.send(new java.net.DatagramPacket(msg, msg.length,
                    java.net.InetAddress.getByName("255.255.255.255"), 7359));
            byte[] buf = new byte[2048];
            long until = System.currentTimeMillis() + 1800;
            while (System.currentTimeMillis() < until) {
                java.net.DatagramPacket p = new java.net.DatagramPacket(buf, buf.length);
                try { sock.receive(p); } catch (java.net.SocketTimeoutException e) { break; }
                try {
                    JSONObject o = new JSONObject(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8));
                    String addr = normalise(o.optString("Address"));
                    String name = o.optString("Name", "Jellyfin");
                    // The advertised address can be a container-internal one; try it, then the sender's IP.
                    List<String> tries = new ArrayList<>();
                    tries.add(addr);
                    try {
                        URL u = new URL(addr);
                        int port = u.getPort() > 0 ? u.getPort() : 8096;
                        tries.add(u.getProtocol() + "://" + p.getAddress().getHostAddress() + ":" + port);
                    } catch (Exception ignored) {}
                    for (String t : tries) {
                        if (t.isEmpty() || contains(out, t)) continue;
                        try { serverName(c, t); out.add(t + "\t" + name); break; } catch (IOException ignored) {}
                    }
                } catch (org.json.JSONException ignored) {
                    // Not a Jellyfin reply.
                }
            }
        } catch (IOException ignored) {
            // No network or broadcasts blocked: the user can type the address.
        }
        return out;
    }

    private static boolean contains(List<String> l, String addr) {
        for (String s : l) if (s.startsWith(addr + "\t")) return true;
        return false;
    }

    // ---------------------------------------------------------------- quick connect

    /** Checks the address answers as a Jellyfin server; returns its name. */
    static String serverName(Context c, String server) throws IOException {
        try {
            JSONObject o = new JSONObject(http(c, "GET", server + "/System/Info/Public", null, null));
            return o.optString("ServerName", "Jellyfin");
        } catch (org.json.JSONException e) {
            throw new IOException("Not a Jellyfin server");
        }
    }

    /** Starts Quick Connect; returns {secret, code}. */
    static String[] quickConnectStart(Context c, String server) throws IOException {
        try {
            JSONObject o = new JSONObject(http(c, "POST", server + "/QuickConnect/Initiate", null, null));
            return new String[]{o.getString("Secret"), o.getString("Code")};
        } catch (org.json.JSONException e) {
            throw new IOException("Quick Connect isn't enabled on this server");
        }
    }

    /** True once the user has approved the code in Jellyfin; then signs in and saves the token. */
    static boolean quickConnectPoll(Context c, String server, String secret) throws IOException {
        try {
            JSONObject s = new JSONObject(http(c, "GET", server + "/QuickConnect/Connect?secret=" + secret, null, null));
            if (!s.optBoolean("Authenticated", false)) return false;
            JSONObject a = new JSONObject(http(c, "POST", server + "/Users/AuthenticateWithQuickConnect",
                    new JSONObject().put("Secret", secret).toString(), null));
            JSONObject user = a.getJSONObject("User");
            sp(c).edit().putString("jf_server", server).putString("jf_token", a.getString("AccessToken"))
                    .putString("jf_user", user.getString("Id")).putString("jf_user_name", user.optString("Name"))
                    .putBoolean("jf_rows", true).apply();
            return true;
        } catch (org.json.JSONException e) {
            throw new IOException("Unexpected answer from the server");
        }
    }

    // ---------------------------------------------------------------- rows

    private static final String FIELDS = "&Fields=PrimaryImageAspectRatio&EnableImageTypes=Thumb,Backdrop,Primary"
            + "&ImageTypeLimit=1&EnableUserData=true";

    static Lists fetch(Context c, int limit) throws IOException {
        String s = server(c), t = token(c), u = userId(c);
        Lists out = new Lists();
        String resume;
        try {
            resume = http(c, "GET", s + "/UserItems/Resume?userId=" + u + "&Limit=" + limit
                    + "&MediaTypes=Video" + FIELDS, null, t);
        } catch (IOException e) {
            // Servers before 10.9 only have the older route.
            resume = http(c, "GET", s + "/Users/" + u + "/Items/Resume?Limit=" + limit
                    + "&MediaTypes=Video" + FIELDS, null, t);
        }
        parse(c, resume, out.resume);
        return out;
    }

    private static void parse(Context c, String json, List<Item> into) {
        try {
            JSONArray items = new JSONObject(json).getJSONArray("Items");
            for (int i = 0; i < items.length(); i++) into.add(item(c, items.getJSONObject(i)));
        } catch (org.json.JSONException ignored) {
            // Leave the row empty rather than failing Home.
        }
    }

    private static Item item(Context c, JSONObject o) {
        Item it = new Item();
        it.id = o.optString("Id");
        String type = o.optString("Type");
        if ("Episode".equals(type)) {
            it.title = o.optString("SeriesName", o.optString("Name"));
            int sn = o.optInt("ParentIndexNumber", -1), en = o.optInt("IndexNumber", -1);
            String num = sn >= 0 && en >= 0 ? "S" + sn + ":E" + en + " · " : "";
            it.subtitle = num + o.optString("Name");
        } else {
            it.title = o.optString("Name");
            int y = o.optInt("ProductionYear", 0);
            it.subtitle = y > 0 ? String.valueOf(y) : "";
        }
        JSONObject ud = o.optJSONObject("UserData");
        long ticks = o.optLong("RunTimeTicks", 0);
        if (ud != null) {
            it.progress = Math.max(0, Math.min(1, ud.optDouble("PlayedPercentage", 0) / 100.0));
            long pos = ud.optLong("PlaybackPositionTicks", 0);
            if (ticks > 0) it.remainingMs = Math.max(0, (ticks - pos) / 10_000);
        }
        it.imageUrl = imageUrl(c, o);
        return it;
    }

    /** A landscape image, small: the item's thumb, its series' thumb, a backdrop, or the poster. */
    private static String imageUrl(Context c, JSONObject o) {
        String base = server(c);
        String q = "?maxWidth=400&quality=80";
        JSONObject tags = o.optJSONObject("ImageTags");
        if (tags != null && tags.has("Thumb")) return base + "/Items/" + o.optString("Id") + "/Images/Thumb" + q;
        if (o.has("ParentThumbItemId")) return base + "/Items/" + o.optString("ParentThumbItemId") + "/Images/Thumb" + q;
        JSONArray bd = o.optJSONArray("BackdropImageTags");
        if (bd != null && bd.length() > 0) return base + "/Items/" + o.optString("Id") + "/Images/Backdrop" + q;
        if (o.has("ParentBackdropItemId")) return base + "/Items/" + o.optString("ParentBackdropItemId") + "/Images/Backdrop" + q;
        return base + "/Items/" + o.optString("Id") + "/Images/Primary" + q;
    }

    /** Downloads a thumbnail, decoded at no more than {@code maxW} pixels wide. */
    static Bitmap image(Context c, String url, int maxW) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(TIMEOUT);
            h.setReadTimeout(TIMEOUT);
            h.setRequestProperty("Authorization", auth(c, token(c)));
            try (InputStream in = h.getInputStream()) {
                Bitmap b = decode(bytes(in), maxW);
                if (b != null) THUMBS.put(url, b);
                return b;
            } finally {
                h.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Bitmap decode(byte[] data, int maxW) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int s = 1;
        while (o.outWidth / (s * 2) >= maxW) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        o.inPreferredConfig = Bitmap.Config.RGB_565; // Photos: half the memory, no visible loss.
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    // ---------------------------------------------------------------- changes

    /** Takes an item off Continue watching by clearing its saved position (watched state unchanged). */
    static void removeFromResume(Context c, String itemId) throws IOException {
        try {
            http(c, "POST", server(c) + "/UserItems/" + itemId + "/UserData?userId=" + userId(c),
                    new JSONObject().put("PlaybackPositionTicks", 0).toString(), token(c));
        } catch (org.json.JSONException e) {
            throw new IOException(e.getMessage());
        }
    }

    /** Marks an item as watched (which also takes it off Continue watching). */
    static void markWatched(Context c, String itemId) throws IOException {
        http(c, "POST", server(c) + "/UserPlayedItems/" + itemId + "?userId=" + userId(c), null, token(c));
    }

    // ---------------------------------------------------------------- open

    static boolean appInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(APP, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Opens the item's page in the Jellyfin app (the same way Jellyfin's own home-screen rows do). */
    static Intent openIntent(String itemId) {
        return new Intent(Intent.ACTION_VIEW)
                .setClassName(APP, APP_STARTUP)
                .putExtra("ItemId", itemId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }
}
