package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Second page: every installed app, plus the Home row for adding, removing and reordering. */
public class AppsActivity extends Activity implements FavoriteGrid.Listener {
    private static final int COLS = 5;

    private FrameLayout root;
    private ScrollView scroll;
    private LinearLayout col;
    private TextView subtitle, stripHint, stripEmpty;
    private FavoriteGrid strip;
    private int cardW, cardH, hGap;
    private LinearLayout gridHolder;
    private LinearLayout hints;
    private final Map<String, AppCard> gridCards = new HashMap<>();
    private OptionsSheet sheet;
    private int version = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        List<AppInfo> all = AppRepo.all(this);
        if (version != AppRepo.version()) {
            version = AppRepo.version();
            subtitle.setText(all.size() + " apps installed");
            buildGrid(all);
            refreshStrip(true);
            if (!strip.focusIndex(0) && !gridCards.isEmpty()) gridCards.values().iterator().next().requestFocus();
        } else {
            refreshStrip(false);
        }
    }

    /** Hidden behind an app: drop the cards and artwork; onResume rebuilds them. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level < TRIM_MEMORY_UI_HIDDEN || (sheet != null && sheet.isShowing())) return;
        gridHolder.removeAllViews();
        gridCards.clear();
        strip.setItems(java.util.Collections.emptyList());
        version = -1;
        AppRepo.trimArtwork(null);
    }

    /** Leaving the Apps page: keep artwork only for the apps Home shows. */
    @Override
    protected void onDestroy() {
        super.onDestroy();
        AppRepo.trimArtwork(Prefs.favoritePkgs(this));
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackground(Ui.pageBackground(this, Ui.glow(this, 0xFF5B6BA8)));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setFocusable(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(0, Ui.dp(this, 36), 0, Ui.dp(this, 96));

        content(Ui.text(this, "Apps", 34, Ui.TEXT, Ui.MEDIUM), 0);
        subtitle = Ui.text(this, 15, Ui.TEXT2, Ui.REGULAR);
        content(subtitle, 8);

        content(Ui.label(this, "On your Home screen"), 30);
        stripHint = Ui.text(this, 13, Ui.TEXT3, Ui.REGULAR);
        content(stripHint, 6);
        int usable = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.GUTTER);
        hGap = Ui.dp(this, 24);
        cardW = (usable - (COLS - 1) * hGap) / COLS;
        cardH = cardW * 9 / 16;
        strip = new FavoriteGrid(this, COLS, cardW, cardH, hGap, Ui.dp(this, 22), this);
        content(strip.view, 20);
        stripEmpty = Ui.text(this, "Nothing here yet. Hold OK on any app below and choose “Add to Home”.",
                15, Ui.TEXT2, Ui.REGULAR);
        stripEmpty.setVisibility(View.GONE);
        content(stripEmpty, 18);

        content(Ui.label(this, "All apps"), 22);
        content(Ui.text(this, "OK to open · hold OK to add to Home, see app info or uninstall", 13, Ui.TEXT3, Ui.REGULAR), 6);
        gridHolder = new LinearLayout(this);
        gridHolder.setOrientation(LinearLayout.VERTICAL);
        gridHolder.setClipChildren(false);
        content(gridHolder, 20);

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bottom hint bar over a fade, so it stays readable above scrolled content.
        FrameLayout bar = new FrameLayout(this);
        bar.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.withAlpha(Ui.BG, 0), Ui.withAlpha(Ui.BG, 0xE6), Ui.BG}));
        hints = new LinearLayout(this);
        hints.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hlp.leftMargin = hlp.rightMargin = Ui.dp(this, Ui.GUTTER);
        hlp.bottomMargin = Ui.dp(this, 22);
        bar.addView(hints, hlp);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 84), Gravity.BOTTOM));
        defaultHints();

        setContentView(root);
    }

    private void content(View v, int topDp) {
        col.addView(v, Ui.gutter(this, topDp));
    }

    private void defaultHints() {
        Ui.setHints(hints, "OK", "Open", "HOLD OK", "Options", "BACK", "Home");
    }

    private void buildGrid(List<AppInfo> all) {
        gridHolder.removeAllViews();
        gridCards.clear();
        List<View> cells = new ArrayList<>();
        for (AppInfo a : all) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            AppCard card = new AppCard(this, a, cardW, cardH);
            cell.addView(card, new LinearLayout.LayoutParams(cardW, cardH));
            TextView label = Ui.text(this, a.label, 13, Ui.TEXT2, Ui.REGULAR);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(this, 12);
            cell.addView(label, llp);
            card.setOnFocusChangeListener((v, f) -> {
                label.setTextColor(f ? Ui.TEXT : Ui.TEXT2);
                label.setTypeface(f ? Ui.MEDIUM : Ui.REGULAR);
            });
            card.setOnClickListener(v -> card.postDelayed(() -> Nav.launch(this, a), CardPop.OPEN_DELAY_MS));
            card.setOnLongClickListener(v -> {
                showGridOptions(card);
                return true;
            });
            gridCards.put(a.pkg, card);
            cells.add(cell);
        }
        gridHolder.addView(Ui.grid(this, cells, COLS, cardW, hGap, Ui.dp(this, 22)), Ui.matchWrap());
    }

    private void refreshStrip(boolean force) {
        List<AppInfo> favs = Prefs.favorites(this);
        if (force || !strip.sameAs(favs)) strip.setItems(favs);
        stripEmpty.setVisibility(favs.isEmpty() ? View.VISIBLE : View.GONE);
        strip.view.setVisibility(favs.isEmpty() ? View.GONE : View.VISIBLE);
        stripHint.setText(Prefs.sortByUsage(this)
                ? "Sorted by most used · press OK on an app to remove it (change sorting in Settings)"
                : "Press OK on an app to move or remove it");
        for (Map.Entry<String, AppCard> e : gridCards.entrySet()) {
            e.getValue().setPinned(Prefs.isFavorite(this, e.getKey()));
        }
    }

    // ---------------------------------------------------------------- options

    private void showGridOptions(AppCard card) {
        AppInfo a = card.app;
        boolean pinned = Prefs.isFavorite(this, a.pkg);
        List<OptionsSheet.Option> o = new ArrayList<>();
        o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open", () -> Nav.launch(this, a)));
        if (pinned) {
            o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Remove from Home", () -> {
                Prefs.remove(this, a.pkg);
                refreshStrip(false);
                Nav.toast(this, a.label + " removed from Home");
            }));
        } else {
            List<Prefs.Row> rows = Prefs.rows(this);
            if (rows.size() == 1) {
                o.add(new OptionsSheet.Option(R.drawable.ic_add, "Add to Home", () -> addTo(a, 0)));
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    final int r = i;
                    o.add(new OptionsSheet.Option(R.drawable.ic_add, "Add to “" + rows.get(i).name + "”", () -> addTo(a, r)));
                }
            }
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_info, "App info", () -> Nav.appInfo(this, a.pkg)));
        if (!a.system) o.add(new OptionsSheet.Option(R.drawable.ic_delete, "Uninstall", () -> Nav.uninstall(this, a.pkg)));
        show(a, pinned ? "On your Home screen" : "Not on your Home screen", o);
    }

    private void addTo(AppInfo a, int row) {
        Prefs.add(this, a.pkg, row);
        refreshStrip(false);
        List<Prefs.Row> rows = Prefs.rows(this);
        Nav.toast(this, a.label + " added to " + (rows.size() == 1 ? "Home" : "“" + rows.get(row).name + "”"));
    }

    private void showStripOptions(AppCard card) {
        AppInfo a = card.app;
        List<OptionsSheet.Option> o = new ArrayList<>();
        // Moving here only makes sense with one row; with several, apps are arranged on Home.
        if (!Prefs.sortByUsage(this) && strip.items().size() > 1 && Prefs.rows(this).size() == 1) {
            o.add(new OptionsSheet.Option(R.drawable.ic_move, "Move", () -> {
                strip.startMove(card);
                stripHint.setText("Use the arrows to move " + a.label + " · OK to place it");
                Ui.setHints(hints, "◀ ▲ ▼ ▶", "Move", "OK", "Place");
            }));
        }
        o.add(new OptionsSheet.Option(R.drawable.ic_remove, "Remove from Home", () -> {
            int i = strip.indexOf(card);
            Prefs.remove(this, a.pkg);
            refreshStrip(false);
            if (!strip.focusIndex(i)) {
                AppCard g = gridCards.get(a.pkg);
                if (g != null) g.requestFocus();
            }
        }));
        o.add(new OptionsSheet.Option(R.drawable.ic_open, "Open", () -> Nav.launch(this, a)));
        o.add(new OptionsSheet.Option(R.drawable.ic_info, "App info", () -> Nav.appInfo(this, a.pkg)));
        int pos = strip.indexOf(card) + 1;
        int row = Prefs.rowOf(this, a.pkg);
        List<Prefs.Row> rows = Prefs.rows(this);
        show(a, rows.size() > 1 && row >= 0 ? "In “" + rows.get(row).name + "” on Home"
                : "Position " + pos + " of " + strip.items().size() + " on Home", o);
    }

    private void show(AppInfo a, String sub, List<OptionsSheet.Option> o) {
        Drawable art = a.newBanner();
        sheet = new OptionsSheet(this, root, scroll, a.label, sub, art, o);
        sheet.show();
    }

    // ---------------------------------------------------------------- strip callbacks

    @Override
    public void onCardFocused(AppCard card) {
        // The page's ScrollView keeps the focused card in view.
    }

    @Override
    public void onCardClicked(AppCard card) {
        showStripOptions(card);
    }

    @Override
    public void onCardLongPressed(AppCard card) {
        showStripOptions(card);
    }

    @Override
    public void onMoved(List<AppInfo> order) {
        Prefs.saveOrder(this, order);
        refreshStrip(false);
        defaultHints();
    }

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
        if (strip.handleKey(e)) return true;
        if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                View f = getCurrentFocus();
                if (f instanceof AppCard) {
                    if (strip.contains(f)) showStripOptions((AppCard) f);
                    else showGridOptions((AppCard) f);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
