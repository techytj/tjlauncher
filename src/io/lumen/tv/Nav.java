package io.lumen.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/** Starting apps, system screens and Lumen's own pages. */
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
            if (i != null && start(a, i)) return true;
        }
        return false;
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

    static void search(Activity a) {
        if (!startAny(a, action("android.search.action.GLOBAL_SEARCH"), action(Intent.ACTION_ASSIST),
                action(Intent.ACTION_WEB_SEARCH))) {
            toast(a, "Search isn't available on this device");
        }
    }

    static void page(Activity from, Class<? extends Activity> cls) {
        from.startActivity(new Intent(from, cls));
        from.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    static void toast(Activity a, String msg) {
        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
    }
}
