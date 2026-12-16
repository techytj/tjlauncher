package io.github.techytj.tjlauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/**
 * TJLauncher's optional accessibility service ("TJLauncher remote & Home button"), turned on by the user
 * in Accessibility settings. It does four small things and nothing else:
 *  - Home button override: on devices whose stock launcher always takes Home, opens TJLauncher
 *    instead, and covers the stock launcher if it comes to the front.
 *  - Remote shortcuts anywhere (see {@link Shortcuts}).
 *  - Opens the start-up app when the TV wakes, if the user asked for that.
 *  - Optionally shows the HDMI audio format for a moment when playback starts.
 *
 * It only sees which app is in front (package names) and remote buttons; it never reads what's
 * on screen.
 */
public class HomeButtonService extends AccessibilityService {
    /** When the user opens the stock launcher on purpose, leave it alone until they leave it. */
    private static long allowStockUntil;
    private static boolean allowStockSession;

    private Shortcuts.Handler shortcuts;
    private String lastFront = "";
    private String lastAudio;

    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) Startup.onWake(c);
        }
    };

    static void allowStockOnce() {
        allowStockSession = true;
        allowStockUntil = SystemClock.uptimeMillis() + 4000;
    }

    static ComponentName component(Context c) {
        return new ComponentName(c, HomeButtonService.class);
    }

    /** True if the user has turned the service on in Accessibility settings. */
    static boolean enabled(Context c) {
        return Launchers.accessibilityServiceEnabled(c, component(c).flattenToString());
    }

    @Override
    protected void onServiceConnected() {
        shortcuts = new Shortcuts.Handler(this, key -> {
            if (key == KeyEvent.KEYCODE_BACK) return performGlobalAction(GLOBAL_ACTION_BACK);
            return Shortcuts.replayMedia(this, key);
        });
        registerReceiver(wake, new IntentFilter(Intent.ACTION_SCREEN_ON));
    }

    @Override
    public boolean onUnbind(Intent intent) {
        try { unregisterReceiver(wake); } catch (RuntimeException ignored) {}
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (!pkg.equals(lastFront) && !pkg.equals("com.android.systemui")) {
            lastFront = pkg;
            if (!pkg.equals(getPackageName())) checkAudioSoon();
        }
        if (!Launchers.isStockLauncher(pkg)) {
            // Left the stock launcher (or it was never in front): stop allowing it, except for
            // system UI flickering over it during the grace period.
            if (!pkg.equals("com.android.systemui") && SystemClock.uptimeMillis() > allowStockUntil) {
                allowStockSession = false;
            }
            return;
        }
        if (allowStockSession || Launchers.tjLauncherIsHome(this)) return;
        openTJLauncher();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_HOME) {
            if (Launchers.tjLauncherIsHome(this)) return false; // Android already sends Home to TJLauncher.
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                allowStockSession = false;
                openTJLauncher();
            }
            return true; // Swallow both down and up so the stock launcher doesn't open underneath.
        }
        return shortcuts != null && shortcuts.onKey(e);
    }

    /** After switching apps, check the HDMI audio format twice (playback takes a moment to start). */
    private void checkAudioSoon() {
        if (!Prefs.showAudioPopup(this) || !AudioStatus.available(this)) return;
        Bg.MAIN.removeCallbacks(audioCheck);
        Bg.MAIN.postDelayed(audioCheck, 4000);
        Bg.MAIN.postDelayed(audioCheck, 12000);
    }

    private final Runnable audioCheck = () -> Bg.run(() -> {
        android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
        if (am == null || !am.isMusicActive()) return;
        String f = AudioStatus.current();
        if (f == null || f.equals(lastAudio)) return;
        lastAudio = f;
        Bg.ui(() -> Toast.makeText(this, "Audio: " + f, Toast.LENGTH_SHORT).show());
    });

    private void openTJLauncher() {
        Intent i = new Intent(this, HomeActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (RuntimeException ignored) {
            // Nothing sensible to do from a service; the stock launcher stays in front.
        }
    }

    @Override
    public void onInterrupt() {}

    /** Opens the system Accessibility settings, where the service is turned on or off. */
    static boolean openSettings(android.app.Activity a) {
        return Nav.startAny(a, Nav.action(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }
}
