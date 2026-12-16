package io.github.techytj.tjlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Opens the user's chosen app when the TV starts (and, optionally, when it wakes up).
 * Start-up is caught both by the boot broadcast and by Home appearing for the first time after
 * a boot, whichever comes first, so it works whether or not TJLauncher is the Home app. Waking is
 * caught by the TJLauncher accessibility service when it's on (it's the only part that stays running).
 */
public class Startup extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(a)) {
            onBoot(c);
        }
    }

    /** Identifies this boot: the wall-clock time it started, to the nearest minute. */
    private static long bootId() {
        return (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000;
    }

    /** Opens the start-up app once per boot. Safe to call repeatedly. */
    static void onBoot(Context c) {
        if (!Prefs.startupOnBoot(c) || Prefs.startupPkg(c).isEmpty()) return;
        long id = bootId();
        long done = Prefs.sp(c).getLong("startup_done_boot", -1);
        if (Math.abs(done - id) <= 1) return;
        Prefs.sp(c).edit().putLong("startup_done_boot", id).apply();
        Shortcuts.open(c, Prefs.startupPkg(c));
    }

    static void onWake(Context c) {
        if (!Prefs.startupOnWake(c) || Prefs.startupPkg(c).isEmpty()) return;
        Shortcuts.open(c, Prefs.startupPkg(c));
    }
}
