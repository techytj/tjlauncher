package io.github.techytj.tjlauncher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.session.MediaController;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Home screen: clock and status at the top, then (when available) what's playing, Jellyfin's
 * "Continue watching", and the user's rows of apps, all scrolling vertically.
 *
 * Everything that costs anything (Jellyfin, media sessions, network and audio status) runs only
 * while Home is visible, and is dropped when an app takes over the screen.
 */
public class HomeActivity extends Activity {
    private static final int COLS = 5;
    private static final long JELLYFIN_REFRESH_MS = 2 * 60_000;
    private static final long AUDIO_POLL_MS = 5000;

    private FrameLayout root;
    private LinearLayout content, sections;
    private BackdropView backdrop;
    private GradientDrawable glow;
    private int accent = Ui.DEFAULT_ACCENT;
    private ValueAnimator accentAnim;
    private TextClock clock, date;
    private TextView heroTitle, heroSub, netLabel, audioLabel;
    private ImageView netIcon, vpnIcon;
    private LinearLayout hints;
    private ScrollView scroll;
    /** Small "Edit" / "Done" button at the end of the first app row's heading. */
    private TextView editCard;
    /** "Add apps" button beside it, shown while editing. */
    private View addAppsCard;
    /**
     * Edit mode: OK picks an app up, the D-pad carries it anywhere (across rows too), OK drops it;
     * Hold OK removes it from Home; Back or Done leaves edit mode.
     */
    private boolean editing;
    /** The app being carried, and the row it's in now; null when nothing is lifted. */
    private AppCard lifted;
    private int liftedRow;
    /** Each row's "Empty row" note (null if none), parallel to {@link #grids}. */
    private final List<View> emptyNotes = new ArrayList<>();
    private OptionsSheet sheet;
    private Object heroKey;
    private int repoVersion = -1;
    private boolean resumed;
    private int cardW, cardH, hGap, vGap;

    /** The app rows currently shown, parallel to the saved rows. */
    private final List<FavoriteGrid> grids = new ArrayList<>();
    private List<Prefs.Row> shownRows = new ArrayList<>();

