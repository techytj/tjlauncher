package io.github.techytj.tjlauncher;

import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.HashMap;
import java.util.Map;

/** Foreground time per app over the last 30 days. Needs the "Usage access" special permission. */
final class Usage {
    static final long WINDOW_MS = 30L * 24 * 60 * 60 * 1000;

    private Usage() {}

    @SuppressWarnings("deprecation")
    static boolean granted(Context c) {
        AppOpsManager m = c.getSystemService(AppOpsManager.class);
        if (m == null) return false;
        int mode = m.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static Map<String, Long> totals(Context c) {
        Map<String, Long> out = new HashMap<>();
        if (!granted(c)) return out;
        try {
            UsageStatsManager u = c.getSystemService(UsageStatsManager.class);
            long now = System.currentTimeMillis();
            Map<String, UsageStats> m = u.queryAndAggregateUsageStats(now - WINDOW_MS, now);
            for (Map.Entry<String, UsageStats> e : m.entrySet()) {
                out.put(e.getKey(), e.getValue().getTotalTimeInForeground());
            }
        } catch (RuntimeException ignored) {
            // Usage stats are a nice-to-have; never let them break the launcher.
        }
        return out;
    }
}
