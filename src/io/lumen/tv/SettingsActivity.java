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
            else if (Launchers.overriding(this) != null) showLauncherOptions();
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

        List<View> device = new ArrayList<>();
        add(device, tile(R.drawable.ic_tune, "All settings", "Includes Display & Sound and Accounts & Sign-in", true,
                Nav.action(Settings.ACTION_SETTINGS), Nav.component(TV, TV + ".MainSettings")));
        add(device, tile(R.drawable.ic_wifi, "Network & Internet", "Wi-Fi, Ethernet, proxy and IP settings", false,
                Nav.action(Settings.ACTION_WIFI_SETTINGS), Nav.component(TV, TV + ".connectivity.NetworkActivity")));
        add(device, tile(R.drawable.ic_gamepad, "Remotes & Accessories", "Pair a remote, controller or headphones", false,
                Nav.action("com.google.android.intent.action.CONNECT_INPUT"),
                Nav.component(TV, TV + ".accessories.AddAccessoryActivity"),
                Nav.action(Settings.ACTION_BLUETOOTH_SETTINGS)));
        add(device, tile(R.drawable.ic_apps, "Apps", "Storage, permissions, clear cache, force stop", false,
                Nav.component(TV, TV + ".device.apps.AppsActivity"),
                Nav.action(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)));
        add(device, tile(R.drawable.ic_power, "Power & Sleep", "Sleep timer and power-on behaviour", false,
                Nav.component(TV, TV + ".system.PowerSettingsActivity"),
                Nav.action("android.settings.DREAM_SETTINGS")));
        add(device, tile(R.drawable.ic_clock, "Date & Time", "Time zone and clock", false,
                Nav.action(Settings.ACTION_DATE_SETTINGS)));
        add(device, tile(R.drawable.ic_language, "Language", "System language and keyboard", false,
                Nav.action(Settings.ACTION_LOCALE_SETTINGS)));
        add(device, tile(R.drawable.ic_lock, "Security & Restrictions", "Unknown sources and restricted profile", false,
                Nav.action(Settings.ACTION_SECURITY_SETTINGS)));
        add(device, tile(R.drawable.ic_code, "Developer options", "Network debugging and animation scales", false,
                Nav.component(TV, TV + ".system.development.NvDevelopmentActivity"),
                Nav.action(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                Nav.component(TV, TV + ".system.development.DevelopmentActivity")));
        add(device, tile(R.drawable.ic_info, "About", "Device name, software version, updates", false,
                Nav.action(Settings.ACTION_DEVICE_INFO_SETTINGS)));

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

        // Lumen's own options first, then the device's.
        col.addView(Ui.label(this, "Lumen"), Ui.gutter(this, 30));
        col.addView(Ui.grid(this, lumen, COLS, tileW, gap, gap), Ui.gutter(this, 18));
        if (!device.isEmpty()) {
            col.addView(Ui.label(this, "Device"), Ui.gutter(this, 34));
            col.addView(Ui.grid(this, device, COLS, tileW, gap, gap), Ui.gutter(this, 18));
        }

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        lumen.get(0).requestFocus();
    }

    /**
     * A device settings shortcut, or null when none of its intents opens a real screen on this
     * device. A tile is only shown if it goes straight to its own page.
     */
    private SettingTile tile(int icon, String title, String desc, boolean featured, Intent... intents) {
        if (!Nav.canStartAny(this, intents)) return null;
        SettingTile t = new SettingTile(this, icon, title, desc, tileH, featured);
        t.setOnClickListener(v -> {
            if (!Nav.startAny(this, intents)) Nav.toast(this, title + " isn't available on this device");
        });
        return t;
    }

    private static void add(List<View> tiles, View t) {
        if (t != null) tiles.add(t);
    }

    private String deviceLine() {
        String name = Settings.Global.getString(getContentResolver(), Settings.Global.DEVICE_NAME);
        String model = Build.MODEL.replace('_', ' ');
        String s = (name != null && !name.isEmpty() && !name.equalsIgnoreCase(model)) ? name + " · " + model : model;
        return s + " · Android " + Build.VERSION.RELEASE;
    }

    private void updateLumenTiles() {
        if (launcherTile == null) return;
        launcherTile.setDescription(launcherStatus());
        sortTile.setDescription(Prefs.sortByUsage(this) ? "Most used first (automatic)" : "Your custom order");
        clockTile.setDescription(Prefs.clock24(this) ? "24-hour" : "12-hour");
        usageTile.setDescription(Usage.granted(this) ? "On · apps are ranked by watch time"
                : "Off · press to allow, so Lumen can rank apps");
    }

    // ---------------------------------------------------------------- default launcher

    private String launcherStatus() {
        List<String> rivals = Launchers.otherHomeOverrides(this);
        if (!rivals.isEmpty() && !Launchers.lumenIsHome(this)) {
            return Launchers.label(this, rivals.get(0)) + " is taking over the Home button · press for options";
        }
        if (Launchers.lumenIsHome(this)) return "Lumen is your Home screen";
        if (HomeButtonService.enabled(this)) return "Lumen takes the Home button (Home button override is on)";
        ResolveInfo over = Launchers.overriding(this);
        if (over != null) {
            return Launchers.label(this, over.activityInfo.packageName) + " keeps the Home button · press for options";
        }
        return "Using " + Launchers.label(this, Launchers.currentPkg(this)) + " · press to switch";
    }

    /**
     * The Default launcher options. Cases: Lumen is the Home app; Lumen's Home button override
     * is on; another launcher outranks Lumen so Android ignores the user's choice (fixed with the
     * override, or by turning that launcher off from a computer); or the user can simply pick in
     * Android's prompt. Another launcher's own Home-button takeover (e.g. Projectivy) is pointed
     * out in every case, since it would keep opening instead of Lumen.
     */
    private void showLauncherOptions() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        StringBuilder sub = new StringBuilder();
        ResolveInfo over = Launchers.overriding(this);
        String off = Launchers.disabledStock(this);
        boolean overrideOn = HomeButtonService.enabled(this);

        if (Launchers.lumenIsHome(this)) {
            if (off != null) {
                String name = Launchers.label(this, off);
                sub.append("Lumen answers the Home button because ").append(name).append(" is turned off. To switch back, turn ")
                        .append(name).append(" on again from a computer:\n\n").append(Launchers.enableCommand(off));
            } else {
                sub.append("Lumen answers the Home button. Android asks you to confirm any change.");
                if (!Launchers.others(this).isEmpty()) {
                    ResolveInfo stock = Launchers.stock(this);
                    String name = Launchers.label(this, stock.activityInfo.packageName);
                    o.add(new OptionsSheet.Option(R.drawable.ic_refresh, "Switch back to " + name,
                            () -> Launchers.openPicker(this)));
                    o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
                }
            }
        } else if (overrideOn) {
            sub.append("Lumen opens when you press Home, using its Home button override (an Accessibility setting). "
                    + "Turn it off in Accessibility settings to go back to the device's normal Home button.");
            o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Turn off Home button override", this::openOverrideSettings));
            if (over != null) {
                String name = Launchers.label(this, over.activityInfo.packageName);
                o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
            }
        } else if (over != null) {
            String pkg = over.activityInfo.packageName;
            String name = Launchers.label(this, pkg);
            sub.append(Launchers.lumenChosen(this) ? "You chose Lumen, but on" : "On").append(" this device ").append(name)
                    .append(" always takes the Home button, whatever you choose. Two ways round it:\n\n")
                    .append("• Home button override: Lumen catches the Home button itself. You turn it on in Accessibility settings, and off again there.\n\n")
                    .append("• Or turn ").append(name).append(" off from a computer:\n").append(Launchers.disableCommand(pkg))
                    .append("\nNothing is uninstalled. To undo it:\n").append(Launchers.enableCommand(pkg));
            o.add(new OptionsSheet.Option(R.drawable.ic_star, "Use Home button override", this::explainOverride));
            o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
        } else {
            String cur = Launchers.label(this, Launchers.currentPkg(this));
            sub.append("The Home button opens ").append(cur).append(". Android asks you to confirm any change, and you can switch back at any time.");
            o.add(new OptionsSheet.Option(R.drawable.ic_star, "Use Lumen as Home screen", () -> Launchers.requestLumen(this)));
            if (!Launchers.others(this).isEmpty()) {
                o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + Launchers.label(this,
                        Launchers.stock(this).activityInfo.packageName), () -> Launchers.openStock(this)));
            }
        }

        List<String> rivals = Launchers.otherHomeOverrides(this);
        if (!rivals.isEmpty()) {
            String names = Launchers.label(this, rivals.get(0)) + (rivals.size() > 1 ? " and others" : "");
            sub.append("\n\n").append(names).append(" is also taking over the Home button through Accessibility settings, "
                    + "so it may open instead of Lumen. Turn its Accessibility service off to stop it (the app stays installed).");
            o.add(new OptionsSheet.Option(R.drawable.ic_tune, "Open Accessibility settings", this::openOverrideSettings));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Close", () -> {}));
        sheet = new OptionsSheet(this, root, scroll, "Default launcher", sub.toString(), null, o);
        sheet.show();
    }

    /** Explains the override before sending the user to Accessibility settings to turn it on. */
    private void explainOverride() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_tune, "Open Accessibility settings", () -> {
            openOverrideSettings();
            Nav.toast(this, "Choose “Lumen Home button” and turn it on");
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Cancel", () -> {}));
        sheet = new OptionsSheet(this, root, scroll, "Home button override",
                "Android will ask you to allow \u201cLumen Home button\u201d as an Accessibility service and warn that it "
                        + "can observe your actions. Lumen uses it only to catch the Home button and to see which app is "
                        + "in front; it doesn't read anything on screen. You can turn it off in the same place at any time.",
                null, o);
        sheet.show();
    }

    private void openOverrideSettings() {
        if (!HomeButtonService.openSettings(this)) Nav.toast(this, "Accessibility settings aren't available on this device");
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
