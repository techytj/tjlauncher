package io.lumen.tv;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** Settings hub: shortcuts into every area of the device's settings, plus Lumen's own options. */
public class SettingsActivity extends Activity {
    private static final String TV = "com.android.tv.settings";
    private static final int COLS = 4;

    private FrameLayout root;
    private ScrollView scroll;
    private OptionsSheet sheet;
    private SettingTile launcherTile, sortTile, clockTile, usageTile;
    private int tileW, tileH, gap;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateLumenTiles();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Launchers.REQUEST_HOME_ROLE) {
            updateLumenTiles();
            if (Launchers.lumenIsHome(this)) Nav.toast(this, "Lumen is now your Home screen");
        }
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackground(Ui.pageBackground(this, Ui.glow(this, 0xFF3F6E8C)));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(0, Ui.dp(this, 36), 0, Ui.dp(this, 56));

        int usable = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.GUTTER);
        gap = Ui.dp(this, 18);
        tileW = (usable - (COLS - 1) * gap) / COLS;
        tileH = Ui.dp(this, 118);

        col.addView(Ui.text(this, "Settings", 34, Ui.TEXT, Ui.MEDIUM), Ui.gutter(this, 0));
        col.addView(Ui.text(this, deviceLine(), 15, Ui.TEXT2, Ui.REGULAR), Ui.gutter(this, 8));

        col.addView(Ui.label(this, "Device"), Ui.gutter(this, 30));
        List<View> device = new ArrayList<>();
        device.add(tile(R.drawable.ic_tune, "All settings", "Every option on this device", true, null,
                Nav.action(Settings.ACTION_SETTINGS), Nav.component(TV, TV + ".MainSettings")));
        device.add(tile(R.drawable.ic_wifi, "Network & Internet", "Wi-Fi, Ethernet, proxy and IP settings", false, null,
                Nav.action(Settings.ACTION_WIFI_SETTINGS), Nav.component(TV, TV + ".connectivity.NetworkActivity")));
        // SHIELD has no stand-alone Display & Sound screen (its declared one crashes), and the
        // Device Preferences page can't be opened directly, so this opens Settings with directions.
        device.add(tile(R.drawable.ic_tv, "Device Preferences", "Display & Sound is in here, plus other device options", false,
                "Choose Device Preferences — Display & Sound is inside"));
        device.add(tile(R.drawable.ic_gamepad, "Remotes & Accessories", "Pair a remote, controller or headphones", false, null,
                Nav.action("com.google.android.intent.action.CONNECT_INPUT"),
                Nav.component(TV, TV + ".accessories.AddAccessoryActivity"),
                Nav.action(Settings.ACTION_BLUETOOTH_SETTINGS)));
        device.add(tile(R.drawable.ic_apps, "Apps", "Storage, permissions, clear cache, force stop", false, null,
                Nav.component(TV, TV + ".device.apps.AppsActivity"),
                Nav.action(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)));
        // Android TV has no stand-alone accounts screen (SYNC_SETTINGS crashes without an
        // account extra), so this opens Settings with directions.
        device.add(tile(R.drawable.ic_person, "Accounts & Sign-in", "Google account and sync", false,
                "Choose Accounts & sign-in"));
        device.add(tile(R.drawable.ic_power, "Power & Sleep", "Sleep timer and power-on behaviour", false, null,
                Nav.component(TV, TV + ".system.PowerSettingsActivity"),
                Nav.action("android.settings.DREAM_SETTINGS")));
        device.add(tile(R.drawable.ic_clock, "Date & Time", "Time zone and clock", false, null,
                Nav.action(Settings.ACTION_DATE_SETTINGS)));
        device.add(tile(R.drawable.ic_language, "Language", "System language and keyboard", false, null,
                Nav.action(Settings.ACTION_LOCALE_SETTINGS)));
        device.add(tile(R.drawable.ic_lock, "Security & Restrictions", "Unknown sources and restricted profile", false, null,
                Nav.action(Settings.ACTION_SECURITY_SETTINGS)));
        device.add(tile(R.drawable.ic_code, "Developer options", "Network debugging and animation scales", false,
                "Choose Device Preferences, then Developer options",
                Nav.component(TV, TV + ".system.development.NvDevelopmentActivity"),
                Nav.action(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                Nav.component(TV, TV + ".system.development.DevelopmentActivity")));
        device.add(tile(R.drawable.ic_info, "About", "Device name, software version, updates", false, null,
                Nav.action(Settings.ACTION_DEVICE_INFO_SETTINGS)));
        col.addView(Ui.grid(this, device, COLS, tileW, gap, gap), Ui.gutter(this, 18));

        col.addView(Ui.label(this, "Lumen"), Ui.gutter(this, 34));
        List<View> lumen = new ArrayList<>();
        launcherTile = new SettingTile(this, R.drawable.ic_apps, "Default launcher", "", tileH, false);
        launcherTile.setOnClickListener(v -> showLauncherOptions());
        lumen.add(launcherTile);
        sortTile = new SettingTile(this, R.drawable.ic_sort, "Home order", "", tileH, false);
        sortTile.setOnClickListener(v -> {
            Prefs.setSortByUsage(this, !Prefs.sortByUsage(this));
            updateLumenTiles();
        });
        lumen.add(sortTile);
        clockTile = new SettingTile(this, R.drawable.ic_clock, "Clock", "", tileH, false);
        clockTile.setOnClickListener(v -> {
            Prefs.setClock24(this, !Prefs.clock24(this));
            updateLumenTiles();
        });
        lumen.add(clockTile);
        usageTile = new SettingTile(this, R.drawable.ic_chart, "Usage access", "", tileH, false);
        usageTile.setOnClickListener(v -> {
            if (!Nav.startAny(this, Nav.action(Settings.ACTION_USAGE_ACCESS_SETTINGS))) {
                Nav.toast(this, "Usage access settings aren't available on this device");
            }
        });
        lumen.add(usageTile);
        SettingTile rebuild = new SettingTile(this, R.drawable.ic_refresh, "Rebuild Home",
                "Reset the Home row to your most used apps", tileH, false);
        rebuild.setOnClickListener(v -> confirmRebuild());
        lumen.add(rebuild);
        col.addView(Ui.grid(this, lumen, COLS, tileW, gap, gap), Ui.gutter(this, 18));

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        device.get(0).requestFocus();
    }

    /**
     * A device settings shortcut. Tries each intent; if none can open directly on this device,
     * opens the main Settings panel and shows {@code hint} (where to find the page).
     */
    private SettingTile tile(int icon, String title, String desc, boolean featured, String hint, Intent... intents) {
        SettingTile t = new SettingTile(this, icon, title, desc, tileH, featured);
        t.setOnClickListener(v -> {
            if (Nav.startAny(this, intents)) return;
            if (Nav.startAny(this, Nav.action(Settings.ACTION_SETTINGS),
                    Nav.component(TV, TV + ".MainSettings"))) {
                Nav.longToast(this, hint != null ? hint : "Find " + title + " in Settings");
            } else {
                Nav.toast(this, title + " isn't available on this device");
            }
        });
        return t;
    }

    private String deviceLine() {
        String name = Settings.Global.getString(getContentResolver(), Settings.Global.DEVICE_NAME);
        String model = Build.MODEL.replace('_', ' ');
        String s = (name != null && !name.isEmpty() && !name.equalsIgnoreCase(model)) ? name + " · " + model : model;
        return s + " · Android " + Build.VERSION.RELEASE;
    }

    private void updateLumenTiles() {
        if (launcherTile == null) return;
        String cur = Launchers.currentPkg(this);
        launcherTile.setDescription(Launchers.lumenIsHome(this) ? "Lumen is your Home screen"
                : "Using " + Launchers.label(this, cur) + " · press to switch");
        sortTile.setDescription(Prefs.sortByUsage(this) ? "Most used first (automatic)" : "Your custom order");
        clockTile.setDescription(Prefs.clock24(this) ? "24-hour" : "12-hour");
        usageTile.setDescription(Usage.granted(this) ? "On · apps are ranked by watch time"
                : "Off · press to allow, so Lumen can rank apps");
    }

    // ---------------------------------------------------------------- default launcher

    private void showLauncherOptions() {
        boolean lumenHome = Launchers.lumenIsHome(this);
        ResolveInfo stock = Launchers.stock(this);
        String stockName = stock != null ? Launchers.label(this, stock.activityInfo.packageName) : null;
        List<OptionsSheet.Option> o = new ArrayList<>();
        if (!lumenHome) {
            o.add(new OptionsSheet.Option(R.drawable.ic_star, "Use Lumen as Home screen", () -> Launchers.requestLumen(this)));
        }
        if (stockName != null) {
            o.add(new OptionsSheet.Option(R.drawable.ic_refresh,
                    lumenHome ? "Switch back to " + stockName : "Keep " + stockName,
                    () -> {
                        if (lumenHome) Launchers.openPicker(this);
                        else Nav.toast(this, stockName + " stays your Home screen");
                    }));
            o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + stockName, () -> Launchers.openStock(this)));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_tune, "Choose Home app…", () -> Launchers.openPicker(this)));
        String sub = (lumenHome ? "Lumen answers the Home button." : "The Home button opens "
                + Launchers.label(this, Launchers.currentPkg(this)) + ".")
                + " Android asks you to confirm any change, and you can switch back at any time.";
        sheet = new OptionsSheet(this, root, scroll, "Default launcher", sub, null, o);
        sheet.show();
    }

    private void confirmRebuild() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_refresh, "Rebuild Home", () -> {
            AppRepo.refreshUsage(this);
            Prefs.rebuildFromUsage(this);
            Nav.toast(this, "Home now shows your most used apps");
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Cancel", () -> {}));
        sheet = new OptionsSheet(this, root, scroll, "Rebuild Home?",
                "Replaces the apps on your Home row with your most used apps. Your current order is lost.", null, o);
        sheet.show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (sheet != null && sheet.isShowing()) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_MENU) {
                if (e.getAction() == KeyEvent.ACTION_UP) sheet.dismiss();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
}
