package io.lumen.tv;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The Home screen: clock, the focused app's hero area, and a vertically scrolling grid of Home apps. */
public class HomeActivity extends Activity implements FavoriteGrid.Listener {
    private static final int COLS = 4;

    private FrameLayout root;
    private LinearLayout content;
    private BackdropView backdrop;
    private GradientDrawable glow;
    private int accent = Ui.DEFAULT_ACCENT;
    private ValueAnimator accentAnim;
    private TextClock clock, date;
    private TextView heroTitle, heroSub;
    private LinearLayout hints;
    private FavoriteGrid row;
    private ScrollView gridScroll;
    private ActionCard editCard;
    private OptionsSheet sheet;
    private Object heroKey;
    private int repoVersion = -1;
    private boolean resumed;

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            AppRepo.invalidate();
            if (resumed) refresh();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(packages, f);
        handleOpen(getIntent());
    }

    /** Extra that opens one of Lumen's pages on launch: "apps" or "settings" (used by tools/ and shortcuts). */
    static final String EXTRA_OPEN = "io.lumen.tv.OPEN";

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
        AppRepo.refreshUsage(this);
        applyClockFormat();
        refresh();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    /** Pressing Home while Lumen is the launcher: tidy up and go back to the first app. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (sheet != null) sheet.dismiss();
        handleOpen(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            gridScroll.smoothScrollTo(0, 0);
            row.focusIndex(0);
        }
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
        // Clip so the scrolling grid tucks under the header instead of drawing over it.
        content.setClipChildren(true);
        content.setPadding(0, Ui.dp(this, 30), 0, 0);

        // Top bar: clock on the left, actions on the right.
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

        PillButton search = new PillButton(this, R.drawable.ic_search, "Search");
        search.setOnClickListener(v -> Nav.search(this));
        PillButton apps = new PillButton(this, R.drawable.ic_apps, "All apps");
        apps.setOnClickListener(v -> Nav.page(this, AppsActivity.class));
        PillButton settings = new PillButton(this, R.drawable.ic_settings, "Settings");
        settings.setOnClickListener(v -> Nav.page(this, SettingsActivity.class));
        List<View> pills = new ArrayList<>(java.util.Arrays.asList(search, apps));
        // Picture-in-picture, only on devices that support it (SHIELD and most Android TV 8+).
        if (Pip.supported(this)) {
            PillButton pip = new PillButton(this, R.drawable.ic_pip, "Picture-in-picture");
            pip.setOnClickListener(v -> showPip());
            pills.add(pip);
        }
        pills.add(settings);
        for (View v : pills) {
            v.setOnFocusChangeListener((x, f) -> { if (f) hero(x, ((PillButton) x).getContentDescription().toString()); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
            lp.leftMargin = Ui.dp(this, 10);
            lp.topMargin = Ui.dp(this, 8);
            top.addView(v, lp);
        }
        // The focused app's name, centred across the top of the screen over the bar.
        FrameLayout bar = new FrameLayout(this);
        bar.setClipChildren(false);
        bar.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        tlp.leftMargin = tlp.rightMargin = Ui.dp(this, 200);
        bar.addView(heroCol, tlp);
        content.addView(bar, Ui.gutter(this, 0));

        // Section header with the remote hints on the right.
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.label(this, "Your apps"));
        header.addView(Ui.spacer(this));
        hints = new LinearLayout(this);
        hints.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        header.addView(hints);
        content.addView(header, Ui.gutter(this, 30));
        defaultHints();

        // The apps: rows of four that scroll vertically under the fixed header.
        int usable = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.GUTTER);
        int hGap = Ui.dp(this, 24);
        int cardW = (usable - (COLS - 1) * hGap) / COLS;
        int cardH = cardW * 9 / 16;
        row = new FavoriteGrid(this, COLS, cardW, cardH, hGap, Ui.dp(this, 26), this);
        editCard = new ActionCard(this, R.drawable.ic_add, "Edit apps");
        editCard.setOnClickListener(v -> Nav.page(this, AppsActivity.class));
        editCard.setOnFocusChangeListener((v, f) -> {
            if (f) hero(v, "Edit Home screen");
        });
        row.setTrailing(editCard);

        gridScroll = new ScrollView(this);
        gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        gridScroll.setVerticalFadingEdgeEnabled(true);
        gridScroll.setFadingEdgeLength(Ui.dp(this, 30));
        gridScroll.setSmoothScrollingEnabled(true);
        gridScroll.setFocusable(false);
        LinearLayout gridPad = new LinearLayout(this);
        gridPad.setOrientation(LinearLayout.VERTICAL);
        gridPad.setClipChildren(false);
        gridPad.setClipToPadding(false);
        int pad = Ui.dp(this, Ui.GUTTER);
        gridPad.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, 34));
        gridPad.addView(row.view, Ui.wrap());
        gridScroll.addView(gridPad, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(gridScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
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

    private void defaultHints() {
        Ui.setHints(hints, "OK", "Open", "HOLD OK", "Options");
    }

    // ---------------------------------------------------------------- state

    /** Focus position to restore after the grid was emptied in the background (-1: none). */
    private int restoreIdx = -1;

    /**
     * When Lumen is no longer visible (an app is playing), drop the Home grid and all cached
     * artwork so the TV has the memory. It's rebuilt in a few milliseconds on return.
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level < TRIM_MEMORY_UI_HIDDEN || row.isMoving() || row.items().isEmpty()) return;
        View f = getCurrentFocus();
        restoreIdx = f == editCard ? row.items().size() : Math.max(row.indexOf(f), 0);
        row.setItems(java.util.Collections.emptyList());
        backdrop.clear();
        heroKey = null;
        AppRepo.trimArtwork(null);
    }

    private void refresh() {
        List<AppInfo> favs = Prefs.favorites(this);
        if (restoreIdx >= 0) {
            row.setItems(favs);
            repoVersion = AppRepo.version();
            if (restoreIdx >= favs.size()) editCard.requestFocus(); else row.focusIndex(restoreIdx);
            restoreIdx = -1;
            return;
        }
        if (row.sameAs(favs) && repoVersion == AppRepo.version()) return;
        View f = getCurrentFocus();
        int idx = f == null ? 0 : f == editCard ? favs.size() : row.indexOf(f);
        boolean inRow = f == null || row.contains(f);
        row.setItems(favs);
        repoVersion = AppRepo.version();
        if (inRow) row.focusIndex(Math.max(idx, 0));
    }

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

    // ---------------------------------------------------------------- row callbacks

    @Override
    public void onCardFocused(AppCard card) {
        hero(card, card.app.label, Taglines.of(card.app.pkg));
        backdrop.setBitmap(card.app.soft());
        tint(card.app.accent());
    }

    @Override
    public void onCardClicked(AppCard card) {
        Nav.launch(this, card.app);
    }

    @Override
    public void onCardLongPressed(AppCard card) {
        showOptions(card);
    }

    @Override
    public void onMoved(List<AppInfo> order) {
        Prefs.saveOrder(this, order);
        defaultHints();
        View f = getCurrentFocus();
        if (f instanceof AppCard) {
            heroKey = null;
            hero(f, ((AppCard) f).app.label, Taglines.of(((AppCard) f).app.pkg));
        }
    }

    /** What Lumen can offer for picture-in-picture: how it works, apps that support it, settings. */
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
                + "in a corner while you use Lumen. Hold Home to bring up its controls to expand, move or close it."
                + (capable.isEmpty() ? "\n\nNone of your installed apps support it."
                : "\n\n" + capable.size() + (capable.size() == 1 ? " app supports" : " apps support") + " it" 
                    + (capable.size() > 6 ? " (first 6 shown):" : ":"));
        sheet = new OptionsSheet(this, root, content, "Picture-in-picture", sub, null, o);
        sheet.show();
    }

    private void showOptions(AppCard card) {
        AppInfo a = card.app;
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open", () -> Nav.launch(this, a)));
        if (!Prefs.sortByUsage(this) && row.items().size() > 1) {
            o.add(new OptionsSheet.Option(R.drawable.ic_move, "Move", () -> {
                row.startMove(card);
                Ui.setHints(hints, "◀ ▲ ▼ ▶", "Move", "OK", "Place");
            }));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Remove from Home", () -> {
            int i = row.indexOf(card);
            Prefs.remove(this, a.pkg);
            refresh();
            row.focusIndex(i);
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_info, "App info", () -> Nav.appInfo(this, a.pkg)));
        Drawable art = a.newBanner();
        sheet = new OptionsSheet(this, root, content, a.label, usageLine(a), art, o);
        sheet.show();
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
        if (row.handleKey(e)) return true;
        if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                View f = getCurrentFocus();
                if (f instanceof AppCard) showOptions((AppCard) f);
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && Launchers.lumenActsAsHome(this)) {
            // As the launcher there is nowhere to go back to: return to the start of the row.
            if (e.getAction() == KeyEvent.ACTION_UP) {
                gridScroll.smoothScrollTo(0, 0);
                row.focusIndex(0);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
