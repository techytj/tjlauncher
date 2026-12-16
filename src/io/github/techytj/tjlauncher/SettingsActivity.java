package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Settings hub: shortcuts into every area of the device's settings, plus TJLauncher's own options. */
public class SettingsActivity extends Activity {
    private static final String TV = "com.android.tv.settings";
    private static final int COLS = 4;

    private FrameLayout root;
    private ScrollView scroll;
    private OptionsSheet sheet;
    private SettingTile launcherTile, sortTile, clockTile, usageTile, backgroundTile;
    private SettingTile rowsTile, jellyfinTile, nowTile, audioTile, keysTile, startTile, keyboardTile, updateTile;
    /** The Updates card while it's open, and the phase it shows. */
    private OptionsSheet updSheet;
    private Updater.Phase updShown;
    /** When Settings last looked for an update in the background (once every few hours). */
    private static long lastQuietCheck;
    /** True while waiting for the user to press the remote button for a new shortcut. */
    private boolean capturing;
    private int tileW, tileH, gap;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Updater.listen(this::onUpdateChanged);
        long now = System.currentTimeMillis();
        if (Updater.phase() == Updater.Phase.IDLE && Updater.newer() == null && now - lastQuietCheck > 6 * 3600_000L) {
            lastQuietCheck = now;
            Updater.check(this);
        }
        updateTJLauncherTiles();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Updater.listen(null);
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
            updateTJLauncherTiles();
            if (Launchers.tjLauncherIsHome(this)) Nav.toast(this, "TJLauncher is now your Home screen");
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

