package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Starting apps, system screens and TJLauncher's own pages. */
final class Nav {
    private Nav() {}

    static void launch(Activity a, AppInfo app) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(app.leanback ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (start(a, i)) return;
        Intent fallback = a.getPackageManager().getLeanbackLaunchIntentForPackage(app.pkg);
        if (fallback == null) fallback = a.getPackageManager().getLaunchIntentForPackage(app.pkg);
        if (fallback == null || !start(a, fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
            toast(a, "Couldn't open " + app.label);
        }
    }

    static boolean start(Activity a, Intent i) {
        try {
            a.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /** Tries each intent in turn; portable intents go first, device-specific ones after. */
    static boolean startAny(Activity a, Intent... intents) {
        for (Intent i : intents) {
            if (i != null && startVerified(a, i)) return true;
        }
        return false;
    }

    private static final String PREFERRED_SETTINGS = "com.android.tv.settings";
    private static final Map<String, Boolean> CLASS_CACHE = new HashMap<>();

    /**
     * Starts {@code i} only if it resolves to an exported activity whose code is really present.
     * Some devices declare settings screens that crash on launch (e.g. SHIELD's Display & Sound
     * activity), and a successful startActivity() can't tell us that. When several activities
     * match, picks the TV settings app (or a system app) rather than showing a chooser.
     */
    static boolean startVerified(Activity a, Intent i) {
        Intent x = resolveVerified(a, i);
        return x != null && start(a, x);
    }

    /** True if at least one of the intents would open a real, launchable screen. */
    static boolean canStartAny(Activity a, Intent... intents) {
        for (Intent i : intents) {
            if (i != null && resolveVerified(a, i) != null) return true;
        }
        return false;
    }

    /** {@code i} pinned to the best launchable activity, or null if there isn't one. */
    private static Intent resolveVerified(Activity a, Intent i) {
        PackageManager pm = a.getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(i,
                i.getComponent() != null ? 0 : PackageManager.MATCH_DEFAULT_ONLY);
        ResolveInfo pick = null;
        for (ResolveInfo ri : found) {
            if (!launchable(a, ri.activityInfo)) continue;
            if (pick == null || rank(ri) > rank(pick)) pick = ri;
        }
        if (pick == null) return null;
        return new Intent(i).setClassName(pick.activityInfo.packageName, pick.activityInfo.name);
    }

    private static int rank(ResolveInfo ri) {
        if (PREFERRED_SETTINGS.equals(ri.activityInfo.packageName)) return 2;
        return (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? 1 : 0;
    }

    private static boolean launchable(Context c, ActivityInfo ai) {
        if (!ai.exported && !ai.packageName.equals(c.getPackageName())) return false;
        // Placeholder activities Google TV ships for missing apps (e.g. "no browser installed").
        if (ai.packageName.contains("frameworkpackagestubs")) return false;
        String cls = ai.targetActivity != null ? ai.targetActivity : ai.name;
        return classExists(c, ai.packageName, cls);
    }

    private static synchronized boolean classExists(Context c, String pkg, String cls) {
        String key = pkg + "/" + cls;
        Boolean known = CLASS_CACHE.get(key);
        if (known != null) return known;
        boolean ok;
        try {
            Context pc = c.createPackageContext(pkg, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            Class.forName(cls, false, pc.getClassLoader());
            ok = true;
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
            ok = false;
        } catch (Throwable t) {
            ok = true; // Can't inspect it; let the system try.
        }
        CLASS_CACHE.put(key, ok);
        return ok;
    }

    static Intent action(String action) {
        return new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static Intent component(String pkg, String cls) {
        return new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(pkg, cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static void appInfo(Activity a, String pkg) {
        if (!start(a, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))) {
            toast(a, "App info isn't available on this device");
        }
    }

    static void uninstall(Activity a, String pkg) {
        if (!start(a, new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)))) {
            toast(a, "This app can't be uninstalled here");
        }
    }

    private static Intent[] systemSearch() {
        return new Intent[]{action("android.search.action.GLOBAL_SEARCH"), action(Intent.ACTION_ASSIST)};
    }

    /** True if the device has a working system search (usually the Google app). */
    static boolean hasSystemSearch(Activity a) {
        return canStartAny(a, systemSearch());
    }

    /** The device's own search if it has one, otherwise TJLauncher's search page. */
    static void search(Activity a) {
        if (!startAny(a, systemSearch())) page(a, SearchActivity.class);
    }

    /** Hands a typed query to the system search. */
    static void searchFor(Activity a, String q) {
        for (Intent i : systemSearch()) {
            i.putExtra(android.app.SearchManager.QUERY, q).putExtra("query", q);
            if (startVerified(a, i)) return;
        }
        toast(a, "Search isn't available on this device");
    }

    static void page(Activity from, Class<? extends Activity> cls) {
        from.startActivity(new Intent(from, cls));
        from.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    static void toast(Activity a, String msg) {
        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
    }

    static void longToast(Activity a, String msg) {
        Toast.makeText(a.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
    }
}
