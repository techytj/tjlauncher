package io.lumen.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional "Home button override". On devices whose stock launcher always takes the Home
 * button (Google TV, Android TV Home on SHIELD and others), Android won't let an installed
 * launcher become Home. With this accessibility service turned on by the user, Lumen:
 *  - catches the Home button and opens itself instead, and
 *  - if the stock launcher still comes to the front (e.g. after closing an app), covers it.
 *
 * It only looks at which app is in front (package names); it never reads screen content.
 * The user turns it on and off in the system's Accessibility settings.
 */
public class HomeButtonService extends AccessibilityService {
    /** When the user opens the stock launcher on purpose, leave it alone until they leave it. */
    private static long allowStockUntil;
    private static boolean allowStockSession;

    static void allowStockOnce() {
        allowStockSession = true;
        allowStockUntil = SystemClock.uptimeMillis() + 4000;
    }

    static ComponentName component(Context c) {
        return new ComponentName(c, HomeButtonService.class);
    }

    /** True if the user has turned the override on in Accessibility settings. */
    static boolean enabled(Context c) {
        return Launchers.accessibilityServiceEnabled(c, component(c).flattenToString());
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (!Launchers.isStockLauncher(pkg)) {
            // Left the stock launcher (or it was never in front): stop allowing it, except for
            // system UI flickering over it during the grace period.
            if (!pkg.equals("com.android.systemui") && SystemClock.uptimeMillis() > allowStockUntil) {
                allowStockSession = false;
            }
            return;
        }
        if (allowStockSession || Launchers.lumenIsHome(this)) return;
        openLumen();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (Launchers.lumenIsHome(this)) return false; // Android already sends Home to Lumen.
        if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
            allowStockSession = false;
            openLumen();
        }
        return true; // Swallow both down and up so the stock launcher doesn't open underneath.
    }

    private void openLumen() {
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

    /** Opens the system Accessibility settings, where the override is turned on or off. */
    static boolean openSettings(android.app.Activity a) {
        return Nav.startAny(a, Nav.action(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }
}