        // Header: the TechyTJ chip logo beside the page title.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
        logoLp.rightMargin = Ui.dp(this, 20);
        header.addView(logo, logoLp);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "Settings", 34, Ui.TEXT, Ui.MEDIUM));
        TextView device0 = Ui.text(this, deviceLine(), 15, Ui.TEXT2, Ui.REGULAR);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 4);
        titles.addView(device0, dlp);
        header.addView(titles);
        col.addView(header, Ui.gutter(this, 0));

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

        List<View> tjLauncher = new ArrayList<>();
        launcherTile = new SettingTile(this, R.drawable.ic_apps, "Default launcher", "", tileH, false);
        launcherTile.setOnClickListener(v -> showLauncherOptions());
        tjLauncher.add(launcherTile);
        sortTile = new SettingTile(this, R.drawable.ic_sort, "Home order", "", tileH, false);
        sortTile.setOnClickListener(v -> {
            Prefs.setSortByUsage(this, !Prefs.sortByUsage(this));
            updateTJLauncherTiles();
        });
        tjLauncher.add(sortTile);
        clockTile = new SettingTile(this, R.drawable.ic_clock, "Clock", "", tileH, false);
        clockTile.setOnClickListener(v -> {
            Prefs.setClock24(this, !Prefs.clock24(this));
            updateTJLauncherTiles();
        });
        tjLauncher.add(clockTile);
        backgroundTile = new SettingTile(this, R.drawable.ic_image, "Background", "", tileH, false);
        backgroundTile.setOnClickListener(v -> showBackgrounds());
        tjLauncher.add(backgroundTile);
        usageTile = new SettingTile(this, R.drawable.ic_chart, "Usage access", "", tileH, false);
        usageTile.setOnClickListener(v -> {
            if (!Nav.startAny(this, Nav.action(Settings.ACTION_USAGE_ACCESS_SETTINGS))) {
                Nav.toast(this, "Usage access settings aren't available on this device");
            }
        });
        tjLauncher.add(usageTile);
        SettingTile rebuild = new SettingTile(this, R.drawable.ic_refresh, "Rebuild Home",
                "Reset Home to your most used apps", tileH, false);
        rebuild.setOnClickListener(v -> confirmRebuild());
        tjLauncher.add(1, rowsTile = new SettingTile(this, R.drawable.ic_rows, "Home rows", "", tileH, false));
        rowsTile.setOnClickListener(v -> showRows());
        tjLauncher.add(rebuild);
        updateTile = new SettingTile(this, R.drawable.ic_update, "Updates", "", tileH, false);
        updateTile.setOnClickListener(v -> openUpdates());
        tjLauncher.add(updateTile);

        // Extras: each one explains itself and how to switch it on.
        List<View> extras = new ArrayList<>();
        if (Jellyfin.appInstalled(this)) {
            jellyfinTile = new SettingTile(this, R.drawable.ic_jellyfin, "Jellyfin", "", tileH, false);
            jellyfinTile.setOnClickListener(v -> showJellyfin());
            extras.add(jellyfinTile);
        }
        nowTile = new SettingTile(this, R.drawable.ic_music, "Now playing", "", tileH, false);
        nowTile.setOnClickListener(v -> showNowPlaying());
        extras.add(nowTile);
        audioTile = new SettingTile(this, R.drawable.ic_volume, "Audio format", "", tileH, false);
        audioTile.setOnClickListener(v -> showAudio());
        extras.add(audioTile);
        keysTile = new SettingTile(this, R.drawable.ic_remote, "Remote shortcuts", "", tileH, false);
        keysTile.setOnClickListener(v -> showShortcuts());
        extras.add(keysTile);
        startTile = new SettingTile(this, R.drawable.ic_rocket, "Start-up app", "", tileH, false);
        startTile.setOnClickListener(v -> showStartup());
        extras.add(startTile);
        keyboardTile = new SettingTile(this, R.drawable.ic_edit, "Keyboard", "", tileH, false);
        keyboardTile.setOnClickListener(v -> showKeyboard());
        extras.add(keyboardTile);

        // TJLauncher's own options first, then the device's.
        col.addView(Ui.label(this, "TJLauncher"), Ui.gutter(this, 30));
        col.addView(Ui.grid(this, tjLauncher, COLS, tileW, gap, gap), Ui.gutter(this, 18));
        col.addView(Ui.label(this, "Extras"), Ui.gutter(this, 34));
        col.addView(Ui.grid(this, extras, COLS, tileW, gap, gap), Ui.gutter(this, 18));
        if (!device.isEmpty()) {
            col.addView(Ui.label(this, "Device"), Ui.gutter(this, 34));
            col.addView(Ui.grid(this, device, COLS, tileW, gap, gap), Ui.gutter(this, 18));
        }

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        tjLauncher.get(0).requestFocus();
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

    private void updateTJLauncherTiles() {
        if (launcherTile == null) return;
        launcherTile.setDescription(launcherStatus());
        sortTile.setDescription(Prefs.sortByUsage(this) ? "Most used first (automatic)" : "Your custom order");
        clockTile.setDescription(Prefs.clock24(this) ? "24-hour" : "12-hour");
        java.io.File bgFile = Wallpaper.file(this);
        backgroundTile.setDescription(bgFile == null ? "None · plain dark" : Wallpaper.label(bgFile));
        usageTile.setDescription(Usage.granted(this) ? "On · apps are ranked by watch time"
                : "Off · press to allow, so TJLauncher can rank apps");
        int rows = Prefs.rows(this).size();
        rowsTile.setDescription(rows == 1 ? "1 row · press to add more" : rows + " rows · rename, reorder or delete");
        if (jellyfinTile != null) {
            jellyfinTile.setDescription(!Jellyfin.signedIn(this) ? "Show Continue watching · press to connect"
                    : Jellyfin.enabled(this) ? "On · signed in as " + Jellyfin.userName(this) : "Rows hidden · press to show");
        }
        nowTile.setDescription(NowPlayingService.enabled(this) ? "On · shows what's playing, with controls"
                : "Off · press to set up");
        audioTile.setDescription(AudioStatus.available(this) ? "On · shows what goes to your receiver"
                : "Off · press to set up");
        int n = Shortcuts.all(this).size();
        keysTile.setDescription(n == 0 ? "Open apps with a remote button" : n + (n == 1 ? " shortcut" : " shortcuts")
                + (HomeButtonService.enabled(this) ? "" : " · on TJLauncher's Home only"));
        keyboardTile.setDescription(TJKeyboard.isDefault(this) ? "On · every app uses TJLauncher's keyboard"
                : "Off · use TJLauncher's keyboard in every app");
        String nv = Updater.newer();
        updateTile.setDescription(nv != null && Updater.isNewer(nv, Updater.current(this))
                ? "Version " + nv + " is ready · press to update"
                : "Version " + Updater.current(this) + " · press to check");
        String sp = Prefs.startupPkg(this);
        AppInfo sa = sp.isEmpty() ? null : AppRepo.find(this, sp);
        startTile.setDescription(sa == null ? "None · open an app when the TV starts"
                : sa.label + (Prefs.startupOnBoot(this) && Prefs.startupOnWake(this) ? " · on start-up and wake"
                : Prefs.startupOnWake(this) ? " · when the TV wakes" : " · when the TV starts"));
    }

    // ---------------------------------------------------------------- shared bits

    private void sheet(String title, String sub, List<OptionsSheet.Option> o) {
        sheet = new OptionsSheet(this, root, scroll, title, sub, null, o);
        sheet.show();
    }

    /** Home background: none, or one of the pictures in the backgrounds folder. */
    private void showBackgrounds() {
        java.io.File current = Wallpaper.file(this);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(current == null ? R.drawable.ic_star : R.drawable.ic_remove, "None (plain dark)", () -> {
            Prefs.setBackground(this, "");
            updateTJLauncherTiles();
        }));
        for (java.io.File f : Wallpaper.pictures(this)) {
            boolean on = current != null && current.equals(f);
            o.add(opt(on ? R.drawable.ic_star : R.drawable.ic_image, Wallpaper.label(f), () -> {
                Prefs.setBackground(this, f.getName());
                updateTJLauncherTiles();
            }));
        }
        java.io.File dir = Wallpaper.folder(this);
        String where = dir == null ? "TJLauncher's backgrounds folder"
                : dir.getPath().replace("/storage/emulated/0", "/sdcard");
        sheet("Background", "The picture behind Home (★ = in use). It's shrunk and darkened so Home stays "
                + "readable and light on memory.\n\nTo add pictures, copy them to " + where
                + " with adb push or a file manager app.", o);
    }

    private static OptionsSheet.Option opt(int icon, String title, Runnable r) {
        return new OptionsSheet.Option(icon, title, r);
    }

    private OptionsSheet.Option close() {
        return opt(R.drawable.ic_remove, "Close", () -> {});
    }

    /** Picks an app from everything installed; {@code none} adds a "None" choice at the top. */
    private void pickApp(String title, String none, java.util.function.Consumer<String> done) {
        List<OptionsSheet.Option> o = new ArrayList<>();
        if (none != null) o.add(opt(R.drawable.ic_remove, none, () -> done.accept("")));
        for (AppInfo a : AppRepo.all(this)) o.add(opt(R.drawable.ic_open, a.label, () -> done.accept(a.pkg)));
        sheet(title, null, o);
    }

    /** Where to switch TJLauncher's accessibility service on, since TVs often have no direct link. */
    private void explainAccessibility(String why) {
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_tune, "Open Settings", () -> {
            if (!HomeButtonService.openSettings(this)) Nav.startAny(this, Nav.action(Settings.ACTION_SETTINGS));
            Nav.longToast(this, "Device Preferences → Accessibility → “" + getString(R.string.home_override_label) + "”");
        }));
        o.add(close());
        sheet("TJLauncher remote & Home button", why + "\n\nIn Settings, choose Device Preferences → Accessibility → “"
                + getString(R.string.home_override_label) + "” and turn it on. Android warns that it can observe your "
                + "actions; TJLauncher only sees remote buttons and which app is in front, never what's on screen."
                + "\n\nFrom a computer instead:\n" + "adb shell settings put secure enabled_accessibility_services "
                + HomeButtonService.component(this).flattenToString(), o);
    }

    // ---------------------------------------------------------------- home rows

    private void showRows() {
        List<Prefs.Row> rows = Prefs.rows(this);
        List<OptionsSheet.Option> o = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            final int idx = i;
            Prefs.Row r = rows.get(i);
            o.add(opt(R.drawable.ic_rows, r.name + "  (" + r.pkgs.size() + ")", () -> showRow(idx)));
        }
        o.add(opt(R.drawable.ic_add, "New row…", () -> Ui.prompt(this, "Name the new row", "", "e.g. Music, Kids, Games", name -> {
            Prefs.addRow(this, name);
            updateTJLauncherTiles();
            Nav.toast(this, "Added “" + name + "”. Move apps into it with Hold OK on Home.");
        })));
        o.add(close());
        sheet("Home rows", "Group your apps into rows on Home, like Streaming, Music or Games. Choose a row to "
                + "rename, move or delete it. To put an app in a row, hold OK on it on Home → Move to another row.", o);
    }

    private void showRow(int i) {
        List<Prefs.Row> rows = Prefs.rows(this);
        Prefs.Row r = rows.get(i);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_tune, "Rename", () -> Ui.prompt(this, "Rename row", r.name, "", name -> {
            Prefs.renameRow(this, i, name);
            showRows();
        })));
        if (i > 0) o.add(opt(R.drawable.ic_move, "Move up", () -> { Prefs.moveRow(this, i, -1); showRows(); }));
        if (i < rows.size() - 1) o.add(opt(R.drawable.ic_move, "Move down", () -> { Prefs.moveRow(this, i, 1); showRows(); }));
        if (rows.size() > 1) o.add(opt(R.drawable.ic_delete, "Delete row", () -> {
            Prefs.deleteRow(this, i);
            updateTJLauncherTiles();
            Nav.toast(this, "Deleted “" + r.name + "”. Its apps moved to “" + Prefs.rows(this).get(0).name + "”.");
        }));
        o.add(opt(R.drawable.ic_remove, "Back", this::showRows));
        sheet(r.name, r.pkgs.size() + (r.pkgs.size() == 1 ? " app" : " apps")
                + (rows.size() > 1 ? ". Deleting a row moves its apps to the first row; nothing is uninstalled." : ""), o);
    }

    // ---------------------------------------------------------------- jellyfin

    private void showJellyfin() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        if (Jellyfin.signedIn(this)) {
            boolean on = Jellyfin.enabled(this);
            o.add(opt(on ? R.drawable.ic_remove : R.drawable.ic_add, on ? "Hide rows on Home" : "Show rows on Home", () -> {
                Jellyfin.setRowsShown(this, !on);
                updateTJLauncherTiles();
            }));
            o.add(opt(R.drawable.ic_refresh, "Connect to a different server", this::connectJellyfin));
            o.add(opt(R.drawable.ic_delete, "Sign out", () -> {
                Jellyfin.signOut(this);
                updateTJLauncherTiles();
            }));
            o.add(close());
            sheet("Jellyfin", "Signed in as " + Jellyfin.userName(this) + " on " + Jellyfin.server(this)
                    + ". Home shows your Continue watching; OK on one opens it in the Jellyfin app.", o);
        } else {
            o.add(opt(R.drawable.ic_add, "Connect", this::connectJellyfin));
            o.add(close());
            sheet("Jellyfin", "Show your Continue watching from Jellyfin on TJLauncher's Home screen. "
                    + "You'll enter your server's address, then approve TJLauncher with a Quick Connect code — no password needed.", o);
        }
    }

    /** Looks for servers on the network first, so most people never have to type an address. */
    private void connectJellyfin() {
        Nav.toast(this, "Looking for Jellyfin servers…");
        Bg.run(() -> {
            List<String> found = Jellyfin.discover(this);
            Bg.ui(() -> {
                String last = Jellyfin.server(this);
                if (found.isEmpty() && last.isEmpty()) { typeServer(); return; }
                List<OptionsSheet.Option> o = new ArrayList<>();
                List<String> addrs = new ArrayList<>();
                for (String f : found) {
                    String[] p = f.split("\t", 2);
                    addrs.add(p[0]);
                    o.add(opt(R.drawable.ic_jellyfin, p[1] + " · " + p[0].replaceFirst("^https?://", ""), () -> startQuickConnect(p[0])));
                }
                if (!last.isEmpty() && !addrs.contains(last)) {
                    o.add(opt(R.drawable.ic_jellyfin, "Last used · " + last.replaceFirst("^https?://", ""), () -> startQuickConnect(last)));
                }
                o.add(opt(R.drawable.ic_tune, "Type an address…", this::typeServer));
                o.add(close());
                sheet("Choose your Jellyfin server", found.isEmpty()
                        ? "No servers answered on this network. Use the last one, or type its address."
                        : "Found on your network:", o);
            });
        });
    }

    private void typeServer() {
        String last = Jellyfin.server(this);
        Ui.prompt(this, "Jellyfin server address", last.isEmpty() ? "http://" : last,
                "e.g. http://192.168.1.10:8096", typed -> startQuickConnect(Jellyfin.normalise(typed)));
    }

    private void startQuickConnect(String server) {
        Nav.toast(this, "Connecting to " + server.replaceFirst("^https?://", "") + "…");
        Bg.run(() -> {
            try {
                String name = Jellyfin.serverName(this, server);
                String[] qc = Jellyfin.quickConnectStart(this, server);
                Bg.ui(() -> waitForApproval(server, name, qc[0], qc[1]));
            } catch (Exception e) {
                Bg.ui(() -> Nav.longToast(this, "Couldn't connect: " + e.getMessage()
                        + ". Check the address, and that Quick Connect is on in Jellyfin's dashboard."));
            }
        });
    }

    private Runnable qcPoll;

    private void waitForApproval(String server, String name, String secret, String code) {
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_remove, "Cancel", () -> Bg.MAIN.removeCallbacks(qcPoll)));
        // The code is the title, so it's big and easy to read from the couch.
        sheet(code.replaceAll("(\\d{3})(?=\\d)", "$1 "), "Enter this Quick Connect code in Jellyfin (" + name
                + ") on your phone or computer: your profile → Quick Connect.\n\nThis panel closes by itself once "
                + "you've approved it.", o);
        final long until = System.currentTimeMillis() + 5 * 60_000;
        qcPoll = new Runnable() {
            @Override public void run() {
                if (System.currentTimeMillis() > until || sheet == null || !sheet.isShowing()) return;
                Bg.run(() -> {
                    boolean ok;
                    try { ok = Jellyfin.quickConnectPoll(SettingsActivity.this, server, secret); } catch (Exception e) { ok = false; }
                    boolean done = ok;
                    Bg.ui(() -> {
                        if (done) {
                            if (sheet != null) sheet.dismiss();
                            updateTJLauncherTiles();
                            Nav.longToast(SettingsActivity.this, "Connected to Jellyfin as " + Jellyfin.userName(SettingsActivity.this));
                        } else {
                            Bg.MAIN.postDelayed(qcPoll, 3000);
                        }
                    });
                });
            }
        };
        Bg.MAIN.postDelayed(qcPoll, 3000);
    }

    // ---------------------------------------------------------------- now playing / audio

    private void showNowPlaying() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(close());
        if (NowPlayingService.enabled(this)) {
            sheet("Now playing", "On. When music or a video is playing in another app, Home shows it at the top "
                    + "with play/pause, next, and a button to go back to the app.", o);
        } else {
            sheet("Now playing", "Shows what's playing in other apps (like music in the background) at the top of "
                    + "Home, with controls. Android only lets an app see that with “notification access”, and TVs have no "
                    + "screen to grant it, so it's a one-time command from a computer:\n\n"
                    + "adb shell cmd notification allow_listener " + NowPlayingService.component(this).flattenToString()
                    + "\n\nTo turn it off again: the same with disallow_listener.", o);
        }
    }

    private void showAudio() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        if (AudioStatus.available(this)) {
            boolean pop = Prefs.showAudioPopup(this);
            o.add(opt(pop ? R.drawable.ic_remove : R.drawable.ic_add,
                    pop ? "Don't show it when playback starts" : "Also show it when playback starts", () -> {
                if (!pop && !HomeButtonService.enabled(this)) {
                    Prefs.setShowAudioPopup(this, true);
                    explainAccessibility("To show the audio format over other apps when playback starts, TJLauncher's "
                            + "accessibility service needs to be on.");
                    return;
                }
                Prefs.setShowAudioPopup(this, !pop);
                Nav.toast(this, pop ? "Off" : "On: you'll see the format a few seconds after playback starts");
            }));
            o.add(close());
            Bg.run(() -> {
                String now = AudioStatus.current();
                Bg.ui(() -> sheet("Audio format", "On. Home shows what your TV box is sending to your TV or receiver, "
                        + "e.g. Dolby Atmos, Dolby Digital 5.1 or Stereo.\n\nRight now: "
                        + (now == null ? "nothing playing" : now), o));
            });
        } else {
            o.add(close());
            sheet("Audio format", "Shows what your TV box is sending to your TV or receiver — Dolby Atmos, Dolby "
                    + "Digital 5.1, PCM 5.1 or Stereo — on Home, and optionally for a moment when playback starts. "
                    + "Android has no setting for this; it's a one-time command from a computer:\n\n" + AudioStatus.GRANT, o);
        }
    }

    // ---------------------------------------------------------------- keyboard

    private void showKeyboard() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        String adb = "adb shell ime enable " + TJKeyboard.id(this) + "\nadb shell ime set " + TJKeyboard.id(this);
        if (TJKeyboard.isDefault(this)) {
            o.add(opt(R.drawable.ic_tune, "Choose another keyboard", this::pickKeyboard));
            o.add(close());
            sheet("Keyboard", "On. Search boxes and text fields in every app use TJLauncher's keyboard: arrows move, "
                    + "OK types, hold OK for capitals and symbols, BACK closes it.", o);
            return;
        }
        if (TJKeyboard.enabled(this)) {
            o.add(opt(R.drawable.ic_edit, "Use TJLauncher's keyboard", this::pickKeyboard));
        } else {
            o.add(opt(R.drawable.ic_tune, "Open keyboard settings", () -> {
                if (!Nav.startAny(this, Nav.action(Settings.ACTION_INPUT_METHOD_SETTINGS))) {
                    Nav.startAny(this, Nav.action(Settings.ACTION_SETTINGS));
                }
                Nav.longToast(this, "Turn on “" + getString(R.string.keyboard_label) + "”, then pick it as the keyboard");
            }));
        }
        o.add(close());
        sheet("Keyboard", "Use TJLauncher's D-pad keyboard in every app, instead of the TV's keyboard or "
                + "\u201ctype on your phone\u201d.\n\n"
                + (TJKeyboard.enabled(this) ? "It's turned on; choose it as the keyboard below."
                   : "In Settings, turn on “" + getString(R.string.keyboard_label) + "” and make it the current keyboard "
                   + "(Device Preferences → Keyboard on most TVs).")
                + "\n\nFrom a computer instead:\n" + adb, o);
    }

    private void pickKeyboard() {
        getSystemService(android.view.inputmethod.InputMethodManager.class).showInputMethodPicker();
    }

    // ---------------------------------------------------------------- remote shortcuts

    private void showShortcuts() {
        List<Shortcuts.Shortcut> all = Shortcuts.all(this);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_add, "Add a shortcut", this::captureKey));
        for (int i = 0; i < all.size(); i++) {
            final int idx = i;
            o.add(opt(R.drawable.ic_delete, "Remove: " + Shortcuts.describe(this, all.get(i)), () -> {
                Shortcuts.remove(this, idx);
                updateTJLauncherTiles();
                showShortcuts();
            }));
        }
        if (!HomeButtonService.enabled(this)) {
            o.add(opt(R.drawable.ic_tune, "Make them work in every app", () -> explainAccessibility(
                    "Remote shortcuts work on TJLauncher's Home screen already. To use them inside other apps too, "
                            + "TJLauncher's accessibility service needs to be on.")));
        }
        o.add(close());
        sheet("Remote shortcuts", "Open an app with a press, double press or long press of a remote button. "
                + "Double and long presses keep the button's normal job for media keys; on other buttons, the shortcut "
                + "takes the button over.", o);
    }

    private void captureKey() {
        capturing = true;
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_remove, "Cancel", () -> capturing = false));
        sheet("Press a remote button", "Press the button you want to use, e.g. play/pause, a colour button or an "
                + "app button on your remote. (The arrows, OK, Back and Home can't be used.)", o);
    }

    private void onKeyCaptured(int key) {
        capturing = false;
        if (sheet != null) sheet.dismiss();
        List<OptionsSheet.Option> o = new ArrayList<>();
        boolean replay = Shortcuts.replayable(key);
        for (int g = 0; g < Shortcuts.GESTURES.length; g++) {
            final int gesture = g;
            String hint = g == Shortcuts.PRESS ? " (replaces the button)" : replay ? "" : " (button stops working normally)";
            o.add(opt(R.drawable.ic_remote, Shortcuts.GESTURES[g] + hint, () ->
                    pickApp("Open which app?", null, pkg -> {
                        Shortcuts.put(this, new Shortcuts.Shortcut(key, gesture, pkg));
                        updateTJLauncherTiles();
                        Nav.toast(this, "Saved: " + Shortcuts.describe(this, new Shortcuts.Shortcut(key, gesture, pkg)));
                    })));
        }
        o.add(opt(R.drawable.ic_remove, "Cancel", () -> {}));
        sheet(Shortcuts.keyName(key), "How should this button open the app?", o);
    }

    // ---------------------------------------------------------------- start-up app

    private void showStartup() {
        String pkg = Prefs.startupPkg(this);
        boolean boot = Prefs.startupOnBoot(this), wake = Prefs.startupOnWake(this);
        AppInfo a = pkg.isEmpty() ? null : AppRepo.find(this, pkg);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(opt(R.drawable.ic_rocket, a == null ? "Choose an app" : "Change app (" + a.label + ")", () ->
                pickApp("Open at start-up", "None", p -> {
                    Prefs.setStartup(this, p, boot, wake);
                    updateTJLauncherTiles();
                })));
        if (a != null) {
            o.add(opt(boot ? R.drawable.ic_remove : R.drawable.ic_add,
                    boot ? "Don't open it when the TV starts" : "Open it when the TV starts", () -> {
                Prefs.setStartup(this, pkg, !boot, wake);
                updateTJLauncherTiles();
            }));
            o.add(opt(wake ? R.drawable.ic_remove : R.drawable.ic_add,
                    wake ? "Don't open it when the TV wakes up" : "Also open it when the TV wakes up", () -> {
                Prefs.setStartup(this, pkg, boot, !wake);
                updateTJLauncherTiles();
                if (!wake && !HomeButtonService.enabled(this)) {
                    explainAccessibility("To notice the TV waking up, TJLauncher's accessibility service needs to be on.");
                }
            }));
        }
        o.add(close());
        sheet("Start-up app", a == null ? "Open an app automatically — for example live TV — when the TV starts."
                : a.label + " opens " + (boot && wake ? "when the TV starts and when it wakes up."
                : wake ? "when the TV wakes up." : boot ? "when the TV starts." : "— both options are off."), o);
    }

    // ---------------------------------------------------------------- default launcher

    private String launcherStatus() {
        List<String> rivals = Launchers.otherHomeOverrides(this);
        if (!rivals.isEmpty() && !Launchers.tjLauncherIsHome(this)) {
            return Launchers.label(this, rivals.get(0)) + " is taking over the Home button · press for options";
        }
        if (Launchers.tjLauncherIsHome(this)) return "TJLauncher is your Home screen";
        if (HomeButtonService.enabled(this)) return "TJLauncher takes the Home button (Home button override is on)";
        ResolveInfo over = Launchers.overriding(this);
        if (over != null) {
            return Launchers.label(this, over.activityInfo.packageName) + " keeps the Home button · press for options";
        }
        return "Using " + Launchers.label(this, Launchers.currentPkg(this)) + " · press to switch";
    }

    /**
     * The Default launcher options. Cases: TJLauncher is the Home app; TJLauncher's Home button override
     * is on; another launcher outranks TJLauncher so Android ignores the user's choice (fixed with the
     * override, or by turning that launcher off from a computer); or the user can simply pick in
     * Android's prompt. Another launcher's own Home-button takeover (e.g. Projectivy) is pointed
     * out in every case, since it would keep opening instead of TJLauncher.
     */
    private void showLauncherOptions() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        StringBuilder sub = new StringBuilder();
        ResolveInfo over = Launchers.overriding(this);
        String off = Launchers.disabledStock(this);
        boolean overrideOn = HomeButtonService.enabled(this);

        if (Launchers.tjLauncherIsHome(this)) {
            if (off != null) {
                String name = Launchers.label(this, off);
                sub.append("TJLauncher answers the Home button because ").append(name).append(" is turned off. To switch back, turn ")
                        .append(name).append(" on again from a computer:\n\n").append(Launchers.enableCommand(this, off));
            } else {
                sub.append("TJLauncher answers the Home button. Android asks you to confirm any change.");
                if (!Launchers.others(this).isEmpty()) {
                    ResolveInfo stock = Launchers.stock(this);
                    String name = Launchers.label(this, stock.activityInfo.packageName);
                    o.add(new OptionsSheet.Option(R.drawable.ic_refresh, "Switch back to " + name,
                            () -> Launchers.openPicker(this)));
                    o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
                }
            }
        } else if (overrideOn) {
            sub.append("TJLauncher opens when you press Home, using its Home button override (an Accessibility setting). "
                    + "Turn it off in Accessibility settings to go back to the device's normal Home button.");
            o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Turn off Home button override", this::openOverrideSettings));
            if (over != null) {
                String name = Launchers.label(this, over.activityInfo.packageName);
                o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
            }
        } else if (over != null) {
            String pkg = over.activityInfo.packageName;
            String name = Launchers.label(this, pkg);
            sub.append(Launchers.tjLauncherChosen(this) ? "You chose TJLauncher, but on" : "On").append(" this device ").append(name)
                    .append(" always takes the Home button, whatever you choose. Two ways round it:\n\n")
                    .append("• Home button override: TJLauncher catches the Home button itself. You turn it on in Accessibility settings, and off again there.\n\n")
                    .append("• Or turn ").append(name).append(" off from a computer:\n").append(Launchers.disableCommand(this, pkg))
                    .append("\nNothing is uninstalled. To undo it:\n").append(Launchers.enableCommand(this, pkg));
            o.add(new OptionsSheet.Option(R.drawable.ic_star, "Use Home button override", this::explainOverride));
            o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + name, () -> Launchers.openStock(this)));
        } else {
            String cur = Launchers.label(this, Launchers.currentPkg(this));
            sub.append("The Home button opens ").append(cur).append(". Android asks you to confirm any change, and you can switch back at any time.");
            o.add(new OptionsSheet.Option(R.drawable.ic_star, "Use TJLauncher as Home screen", () -> Launchers.requestTJLauncher(this)));
            if (!Launchers.others(this).isEmpty()) {
                o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + Launchers.label(this,
                        Launchers.stock(this).activityInfo.packageName), () -> Launchers.openStock(this)));
            }
        }

        List<String> rivals = Launchers.otherHomeOverrides(this);
        if (!rivals.isEmpty()) {
            String names = Launchers.label(this, rivals.get(0)) + (rivals.size() > 1 ? " and others" : "");
            sub.append("\n\n").append(names).append(" is also taking over the Home button through Accessibility settings, "
                    + "so it may open instead of TJLauncher. Turn its Accessibility service off to stop it (the app stays installed).");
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
            Nav.longToast(this, "Device Preferences → Accessibility → “" + getString(R.string.home_override_label) + "”");
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Cancel", () -> {}));
        sheet = new OptionsSheet(this, root, scroll, "Home button override",
                "Android will ask you to allow \u201c" + getString(R.string.home_override_label) + "\u201d as an Accessibility service and warn that it "
                        + "can observe your actions. TJLauncher uses it only to catch the Home button and to see which app is "
                        + "in front; it doesn't read anything on screen. You can turn it off in the same place at any time.",
                null, o);
        sheet.show();
    }

    private void openOverrideSettings() {
        if (!HomeButtonService.openSettings(this)) Nav.toast(this, "Accessibility settings aren't available on this device");
    }

    // ---------------------------------------------------------------- updates

    /** Settings → Updates: checks straight away (unless an update is already found or running). */
    private void openUpdates() {
        Updater.Phase p = Updater.phase();
        if (p != Updater.Phase.FOUND && !Updater.busy()) Updater.check(this);
        showUpdates();
    }

    private void onUpdateChanged() {
        updateTJLauncherTiles();
        if (updSheet == null || !updSheet.isShowing()) return;
        Updater.Phase p = Updater.phase();
        if (p == updShown && p == Updater.Phase.DOWNLOADING) {
            updSheet.setSubtitle(progress());
        } else if (p != updShown) {
            updSheet.dismiss();
            showUpdates();
        }
    }

    private String progress() {
        long got = Updater.got(), size = Updater.size();
        String mb = String.format(java.util.Locale.US, "%.1f", got / 1048576.0);
        if (size <= 0) return mb + " MB downloaded";
        return mb + " of " + String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0)
                + " · " + (int) (100 * got / size) + "%";
    }

    private void showUpdates() {
        Updater.Phase p = Updater.phase();
        String cur = Updater.current(this), nv = Updater.newer();
        List<OptionsSheet.Option> o = new ArrayList<>();
        String title, sub;
        switch (p) {
            case FOUND:
                title = "Version " + nv + " is ready";
                String notes = Updater.notes();
                sub = "You have " + cur + "."
                        + (Updater.size() > 0 ? String.format(java.util.Locale.US, " Download %.1f MB.", Updater.size() / 1048576.0) : "")
                        + (notes == null || notes.isEmpty() ? "" : "\n\n" + (notes.length() > 600 ? notes.substring(0, 600) + "…" : notes));
                if (Updater.installable()) {
                    o.add(opt(R.drawable.ic_update, "Update now", () -> {
                        Updater.install(this);
                        showUpdates();
                    }));
                } else {
                    sub += "\n\nThis release can't be installed from here. Get it from " + Updater.PAGE;
                }
                o.add(opt(R.drawable.ic_remove, "Later", Updater::dismiss));
                break;
            case DOWNLOADING:
                title = "Downloading " + nv;
                sub = progress();
                o.add(opt(R.drawable.ic_stop, "Cancel", Updater::cancel));
                break;
            case INSTALLING:
                title = "Installing " + nv;
                sub = "Confirm on the next screen. TJLauncher closes and comes back as the new version.";
                o.add(close());
                break;
            case LATEST:
                title = "You're up to date";
                sub = "TJLauncher " + cur + " is the newest version.";
                o.add(opt(R.drawable.ic_remove, "Close", Updater::dismiss));
                break;
            case FAILED:
                title = "Update failed";
                sub = Updater.error() + "\n\nDownload page: " + Updater.PAGE;
                o.add(opt(R.drawable.ic_refresh, "Try again", () -> {
                    Updater.check(this);
                    showUpdates();
                }));
                o.add(opt(R.drawable.ic_remove, "Close", Updater::dismiss));
                break;
            default:
                title = "Checking for updates…";
                sub = "TJLauncher " + cur + ". Looking for a newer version on GitHub.";
                o.add(close());
        }
        updShown = p;
        sheet(title, sub, o);
        updSheet = sheet;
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
        if (capturing && e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() != KeyEvent.KEYCODE_BACK
                && Shortcuts.allowed(e.getKeyCode())) {
            onKeyCaptured(e.getKeyCode());
            return true;
        }
        if (capturing && e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) capturing = false;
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
