package io.lumen.tv;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * Which app answers the Home button, and how to change it. Android only lets the user pick the
 * default Home app, so these open the system prompt or picker rather than switching silently.
 */
final class Launchers {
    static final int REQUEST_HOME_ROLE = 41;

    /** Not real launchers: setup and fallback screens that also claim HOME. */
    private static final String[] IGNORE = {
            "com.android.tv.settings", "com.android.settings", "com.google.android.tungsten.setupwraith",
            "com.android.provision", "com.google.android.setupwizard"};

    private Launchers() {}

    /** Package of the current default Home app, or null when the user hasn't chosen one. */
    static String currentPkg(Context c) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null || ri.activityInfo == null) return null;
        String pkg = ri.activityInfo.packageName;
        return "android".equals(pkg) ? null : pkg;
    }

    static boolean lumenIsHome(Context c) {
        return c.getPackageName().equals(currentPkg(c));
    }

    /** Other Home apps installed on the device: the stock launcher and any third-party ones. */
    static List<ResolveInfo> others(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> out = new ArrayList<>();
        outer:
        for (ResolveInfo ri : pm.queryIntentActivities(home, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            for (String ig : IGNORE) if (ig.equals(pkg)) continue outer;
            out.add(ri);
        }
        return out;
    }

    static String label(Context c, String pkg) {
        if (pkg == null) return "None";
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    /** The device's original launcher (a system app), if one is installed. */
    static ResolveInfo stock(Context c) {
        for (ResolveInfo ri : others(c)) {
            if ((ri.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) return ri;
        }
        List<ResolveInfo> o = others(c);
        return o.isEmpty() ? null : o.get(0);
    }

    /** Asks Android to make Lumen the Home app (system confirmation dialog). */
    static void requestLumen(Activity a) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = a.getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_HOME_ROLE);
                    return;
                } catch (RuntimeException ignored) {
                    // Fall through to the system picker.
                }
            }
        }
        openPicker(a);
    }

    /** Opens the system "Home app" picker, where any launcher (including the stock one) can be chosen. */
    static void openPicker(Activity a) {
        if (!Nav.startAny(a, Nav.action(Settings.ACTION_HOME_SETTINGS),
                Nav.action("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"))) {
            Nav.toast(a, "This device doesn't offer a Home app picker");
        }
    }

    /** Launches the stock launcher directly (handy for comparing while testing). */
    static void openStock(Activity a) {
        ResolveInfo ri = stock(a);
        if (ri == null) {
            Nav.toast(a, "No other launcher found");
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!Nav.start(a, i)) Nav.toast(a, "Couldn't open " + Launchers.label(a, ri.activityInfo.packageName));
    }
}
