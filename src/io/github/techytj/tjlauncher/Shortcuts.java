package io.github.techytj.tjlauncher;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Remote shortcuts: a button + gesture (press, double press, long press) that opens an app.
 * Handled everywhere by the TJLauncher accessibility service when it's on, otherwise only while
 * TJLauncher is on screen.
 *
 * Double and long presses have to hold back the button's first press until the gesture is
 * known. For media keys and Back, TJLauncher can replay that press afterwards so the button still
 * works normally; for other buttons, a shortcut takes the button over.
 */
final class Shortcuts {
    static final int PRESS = 0, DOUBLE = 1, LONG = 2;
    static final String[] GESTURES = {"Press", "Double press", "Long press"};
    private static final long DOUBLE_MS = 350, LONG_MS = 600;

    static final class Shortcut {
        final int key, gesture;
        final String pkg;

        Shortcut(int key, int gesture, String pkg) {
            this.key = key;
            this.gesture = gesture;
            this.pkg = pkg;
        }
    }

    /** Replays a held-back press (or reports it can't). */
    interface Replay { boolean replay(int keyCode); }

    private Shortcuts() {}

    // ---------------------------------------------------------------- storage

    static List<Shortcut> all(Context c) {
        List<Shortcut> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.sp(c).getString("shortcuts", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Shortcut(o.getInt("key"), o.getInt("gesture"), o.getString("pkg")));
            }
        } catch (Exception ignored) {
            // Corrupt list: start over.
        }
        return out;
    }

    static void save(Context c, List<Shortcut> list) {
        JSONArray a = new JSONArray();
        try {
            for (Shortcut s : list) a.put(new JSONObject().put("key", s.key).put("gesture", s.gesture).put("pkg", s.pkg));
        } catch (Exception ignored) {
            return;
        }
        Prefs.sp(c).edit().putString("shortcuts", a.toString()).apply();
        cache = null;
    }

    static void put(Context c, Shortcut s) {
        List<Shortcut> l = all(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).key == s.key && l.get(i).gesture == s.gesture) l.remove(i);
        }
        l.add(s);
        save(c, l);
    }

    static void remove(Context c, int index) {
        List<Shortcut> l = all(c);
        if (index >= 0 && index < l.size()) l.remove(index);
        save(c, l);
    }

    private static List<Shortcut> cache;

    private static List<Shortcut> cached(Context c) {
        if (cache == null) cache = all(c);
        return cache;
    }

    static String keyName(int key) {
        String n = KeyEvent.keyCodeToString(key).replace("KEYCODE_", "").replace('_', ' ').toLowerCase();
        return n.isEmpty() ? "Button " + key : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    static String describe(Context c, Shortcut s) {
        AppInfo a = AppRepo.find(c, s.pkg);
        return GESTURES[s.gesture] + " " + keyName(s.key) + " → " + (a != null ? a.label : s.pkg);
    }

    /** Media buttons (KeyEvent.isMediaSessionKey is hidden on Android 11 and older). */
    static boolean isMedia(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_STOP: case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: case KeyEvent.KEYCODE_MEDIA_RECORD:
            case KeyEvent.KEYCODE_MUTE:
                return true;
            default:
                return false;
        }
    }

    /** Buttons whose normal press TJLauncher can replay, so double/long press don't take them over. */
    static boolean replayable(int key) {
        return isMedia(key);
    }

    /** Buttons that can't be used: navigation would become unusable. */
    static boolean allowed(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_HOME: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_UNKNOWN:
            case KeyEvent.KEYCODE_BACK:
                return false;
            default:
                return true;
        }
    }

    static void open(Context c, String pkg) {
        AppInfo a = AppRepo.find(c, pkg);
        Intent i = null;
        if (a != null) {
            i = new Intent(Intent.ACTION_MAIN).setComponent(a.component)
                    .addCategory(a.leanback ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER);
        } else {
            i = c.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        }
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { c.startActivity(i); } catch (RuntimeException ignored) {}
    }

    /** Media keys can always be replayed through the audio service. */
    static boolean replayMedia(Context c, int key) {
        if (!isMedia(key)) return false;
        AudioManager am = c.getSystemService(AudioManager.class);
        long t = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0));
        return true;
    }

    // ---------------------------------------------------------------- key handling

    /** Detects press / double / long for configured buttons. One instance per host (service or activity). */
    static final class Handler {
        private final Context c;
        private final Replay replay;
        private int pendingKey = -1;          // waiting to see if a second press follows
        private int downKey = -1;             // currently held, for long press
        private boolean longFired;
        private final Runnable doubleTimeout = this::singleAfterWait;
        private final Runnable longTimeout = this::fireLong;

        Handler(Context c, Replay replay) {
            this.c = c.getApplicationContext();
            this.replay = replay;
        }

        private Shortcut find(int key, int gesture) {
            for (Shortcut s : cached(c)) if (s.key == key && s.gesture == gesture) return s;
            return null;
        }

        /** Returns true if the event was consumed. */
        boolean onKey(KeyEvent e) {
            int key = e.getKeyCode();
            Shortcut press = find(key, PRESS), dbl = find(key, DOUBLE), lng = find(key, LONG);
            if (press == null && dbl == null && lng == null) return false;
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;

            if (down) {
                if (e.getRepeatCount() > 0) return true;
                if (pendingKey == key) {             // second press of a double
                    Bg.MAIN.removeCallbacks(doubleTimeout);
                    pendingKey = -2;                 // swallow this press's UP
                    if (dbl != null) open(c, dbl.pkg);
                    return true;
                }
                downKey = key;
                longFired = false;
                if (lng != null) Bg.MAIN.postDelayed(longTimeout, LONG_MS);
                return true;
            }

            // ACTION_UP
            if (pendingKey == -2) { pendingKey = -1; return true; }
            Bg.MAIN.removeCallbacks(longTimeout);
            downKey = -1;
            if (longFired) return true;
            if (dbl != null) {
                pendingKey = key;
                Bg.MAIN.postDelayed(doubleTimeout, DOUBLE_MS);
                return true;
            }
            single(key);
            return true;
        }

        private void fireLong() {
            Shortcut l = find(downKey, LONG);
            if (l == null) return;
            longFired = true;
            open(c, l.pkg);
        }

        private void singleAfterWait() {
            int key = pendingKey;
            pendingKey = -1;
            if (key >= 0) single(key);
        }

        private void single(int key) {
            Shortcut p = find(key, PRESS);
            if (p != null) open(c, p.pkg);
            else replay.replay(key);       // the button's normal job
        }
    }
}