    private NowPlaying nowPlaying;
    private MediaController playing;
    private View nowCard;
    private Jellyfin.Lists jf;
    private long jfAt;
    private final List<MediaCard> mediaCards = new ArrayList<>();
    private Shortcuts.Handler shortcuts;
    /** The top-bar buttons, left to right; Left/Right move along them in this order. */
    private List<View> topButtons = new ArrayList<>();

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            // Installs and updates send several of these in a row; reload once when they stop.
            Bg.MAIN.removeCallbacks(reloadApps);
            Bg.MAIN.postDelayed(reloadApps, 1500);
        }
    };

    private final Runnable reloadApps = () -> {
        AppRepo.invalidate();
        if (resumed) refresh(true);
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int usable = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.GUTTER);
        hGap = Ui.dp(this, 20);
        vGap = Ui.dp(this, 22);
        cardW = (usable - (COLS - 1) * hGap) / COLS;
        cardH = cardW * 9 / 16;
        build();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(packages, f);
        nowPlaying = new NowPlaying(this, this::onNowPlaying);
        shortcuts = new Shortcuts.Handler(this, key -> {
            if (key == KeyEvent.KEYCODE_BACK) { goTop(); return true; }
            return Shortcuts.replayMedia(this, key);
        });
        handleOpen(getIntent());
        Startup.onBoot(this);
    }

    /** Extra that opens one of TJLauncher's pages on launch: "apps" or "settings" (used by tools/ and shortcuts). */
    static final String EXTRA_OPEN = "io.github.techytj.tjlauncher.OPEN";

    private void handleOpen(Intent i) {
        String page = i == null ? null : i.getStringExtra(EXTRA_OPEN);
        if ("settings".equals(page)) Nav.page(this, SettingsActivity.class);
        else if ("apps".equals(page)) Nav.page(this, AppsActivity.class);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packages);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        loadWallpaper();
        AppRepo.refreshUsage(this);
        applyClockFormat();
        refresh(false);
        nowPlaying.start();
        startNetwork();
        Bg.MAIN.post(audioPoll);
        loadJellyfin(false);
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (lifted != null) drop();
        nowPlaying.stop();
        stopNetwork();
        Bg.MAIN.removeCallbacks(audioPoll);
        super.onPause();
    }

    /** Pressing Home while TJLauncher is the launcher: tidy up and go back to the top. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (sheet != null) sheet.dismiss();
        handleOpen(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) goTop();
    }

    private void goTop() {
        scroll.smoothScrollTo(0, 0);
        View first = firstFocusable();
        if (first != null) first.requestFocus();
    }

    private View firstFocusable() {
        if (nowCard != null && nowCard.getVisibility() == View.VISIBLE) return nowCard;
        if (!mediaCards.isEmpty()) return mediaCards.get(0);
        for (FavoriteGrid g : grids) if (!g.items().isEmpty()) return g.cell(0);
        return editCard;
    }

    // ---------------------------------------------------------------- layout

    private void build() {
        root = new FrameLayout(this);
        glow = Ui.glow(this, accent);
        root.setBackground(Ui.pageBackground(this, glow));

        backdrop = new BackdropView(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(Ui.dp(this, 660), Ui.dp(this, 400), Gravity.TOP | Gravity.END));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        // Clip so the scrolling rows tuck under the header instead of drawing over it.
        content.setClipChildren(true);
        content.setPadding(0, Ui.dp(this, 30), 0, 0);

        // Top bar: clock and status on the left, actions on the right, focused item's name centred.
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.TOP);
        top.setClipChildren(false);
        LinearLayout clockCol = new LinearLayout(this);
        clockCol.setOrientation(LinearLayout.VERTICAL);
        clock = new TextClock(this);
        style(clock, 52, Ui.TEXT, Ui.LIGHT);
        clock.setLetterSpacing(-0.01f);
        clockCol.addView(clock);
        date = new TextClock(this);
        style(date, 15, Ui.TEXT2, Ui.REGULAR);
        date.setFormat12Hour("EEEE, MMMM d");
        date.setFormat24Hour("EEEE, MMMM d");
        LinearLayout.LayoutParams dlp = Ui.wrap();
        dlp.topMargin = Ui.dp(this, 6);
        clockCol.addView(date, dlp);
        top.addView(clockCol);
        top.addView(Ui.spacer(this));
        // Buttons on the right with the network and sound status under them.
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.END);
        rightCol.setClipChildren(false);
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setClipChildren(false);
        rightCol.addView(pillRow, Ui.wrap());
        top.addView(rightCol, Ui.wrap());

        PillButton search = new PillButton(this, R.drawable.ic_search, "Search");
        search.setOnClickListener(v -> Nav.search(this));
        PillButton apps = new PillButton(this, R.drawable.ic_apps, "All apps");
        apps.setOnClickListener(v -> Nav.page(this, AppsActivity.class));
        PillButton settings = new PillButton(this, R.drawable.ic_settings, "Settings");
        settings.setOnClickListener(v -> Nav.page(this, SettingsActivity.class));
        List<View> pills = new ArrayList<>(java.util.Arrays.asList(search, apps));
        // The TV's HDMI inputs, only on TVs with Android TV / Google TV built in.
        if (Inputs.supported(this)) {
            PillButton inputs = new PillButton(this, R.drawable.ic_tv, "Inputs");
            inputs.setOnClickListener(v -> showInputs());
            pills.add(inputs);
        }
        // Picture-in-picture, only on devices that support it (SHIELD and most Android TV 8+).
        if (Pip.supported(this)) {
            PillButton pip = new PillButton(this, R.drawable.ic_pip, "PiP");
            pip.setOnClickListener(v -> showPip());
            pills.add(pip);
        }
        pills.add(settings);
        topButtons = pills;
        for (View v : pills) {
            v.setOnFocusChangeListener((x, f) -> {
                if (f) {
                    hero(x, ((PillButton) x).getContentDescription().toString());
                    Ui.setHints(hints, "OK", "Open");
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
            lp.leftMargin = Ui.dp(this, 10);
            lp.topMargin = Ui.dp(this, 8);
            pillRow.addView(v, lp);
        }
        FrameLayout bar = new FrameLayout(this);
        bar.setClipChildren(false);
        bar.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Network and sound status pinned to the right edge under the buttons. It sits on its
        // own so the buttons growing when focused can't push it around.
        FrameLayout.LayoutParams stl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        stl.topMargin = Ui.dp(this, 70);
        bar.addView(statusLine(), stl);
        LinearLayout heroCol = new LinearLayout(this);
        heroCol.setOrientation(LinearLayout.VERTICAL);
        heroCol.setGravity(Gravity.CENTER_HORIZONTAL);
        heroTitle = Ui.text(this, 30, Ui.TEXT, Ui.MEDIUM);
        heroTitle.setSingleLine(true);
        heroTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroTitle.setGravity(Gravity.CENTER);
        heroCol.addView(heroTitle, Ui.matchWrap());
        heroSub = Ui.text(this, 15, Ui.TEXT2, Ui.REGULAR);
        heroSub.setSingleLine(true);
        heroSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.topMargin = Ui.dp(this, 8);
        heroCol.addView(heroSub, slp);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        // Keep clear of the clock on the left and the buttons on the right.
        tlp.leftMargin = Ui.dp(this, 230);
        tlp.rightMargin = Ui.dp(this, pills.size() > 3 ? 290 : 230);
        bar.addView(heroCol, tlp);
        content.addView(bar, Ui.gutter(this, 0));

        // Remote hints for whatever is focused, right-aligned under the bar.
        hints = new LinearLayout(this);
        hints.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hl = Ui.gutter(this, 14);
        content.addView(hints, hl);
        appHints();

        // Everything below scrolls vertically under the fixed header.
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Ui.dp(this, 30));
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);
        sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        sections.setClipChildren(false);
        sections.setClipToPadding(false);
        int pad = Ui.dp(this, Ui.GUTTER);
        sections.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 34));
        scroll.addView(sections, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));


        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private View statusLine() {
        LinearLayout s = new LinearLayout(this);
        s.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        // Sound: an icon for the output mode with a short label ("Atmos", "5.1", "Stereo").
        audioLabel = Ui.text(this, 13, Ui.TEXT2, Ui.MEDIUM);
        audioLabel.setCompoundDrawablePadding(Ui.dp(this, 6));
        audioLabel.setVisibility(View.GONE);
        LinearLayout.LayoutParams al = Ui.wrap();
        al.rightMargin = Ui.dp(this, 16);
        s.addView(audioLabel, al);
        // VPN: a key (Android's own VPN symbol) just left of the network icon, only while one is on.
        vpnIcon = new ImageView(this);
        vpnIcon.setImageDrawable(Ui.tinted(this, R.drawable.ic_vpn, 0xFF4FC3F7));
        vpnIcon.setContentDescription("VPN connected");
        vpnIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        vl.rightMargin = Ui.dp(this, 10);
        s.addView(vpnIcon, vl);
        // Network: just an icon, green when connected, amber without internet, red when offline.
        netIcon = new ImageView(this);
        s.addView(netIcon, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        netLabel = Ui.text(this, 13, Ui.TEXT3, Ui.REGULAR); // kept for the description only
        return s;
    }

    private LinearLayout.LayoutParams statusLp() {
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.topMargin = Ui.dp(this, 8);
        return lp;
    }

    private Drawable sized(int res, int dp, int color) {
        Drawable d = Ui.tinted(this, res, color);
        d.setBounds(0, 0, Ui.dp(this, dp), Ui.dp(this, dp));
        return d;
    }

    private static void style(TextView t, float sp, int color, android.graphics.Typeface tf) {
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
    }

    private void applyClockFormat() {
        String f = Prefs.clock24(this) ? "HH:mm" : "h:mm";
        clock.setFormat12Hour(f);
        clock.setFormat24Hour(f);
    }

    private void appHints() {
        if (lifted != null) Ui.setHints(hints, "◀ ▲ ▼ ▶", "Move", "OK", "Place");
        else if (editing) Ui.setHints(hints, "OK", "Move", "HOLD OK", "Remove", "BACK", "Done");
        else Ui.setHints(hints, "OK", "Open", "HOLD OK", "Options");
    }

    private TextView sectionLabel(String text, int topDp) {
        TextView l = Ui.label(this, text);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(this, topDp);
        lp.bottomMargin = Ui.dp(this, 14);
        l.setLayoutParams(lp);
        return l;
    }

    // ---------------------------------------------------------------- sections

    /** Focus to restore after everything was dropped in the background: section key and index. */
    private String restoreKey;
    private int restoreIdx;

    /**
     * Rebuilds the scrolling sections if anything changed (or {@code force}). Order: Now playing,
     * Continue watching, then each app row.
     */
    private void refresh(boolean force) {
        List<Prefs.Row> rows = Prefs.rows(this);
        boolean changed = force || repoVersion != AppRepo.version() || grids.size() != rows.size()
                || sections.getChildCount() == 0;
        if (!changed) {
            for (int i = 0; i < rows.size(); i++) {
                if (!rows.get(i).name.equals(shownRows.get(i).name)
                        || !grids.get(i).sameAs(Prefs.rowApps(this, rows.get(i)))) { changed = true; break; }
            }
        }
        if (!changed) return;
        String[] focus = focusKey();
        boolean atTop = scroll.getScrollY() == 0;
        rebuild(rows);
        repoVersion = AppRepo.version();
        if (restoreKey != null) { focus = new String[]{restoreKey, String.valueOf(restoreIdx)}; restoreKey = null; }
        restoreFocus(focus);
        // New sections (e.g. Jellyfin arriving) shouldn't push the page down under the user.
        if (atTop) scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void rebuild(List<Prefs.Row> rows) {
        sections.removeAllViews();
        grids.clear();
        emptyNotes.clear();
        mediaCards.clear();
        shownRows = rows;

        nowCard = buildNowCard();
        sections.addView(nowCard);
        onNowPlaying(playing);

        if (jf != null && Jellyfin.enabled(this) && Jellyfin.appInstalled(this)) {
            addMediaRow("Continue watching", jf.resume, "resume");
        }

        for (int r = 0; r < rows.size(); r++) {
            Prefs.Row row = rows.get(r);
            TextView label = sectionLabel(row.name, sections.getChildCount() == 1 ? 6 : 28);
            if (r == 0) {
                // Heading with a quiet "Edit" button at its right end.
                LinearLayout head = new LinearLayout(this);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.setLayoutParams(label.getLayoutParams());
                label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                head.addView(label);
                addAppsCard = headButton(R.drawable.ic_add, "Add apps", "Add apps to Home",
                        "Choose apps from All apps", () -> Nav.page(this, AppsActivity.class));
                addAppsCard.setVisibility(editing ? View.VISIBLE : View.GONE);
                LinearLayout.LayoutParams alp = Ui.wrap();
                alp.rightMargin = Ui.dp(this, 8);
                head.addView(addAppsCard, alp);
                editCard = headButton(R.drawable.ic_edit, editing ? "Done" : "Edit", null, null, () -> setEditing(!editing));
                head.addView(editCard, Ui.wrap());
                sections.addView(head);
            } else {
                sections.addView(label);
            }
            final int index = r;
            FavoriteGrid g = new FavoriteGrid(this, COLS, cardW, cardH, hGap, vGap, new FavoriteGrid.Listener() {
                @Override public void onCardFocused(AppCard card) { focusApp(card); }
                @Override public void onCardClicked(AppCard card) {
                    // A beat before opening, so the card can spring back from the press.
                    if (editing) lift(card, index); else card.postDelayed(() -> Nav.launch(HomeActivity.this, card.app), CardPop.OPEN_DELAY_MS);
                }
                @Override public void onCardLongPressed(AppCard card) {
                    if (editing) removeFromHome(card, index); else showOptions(card, index);
                }
            });
            g.setItems(Prefs.rowApps(this, row));
            grids.add(g);
            sections.addView(g.view, Ui.wrap());
            TextView empty = Ui.text(this, "Empty row · press Edit, pick an app up with OK and carry it here",
                    13, Ui.TEXT3, Ui.REGULAR);
            empty.setVisibility(g.items().isEmpty() ? View.VISIBLE : View.GONE);
            sections.addView(empty, Ui.matchWrap());
            emptyNotes.add(empty);
        }
    }

    /** A quiet pill button for the first row's heading (Edit / Done, Add apps). */
    private TextView headButton(int icon, String text, String heroTitle, String heroSub, Runnable click) {
        TextView b = Ui.text(this, text, 14, Ui.TEXT2, Ui.MEDIUM);
        b.setCompoundDrawablePadding(Ui.dp(this, 6));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(sized(icon, 16, Ui.TEXT2), null, null, null);
        int h = Ui.dp(this, 14), v = Ui.dp(this, 6);
        b.setPadding(h, v, h, v);
        b.setFocusable(true);
        b.setClickable(true);
        GradientDrawable bg = Ui.round(0x00FFFFFF, Ui.dp(this, 16));
        b.setBackground(bg);
        b.setOnFocusChangeListener((x, f) -> {
            bg.setColor(f ? 0xFFFFFFFF : 0x00FFFFFF);
            b.setTextColor(f ? Ui.INK : Ui.TEXT2);
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(sized(icon, 16, f ? Ui.INK : Ui.TEXT2), null, null, null);
            if (f) {
                if (heroTitle != null) hero(x, heroTitle, heroSub);
                else if (editing) hero(x, "Done editing", "Back to opening apps with OK");
                else hero(x, "Edit Home screen", "Move apps anywhere, between rows, or remove them");
                Ui.setHints(hints, "OK", "Open");
            }
        });
        b.setOnClickListener(x -> click.run());
        return b;
    }

    // ---------------------------------------------------------------- edit mode

    private void setEditing(boolean on) {
        if (lifted != null) drop();
        editing = on;
        if (editCard != null) {
            editCard.setText(on ? "Done" : "Edit");
            heroKey = null;
            if (editCard.isFocused()) editCard.getOnFocusChangeListener().onFocusChange(editCard, true);
        }
        if (addAppsCard != null) addAppsCard.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            // Start on the first app so OK picks it up straight away.
            for (FavoriteGrid g : grids) if (!g.items().isEmpty()) { g.cell(0).requestFocus(); break; }
            Nav.toast(this, "Editing Home · OK picks an app up · Hold OK removes it · Back when done");
        }
        View f = getCurrentFocus();
        if (f instanceof AppCard) appHints();
    }

    private void lift(AppCard card, int row) {
        lifted = card;
        liftedRow = row;
        card.requestFocus();
        card.setMoving(true);
        hero(card, card.app.label, "Carry it with the arrows, across rows too · OK to place it");
        appHints();
    }

    /** Arrow keys while an app is lifted: within its row, or on into the row above or below. */
    private void carry(int key) {
        FavoriteGrid g = grids.get(liftedRow);
        int cols = g.cols(), n = g.items().size(), i = g.items().indexOf(lifted.app);
        int line = i / cols, col = i % cols, lastLine = (n - 1) / cols;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (i > 0) g.moveTo(lifted, i - 1);
                else if (liftedRow > 0) carryTo(liftedRow - 1, Integer.MAX_VALUE);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (i < n - 1) g.moveTo(lifted, i + 1);
                else if (liftedRow < grids.size() - 1) carryTo(liftedRow + 1, 0);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (line > 0) g.moveTo(lifted, i - cols);
                else if (liftedRow > 0) {
                    int m = grids.get(liftedRow - 1).items().size();
                    int lastStart = m == 0 ? 0 : ((m - 1) / cols) * cols;
                    carryTo(liftedRow - 1, lastStart + col);
                }
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (line < lastLine) g.moveTo(lifted, Math.min(i + cols, n - 1));
                else if (liftedRow < grids.size() - 1) carryTo(liftedRow + 1, col);
                break;
        }
    }

    private void carryTo(int row, int index) {
        AppCard card = lifted;
        grids.get(liftedRow).take(card);
        emptyNotes.get(liftedRow).setVisibility(grids.get(liftedRow).items().isEmpty() ? View.VISIBLE : View.GONE);
        FavoriteGrid to = grids.get(row);
        to.put(card, index);
        emptyNotes.get(row).setVisibility(View.GONE);
        liftedRow = row;
        card.requestFocus();
        card.setMoving(true);
        card.post(() -> to.reveal(card));
    }

    /** Puts the lifted app down and saves where every app now is. */
    private void drop() {
        AppCard card = lifted;
        lifted = null;
        card.setMoving(false);
        List<List<AppInfo>> layout = new ArrayList<>();
        for (FavoriteGrid g : grids) layout.add(new ArrayList<>(g.items()));
        Prefs.saveLayout(this, layout);
        if (Prefs.sortByUsage(this)) {
            // A hand-made order only sticks with Home order set to your own order.
            Prefs.setSortByUsage(this, false);
            Nav.toast(this, "Home order is now your own order (was Most used)");
        }
        refresh(true);
        appHints();
    }

    private void removeFromHome(AppCard card, int rowIndex) {
        int i = grids.get(rowIndex).indexOf(card);
        Prefs.remove(this, card.app.pkg);
        refresh(true);
        if (rowIndex < grids.size() && !grids.get(rowIndex).items().isEmpty()) grids.get(rowIndex).focusIndex(i);
        Nav.toast(this, card.app.label + " removed from Home · add it back with Add apps");
    }

    private void focusApp(AppCard card) {
        if (lifted == card) hero(card, card.app.label, "Carry it with the arrows, across rows too · OK to place it");
        else hero(card, card.app.label, editing ? "OK to move it · Hold OK to remove it from Home" : Taglines.of(card.app.pkg));
        backdrop.setBitmap(card.app.soft());
        tint(card.app.accent());
        appHints();
    }

    /** Which section and position has focus, to put it back after a rebuild. */
    private String[] focusKey() {
        View f = getCurrentFocus();
        if (f == null) return null;
        if (f == editCard) return new String[]{"edit", "0"};
        if (f == nowCard || (nowCard != null && isInside(f, nowCard))) return new String[]{"now", "0"};
        if (f instanceof MediaCard) {
            MediaCard m = (MediaCard) f;
            return new String[]{String.valueOf(m.getTag()), String.valueOf(mediaCards.indexOf(m))};
        }
        for (int i = 0; i < grids.size(); i++) {
            int idx = grids.get(i).indexOf(f);
            if (idx >= 0) return new String[]{"row" + i, String.valueOf(idx)};
        }
        return null;
    }

    private static boolean isInside(View v, View parent) {
        for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) if (p == parent) return true;
        return false;
    }

    private void restoreFocus(String[] key) {
        if (key == null) {
            View first = firstFocusable();
            if (first != null) first.requestFocus();
            return;
        }
        int idx = Integer.parseInt(key[1]);
        switch (key[0]) {
            case "edit": if (editCard != null) { editCard.requestFocus(); return; } break;
            case "now": if (nowCard.getVisibility() == View.VISIBLE) { nowCard.requestFocus(); return; } break;
            default:
                if (key[0].startsWith("row")) {
                    int r = Integer.parseInt(key[0].substring(3));
                    if (r < grids.size() && grids.get(r).focusIndex(idx)) return;
                } else {
                    for (MediaCard m : mediaCards) {
                        if (key[0].equals(m.getTag()) && mediaCards.indexOf(m) >= idx) { m.requestFocus(); return; }
                    }
                }
        }
        View first = firstFocusable();
        if (first != null) first.requestFocus();
    }

    // ---------------------------------------------------------------- now playing

    private View buildNowCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setVisibility(View.GONE);
        card.setClipChildren(false);
        return card;
    }

    /** Shows (or hides) the Now playing strip: art, title, and play/pause, next, open. */
    private void onNowPlaying(MediaController m) {
        playing = m;
        if (nowCard == null) return;
        LinearLayout holder = (LinearLayout) nowCard;
        boolean hadFocus = holder.hasFocus();
        // The card is rebuilt on every track change: remember which button had focus, so pressing
        // Next (or Previous) again doesn't need the remote to find it first.
        View was = holder.findFocus();
        Object focusKey = was == null ? null : was.getTag();
        holder.removeAllViews();
        if (m == null) {
            holder.setVisibility(View.GONE);
            return;
        }
        holder.setVisibility(View.VISIBLE);
        holder.addView(sectionLabel("Now playing", 6));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);

        // The main part: art and titles. OK plays/pauses, which is what people expect here.
        LinearLayout main = new LinearLayout(this);
        main.setGravity(Gravity.CENTER_VERTICAL);
        main.setFocusable(true);
        main.setClickable(true);
        int p = Ui.dp(this, 12);
        main.setPadding(p, p, Ui.dp(this, 20), p);
        GradientDrawable bg = Ui.round(Ui.withAlpha(0xFFFFFFFF, 0x14), Ui.dp(this, 16));
        main.setBackground(bg);
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap a = NowPlaying.art(m);
        if (a != null) art.setImageBitmap(a);
        else art.setImageDrawable(Ui.tinted(this, R.drawable.ic_music, Ui.TEXT2));
        art.setBackground(Ui.round(0xFF1A1D24, Ui.dp(this, 10)));
        art.setClipToOutline(true);
        main.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, NowPlaying.title(m), 17, Ui.TEXT, Ui.MEDIUM);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        AppInfo app = AppRepo.find(this, m.getPackageName());
        String who = NowPlaying.artist(m);
        String appName = app != null ? app.label : "";
        TextView s = Ui.text(this, who.isEmpty() ? appName : who + (appName.isEmpty() ? "" : " · " + appName),
                14, Ui.TEXT2, Ui.REGULAR);
        s.setSingleLine(true);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(t);
        LinearLayout.LayoutParams sl = Ui.wrap();
        sl.topMargin = Ui.dp(this, 4);
        texts.addView(s, sl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(this, 420), ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.leftMargin = Ui.dp(this, 16);
        main.addView(texts, tl);
        main.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0xFFFFFFFF : Ui.withAlpha(0xFFFFFFFF, 0x14));
            t.setTextColor(f ? Ui.INK : Ui.TEXT);
            s.setTextColor(f ? Ui.shade(Ui.INK, 1f) : Ui.TEXT2);
            if (f) {
                hero(v, "Now playing", appName.isEmpty() ? null : "in " + appName);
                Ui.setHints(hints, "OK", NowPlaying.playing(m) ? "Pause" : "Play", "◀ ▶", "More controls");
            }
        });
        main.setOnClickListener(v -> NowPlaying.toggle(playing));
        row.addView(main, Ui.wrap());

        if (NowPlaying.canPrevious(m)) {
            row.addView(tagged("prev", roundButton(R.drawable.ic_prev, "Previous",
                    () -> playing.getTransportControls().skipToPrevious())), roundLp());
        }
        View playPause = tagged("play", roundButton(NowPlaying.playing(m) ? R.drawable.ic_pause : R.drawable.ic_play,
                NowPlaying.playing(m) ? "Pause" : "Play", () -> NowPlaying.toggle(playing)));
        row.addView(playPause, roundLp());
        row.addView(tagged("next", roundButton(R.drawable.ic_next, "Next",
                () -> playing.getTransportControls().skipToNext())), roundLp());
        row.addView(tagged("stop", roundButton(R.drawable.ic_stop, "Stop",
                () -> playing.getTransportControls().stop())), roundLp());
        row.addView(tagged("open", roundButton(R.drawable.ic_open, "Open " + (appName.isEmpty() ? "app" : appName), () -> {
            try {
                if (playing.getSessionActivity() != null) { playing.getSessionActivity().send(); return; }
            } catch (Exception ignored) {}
            if (app != null) Nav.launch(this, app);
        })), roundLp());
        holder.addView(row, Ui.wrap());
        nowCard = holder;
        if (hadFocus) {
            View back = focusKey == null ? null : row.findViewWithTag(focusKey);
            // Previous can vanish on the first track: land on Play/Pause beside it instead.
            if (back == null && "prev".equals(focusKey)) back = playPause;
            (back != null ? back : main).requestFocus();
        }
    }

    private static View tagged(String key, View v) {
        v.setTag(key);
        return v;
    }

    private View roundButton(int icon, String label, Runnable run) {
        ImageView b = new ImageView(this);
        int p = Ui.dp(this, 14);
        b.setPadding(p, p, p, p);
        b.setFocusable(true);
        b.setClickable(true);
        b.setContentDescription(label);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Ui.withAlpha(0xFFFFFFFF, 0x14));
        b.setBackground(bg);
        b.setImageDrawable(Ui.tinted(this, icon, Ui.TEXT));
        b.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0xFFFFFFFF : Ui.withAlpha(0xFFFFFFFF, 0x14));
            b.setImageTintList(ColorStateList.valueOf(f ? Ui.INK : Ui.TEXT));
            if (f) {
                hero(v, label);
                Ui.setHints(hints, "OK", label);
            }
        });
        b.setOnClickListener(v -> run.run());
        return b;
    }

    private LinearLayout.LayoutParams roundLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        lp.leftMargin = Ui.dp(this, 12);
        return lp;
    }

    // ---------------------------------------------------------------- jellyfin

    private void loadJellyfin(boolean force) {
        if (!Jellyfin.enabled(this) || !Jellyfin.appInstalled(this)) {
            if (jf != null) { jf = null; refresh(true); }
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && jf != null && now - jfAt < JELLYFIN_REFRESH_MS) return;
        jfAt = now;
        Bg.run(() -> {
            Jellyfin.Lists l;
            try {
                l = Jellyfin.fetch(this, COLS);
            } catch (Exception e) {
                return; // Server unreachable: keep what we had; try again next time.
            }
            Bg.ui(() -> {
                if (isDestroyed()) return;
                // Only rebuild Home when the list actually changed.
                if (l.sameAs(jf) && !mediaCards.isEmpty()) return;
                jf = l;
                refresh(true);
            });
        });
    }

    private void addMediaRow(String title, List<Jellyfin.Item> items, String tag) {
        if (items.isEmpty()) return;
        sections.addView(sectionLabel(title, sections.getChildCount() == 1 ? 6 : 28));
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        for (int i = 0; i < Math.min(COLS, items.size()); i++) {
            Jellyfin.Item it = items.get(i);
            MediaCard m = new MediaCard(this, it, cardW, cardH);
            m.setTag(tag);
            m.setOnFocusChangeListener((v, f) -> {
                if (!f) return;
                String sub = it.subtitle;
                if (it.remainingMs > 60_000 && it.progress > 0.01) sub = (sub.isEmpty() ? "" : sub + " · ") + Ui.duration(it.remainingMs) + " left";
                hero(v, it.title, sub.isEmpty() ? null : sub);
                Ui.setHints(hints, "OK", "Open in Jellyfin", "HOLD OK", "Options");
            });
            m.setOnClickListener(v -> m.postDelayed(() -> {
                if (!Nav.start(this, Jellyfin.openIntent(it.id))) Nav.toast(this, "Couldn't open Jellyfin");
            }, CardPop.OPEN_DELAY_MS));
            m.setOnLongClickListener(v -> {
                showMediaOptions(m);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i > 0) lp.leftMargin = hGap;
            row.addView(m, lp);
            mediaCards.add(m);
            Bitmap cached = Jellyfin.cachedImage(it.imageUrl);
            if (cached != null) {
                m.setImage(cached);
            } else {
                Bg.run(() -> {
                    Bitmap b = it.imageUrl == null ? null : Jellyfin.image(this, it.imageUrl, cardW);
                    if (b != null) Bg.ui(() -> m.setImage(b));
                });
            }
        }
        sections.addView(row, Ui.wrap());
    }

    /** Hold OK on a Continue watching item: open it, remove it from the row, or mark it watched. */
    private void showMediaOptions(MediaCard m) {
        Jellyfin.Item it = m.item;
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open in Jellyfin", () -> {
            if (!Nav.start(this, Jellyfin.openIntent(it.id))) Nav.toast(this, "Couldn't open Jellyfin");
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Remove from Continue watching", () ->
                changeMedia(m, true, "Removed from Continue watching")));
        o.add(new OptionsSheet.Option(R.drawable.ic_star, "Mark as watched", () ->
                changeMedia(m, false, "Marked as watched")));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Cancel", () -> {}));
        String sub = it.subtitle == null || it.subtitle.isEmpty() ? "" : it.subtitle;
        if (it.remainingMs > 60_000) sub = (sub.isEmpty() ? "" : sub + " · ") + Ui.duration(it.remainingMs) + " left";
        sheet = new OptionsSheet(this, root, content, it.title,
                sub + (sub.isEmpty() ? "" : "\n\n") + "Removing it only clears where you stopped; it stays in your library.",
                m.imageDrawable(), o);
        sheet.show();
    }

    private void changeMedia(MediaCard m, boolean remove, String done) {
        String id = m.item.id;
        int idx = mediaCards.indexOf(m);
        Bg.run(() -> {
            try {
                if (remove) Jellyfin.removeFromResume(this, id); else Jellyfin.markWatched(this, id);
            } catch (Exception e) {
                Bg.ui(() -> Nav.toast(this, "Couldn't reach Jellyfin: " + e.getMessage()));
                return;
            }
            Bg.ui(() -> {
                if (isDestroyed()) return;
                Nav.toast(this, done);
                if (jf != null) {
                    for (int i = jf.resume.size() - 1; i >= 0; i--) if (jf.resume.get(i).id.equals(id)) jf.resume.remove(i);
                }
                refresh(true);
                // Keep focus where it was: the next item, or the start of the apps if the row is gone.
                if (!mediaCards.isEmpty()) mediaCards.get(Math.min(Math.max(idx, 0), mediaCards.size() - 1)).requestFocus();
                else if (!grids.isEmpty() && grids.get(0).cell(0) != null) grids.get(0).cell(0).requestFocus();
            });
        });
    }

    // ---------------------------------------------------------------- status: network + audio

    private ConnectivityManager cm;
    private final ConnectivityManager.NetworkCallback netCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) { Bg.ui(HomeActivity.this::showNetwork); }
        @Override public void onLost(Network n) { Bg.ui(HomeActivity.this::showNetwork); }
        @Override public void onAvailable(Network n) { Bg.ui(HomeActivity.this::showNetwork); }
    };
    /** VPNs coming and going, including ones that don't carry all traffic (not the default network). */
    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override public void onLost(Network n) { Bg.ui(HomeActivity.this::showNetwork); }
        @Override public void onAvailable(Network n) { Bg.ui(HomeActivity.this::showNetwork); }
    };

    private void startNetwork() {
        cm = getSystemService(ConnectivityManager.class);
        try { cm.registerDefaultNetworkCallback(netCallback); } catch (RuntimeException ignored) {}
        try {
            cm.registerNetworkCallback(new android.net.NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), vpnCallback);
        } catch (RuntimeException ignored) {}
        showNetwork();
    }

    private void stopNetwork() {
        try { if (cm != null) cm.unregisterNetworkCallback(netCallback); } catch (RuntimeException ignored) {}
        try { if (cm != null) cm.unregisterNetworkCallback(vpnCallback); } catch (RuntimeException ignored) {}
    }

    /** Last connection type seen, so a dropped connection shows the right icon in red. */
    private boolean lastWired;

    private void showNetwork() {
        Network n = cm == null ? null : cm.getActiveNetwork();
        NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        // With a VPN on, the active network is the VPN; the icon and colour describe the real
        // connection underneath it (Ethernet or Wi-Fi).
        boolean vpn = false;
        NetworkCapabilities under = null;
        if (cm != null) {
            for (Network x : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(x);
                if (c == null) continue;
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) vpn = true;
                else if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && (under == null || c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))) under = c;
            }
        }
        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) caps = under;
        vpnIcon.setVisibility(vpn ? View.VISIBLE : View.GONE);
        String label;
        int color;
        if (caps != null) lastWired = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
        String kind = lastWired ? "Ethernet" : "Wi-Fi";
        if (caps == null) {
            color = 0xFFEF5350;                       // red: not connected
            label = kind + " · not connected";
        } else if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            color = 0xFFFFB74D;                       // amber: connected, no internet
            label = kind + " · connected, no internet";
        } else {
            color = 0xFF66BB6A;                       // green: connected
            label = kind + " · connected";
        }
        netIcon.setImageDrawable(Ui.tinted(this, lastWired ? R.drawable.ic_net_wired : R.drawable.ic_net_wifi, color));
        if (vpn) label += " · VPN on";
        netIcon.setContentDescription(label);
        netLabel.setText(label);
    }

    private final Runnable audioPoll = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            if (!AudioStatus.available(HomeActivity.this)) { audioLabel.setVisibility(View.GONE); return; }
            // TV boxes keep HDMI audio open while idle, so only show a format while something plays.
            android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
            if (am == null || !am.isMusicActive()) {
                audioLabel.setVisibility(View.GONE);
                Bg.MAIN.postDelayed(this, AUDIO_POLL_MS);
                return;
            }
            Bg.run(() -> {
                String f = AudioStatus.current();
                Bg.ui(() -> {
                    audioLabel.setText(AudioStatus.shortLabel(f));
                    audioLabel.setContentDescription(f);
                    audioLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(
                            sized(AudioStatus.icon(f), 20, Ui.TEXT2), null, null, null);
                    audioLabel.setVisibility(f == null ? View.GONE : View.VISIBLE);
                });
            });
            Bg.MAIN.postDelayed(this, AUDIO_POLL_MS);
        }
    };

    // ---------------------------------------------------------------- memory

    /**
     * When TJLauncher is no longer visible (an app is playing), drop the rows, thumbnails and cached
     * artwork so the TV has the memory. They're rebuilt in a few milliseconds on return.
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN && wallpaper != null) {
            wallpaper = null;
            wallpaperStamp = 0;
            root.setBackground(Ui.pageBackground(this, glow));
        }
        if (level < TRIM_MEMORY_UI_HIDDEN || sections.getChildCount() == 0) return;
        if (lifted != null) return;
        String[] key = focusKey();
        if (key != null) { restoreKey = key[0]; restoreIdx = Integer.parseInt(key[1]); }
        sections.removeAllViews();
        for (FavoriteGrid g : grids) g.setItems(Collections.emptyList());
        grids.clear();
        mediaCards.clear();
        nowCard = null;
        backdrop.clear();
        heroKey = null;
        AppRepo.trimArtwork(null);
        Jellyfin.trim();
        // Images live outside the Java heap and are only freed when the collector runs; ask it
        // to run now, once, so the memory goes back to the TV while an app is playing.
        Runtime.getRuntime().gc();
    }

    // ---------------------------------------------------------------- background picture

    private Drawable wallpaper;
    /** Last-modified time of the picture shown, so a new file is picked up on return to Home. */
    private long wallpaperStamp;

    private void loadWallpaper() {
        java.io.File f = Wallpaper.file(this);
        long stamp = f == null ? 0 : (f.getPath().hashCode() * 31L + f.lastModified());
        if (stamp == wallpaperStamp) return;
        wallpaperStamp = stamp;
        if (f == null) {
            wallpaper = null;
            root.setBackground(Ui.pageBackground(this, glow));
            return;
        }
        Bg.run(() -> {
            Drawable d = Wallpaper.load(this);
            Bg.ui(() -> {
                if (isDestroyed()) return;
                wallpaper = d;
                root.setBackground(d == null ? Ui.pageBackground(this, glow)
                        : new android.graphics.drawable.LayerDrawable(new Drawable[]{d, glow}));
            });
        });
    }

    // ---------------------------------------------------------------- hero

    private void hero(Object key, String title) {
        hero(key, title, null);
    }

    /** Shows {@code title} centred at the top, with {@code sub} under it (hidden when null). */
    private void hero(Object key, String title, String sub) {
        if (key == heroKey) return;
        heroKey = key;
        heroTitle.setText(title);
        heroSub.setText(sub);
        heroSub.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        heroSub.setAlpha(0f);
        heroSub.animate().alpha(1f).setDuration(300).setStartDelay(40).start();
        heroTitle.setAlpha(0f);
        heroTitle.setTranslationY(Ui.dp(this, 8));
        heroTitle.animate().alpha(1f).translationY(0).setDuration(240).setInterpolator(Ui.EASE).start();
    }

    private String usageLine(AppInfo a) {
        int rank = AppRepo.rank(this, a);
        if (rank > 0) {
            String r = rank == 1 ? "Your most used app" : "#" + rank + " most used";
            return r + " · " + Ui.duration(a.usageMs) + " in the last 30 days";
        }
        return Usage.granted(this) ? "Not used in the last 30 days" : "Press OK to open";
    }

    private void tint(int target) {
        if (accentAnim != null) accentAnim.cancel();
        final int from = accent;
        accentAnim = ValueAnimator.ofObject(new ArgbEvaluator(), from, target);
        accentAnim.setDuration(500);
        accentAnim.addUpdateListener(a -> {
            accent = (int) a.getAnimatedValue();
            glow.setColors(new int[]{Ui.withAlpha(accent, 0x4A), Ui.withAlpha(accent, 0)});
        });
        accentAnim.start();
    }

    // ---------------------------------------------------------------- sheets

    /** The TV's inputs; picking one switches the TV to it. */
    private void showInputs() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        for (Inputs.Input in : Inputs.list(this)) {
            String title = in.connected ? in.label : in.label + " · nothing connected";
            o.add(new OptionsSheet.Option(R.drawable.ic_tv, title, () -> {
                if (!Inputs.open(this, in)) Nav.toast(this, "Couldn't switch to " + in.label);
            }));
        }
        if (o.isEmpty()) {
            Nav.toast(this, "This TV has no inputs to switch to");
            return;
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Close", () -> {}));
        sheet = new OptionsSheet(this, root, content, "Inputs", "Switch the TV to another input. Press Home to come back.", null, o);
        sheet.show();
    }

    /** What TJLauncher can offer for picture-in-picture: how it works, apps that support it, settings. */
    private void showPip() {
        List<OptionsSheet.Option> o = new ArrayList<>();
        List<AppInfo> capable = Pip.apps(this);
        for (AppInfo a : capable) {
            if (o.size() == 6) break;
            o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open " + a.label, () -> Nav.launch(this, a)));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_tune, "Choose which apps can use it", () -> {
            if (!Pip.openSettings(this)) Nav.toast(this, "This device has no picture-in-picture settings");
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Close", () -> {}));
        String sub = "Start a video in an app that supports picture-in-picture, then press Home: it keeps playing "
                + "in a corner while you use TJLauncher. Hold Home to bring up its controls to expand, move or close it."
                + (capable.isEmpty() ? "\n\nNone of your installed apps support it."
                : "\n\n" + capable.size() + (capable.size() == 1 ? " app supports" : " apps support") + " it"
                    + (capable.size() > 6 ? " (first 6 shown):" : ":"));
        sheet = new OptionsSheet(this, root, content, "Picture-in-picture", sub, null, o);
        sheet.show();
    }

    private void showOptions(AppCard card, int rowIndex) {
        AppInfo a = card.app;
        FavoriteGrid g = grids.get(rowIndex);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open", () -> Nav.launch(this, a)));
        if (g.items().size() > 1 || grids.size() > 1) {
            o.add(new OptionsSheet.Option(R.drawable.ic_move, "Move", () -> lift(card, rowIndex)));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_rows, "Move to another row", () -> chooseRow(a, rowIndex)));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Remove from Home", () -> removeFromHome(card, rowIndex)));
        o.add(new OptionsSheet.Option(R.drawable.ic_info, "App info", () -> Nav.appInfo(this, a.pkg)));
        Drawable art = a.newBanner();
        String rowName = rowIndex < shownRows.size() ? shownRows.get(rowIndex).name : "";
        sheet = new OptionsSheet(this, root, content, a.label, "In “" + rowName + "” · " + usageLine(a), art, o);
        sheet.show();
    }

    /** Picks a row for {@code a}: any other existing row, or a new one. */
    private void chooseRow(AppInfo a, int from) {
        List<Prefs.Row> rows = Prefs.rows(this);
        List<OptionsSheet.Option> o = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            if (i == from) continue;
            final int to = i;
            o.add(new OptionsSheet.Option(R.drawable.ic_rows, rows.get(i).name, () -> moveToRow(a, to)));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_add, "New row…", () ->
                Ui.prompt(this, "Name the new row", "", "e.g. Music, Kids, Games", name -> {
                    Prefs.addRow(this, name);
                    moveToRow(a, Prefs.rows(this).size() - 1);
                })));
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Cancel", () -> {}));
        sheet = new OptionsSheet(this, root, content, "Move " + a.label + " to…",
                "Rows can be renamed, reordered or deleted in Settings → Home rows.", null, o);
        sheet.show();
    }

    private void moveToRow(AppInfo a, int to) {
        Prefs.add(this, a.pkg, to);
        refresh(true);
        if (to < grids.size()) {
            FavoriteGrid g = grids.get(to);
            g.focusIndex(g.items().indexOf(a) >= 0 ? g.items().indexOf(a) : 0);
        }
        Nav.toast(this, a.label + " moved to “" + Prefs.rows(this).get(to).name + "”");
    }

    // ---------------------------------------------------------------- keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (sheet != null && sheet.isShowing()) {
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_MENU) {
                if (e.getAction() == KeyEvent.ACTION_UP) sheet.dismiss();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (lifted != null) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (e.getAction() == KeyEvent.ACTION_DOWN) carry(k);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BACK:
                    if (e.getAction() == KeyEvent.ACTION_UP) drop();
                    return true;
            }
        }
        if (editing && k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) setEditing(false);
            return true;
        }
        // The top buttons grow when focused, which confuses Android's own focus search, so
        // Left/Right step through them in order here.
        View f0 = getCurrentFocus();
        int ti = topButtons.indexOf(f0);
        if (ti >= 0 && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                int j = ti + (k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                if (j >= 0 && j < topButtons.size()) topButtons.get(j).requestFocus();
            }
            return true;
        }
        // Remote shortcuts, when the TJLauncher service isn't handling them everywhere already.
        if (!HomeButtonService.enabled(this) && shortcuts.onKey(e)) return true;
        if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                View f = getCurrentFocus();
                for (int i = 0; i < grids.size(); i++) {
                    if (f instanceof AppCard && grids.get(i).indexOf(f) >= 0) {
                        if (editing) removeFromHome((AppCard) f, i); else showOptions((AppCard) f, i);
                        break;
                    }
                }
                if (f instanceof MediaCard) showMediaOptions((MediaCard) f);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && Launchers.tjLauncherActsAsHome(this)) {
            // As the launcher there is nowhere to go back to: return to the top.
            if (e.getAction() == KeyEvent.ACTION_UP) goTop();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
