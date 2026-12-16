package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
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

    /** Stock launchers of Android TV / Google TV devices. */
    private static final String[] STOCK = {
            "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
            "com.google.android.leanbacklauncher", "com.amazon.tv.launcher"};

    private Launchers() {}

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    private static boolean ignored(String pkg) {
        for (String ig : IGNORE) if (ig.equals(pkg)) return true;
        return false;
    }

    /**
     * A Home app that outranks TJLauncher, or null. A system launcher can declare a higher priority
     * than any installed app may, and Android then sends the Home button straight to it and
     * ignores the user's choice (SHIELD's Android TV Home does this). The only way around it is
     * to turn that launcher off.
     */
    static ResolveInfo overriding(Context c) {
        List<ResolveInfo> all = c.getPackageManager().queryIntentActivities(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        int mine = Integer.MIN_VALUE;
        for (ResolveInfo ri : all) if (ri.activityInfo.packageName.equals(c.getPackageName())) mine = ri.priority;
        if (mine == Integer.MIN_VALUE) return null;
        ResolveInfo best = null;
        for (ResolveInfo ri : all) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || ignored(pkg)) continue;
            if (ri.priority > mine && (best == null || ri.priority > best.priority)) best = ri;
        }
        return best;
    }

    /** True if the user picked TJLauncher in Android's Home picker, whether or not that took effect. */
    static boolean tjLauncherChosen(Context c) {
        List<IntentFilter> filters = new ArrayList<>();
        List<ComponentName> names = new ArrayList<>();
        c.getPackageManager().getPreferredActivities(filters, names, c.getPackageName());
        for (IntentFilter f : filters) if (f.hasCategory(Intent.CATEGORY_HOME)) return true;
        return false;
    }

    /** The package of a stock launcher that is installed but turned off, or null. */
    static String disabledStock(Context c) {
        PackageManager pm = c.getPackageManager();
        for (String pkg : STOCK) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
                if (!ai.enabled || pm.getApplicationEnabledSetting(pkg) >= PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                    return pkg;
                }
            } catch (PackageManager.NameNotFoundException | IllegalArgumentException ignored) {
                // Not installed.
            }
        }
        return null;
    }

    static boolean isStockLauncher(String pkg) {
        for (String s : STOCK) if (s.equals(pkg)) return true;
        return false;
    }

    static boolean accessibilityServiceEnabled(Context c, String flattened) {
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        ComponentName want = ComponentName.unflattenFromString(flattened);
        for (String item : list.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(item);
            if (cn != null && cn.equals(want)) return true;
        }
        return false;
    }

    /**
     * Packages of other launchers that take over the Home button with an accessibility service
     * (Projectivy and similar). They'd fight TJLauncher's override, so the user is told about them.
     */
    static List<String> otherHomeOverrides(Context c) {
        List<String> out = new ArrayList<>();
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return out;
        PackageManager pm = c.getPackageManager();
        for (String item : list.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(item);
            if (cn == null) continue;
            String pkg = cn.getPackageName();
            if (pkg.equals(c.getPackageName()) || out.contains(pkg)) continue;
            Intent home = homeIntent().setPackage(pkg);
            if (!pm.queryIntentActivities(home, 0).isEmpty()) out.add(pkg);
        }
        return out;
    }

    /** TJLauncher answers Home, either as the default Home app or through its Home button override. */
    static boolean tjLauncherActsAsHome(Context c) {
        return tjLauncherIsHome(c) || HomeButtonService.enabled(c);
    }

    private static final String GTV_LAUNCHER = "com.google.android.apps.tv.launcherx";
    private static final String GTV_SETUP = "com.google.android.tungsten.setupwraith";

    /**
     * Packages to turn off along with a stock launcher. On Google TV, the setup wizard's recovery
     * screen claims HOME at a higher priority than any app, so with only the launcher off the Home
     * button opens a black screen (seen on a Chromecast with Google TV, Android 14).
     */
    private static List<String> withCompanions(Context c, String pkg) {
        List<String> out = new ArrayList<>();
        if (GTV_LAUNCHER.equals(pkg) && installed(c, GTV_SETUP)) out.add(GTV_SETUP);
        out.add(pkg);
        return out;
    }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static String disableCommand(Context c, String pkg) {
        StringBuilder sb = new StringBuilder();
        for (String p : withCompanions(c, pkg)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("adb shell pm disable-user --user 0 ").append(p);
        }
        return sb.toString();
    }

    static String enableCommand(Context c, String pkg) {
        List<String> pkgs = withCompanions(c, pkg);
        StringBuilder sb = new StringBuilder();
        for (int i = pkgs.size() - 1; i >= 0; i--) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("adb shell pm enable ").append(pkgs.get(i));
        }
        return sb.toString();
    }

    /** Package of the current default Home app, or null when the user hasn't chosen one. */
    static String currentPkg(Context c) {
        ResolveInfo ri = c.getPackageManager().resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null || ri.activityInfo == null) return null;
        String pkg = ri.activityInfo.packageName;
        return "android".equals(pkg) ? null : pkg;
    }

    static boolean tjLauncherIsHome(Context c) {
        return c.getPackageName().equals(currentPkg(c));
    }

    /** Other Home apps installed on the device: the stock launcher and any third-party ones. */
    static List<ResolveInfo> others(Context c) {
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> out = new ArrayList<>();
        for (ResolveInfo ri : pm.queryIntentActivities(homeIntent(), 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || ignored(pkg)) continue;
            out.add(ri);
        }
        return out;
    }

    static String label(Context c, String pkg) {
        if (pkg == null) return "None";
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(
                    pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)));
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

    /** Asks Android to make TJLauncher the Home app (system confirmation dialog). */
    static void requestTJLauncher(Activity a) {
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
        HomeButtonService.allowStockOnce();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!Nav.start(a, i)) Nav.toast(a, "Couldn't open " + Launchers.label(a, ri.activityInfo.packageName));
    }
}
