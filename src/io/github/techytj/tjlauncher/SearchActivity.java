package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.app.SearchManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * TJLauncher's own search, used when the device has no working system search (for example when
 * the Google app is disabled). Finds installed apps as you type, and hands the query to any
 * app that supports search (YouTube, Plex, Kodi and others) or to Google if it's available.
 */
public class SearchActivity extends Activity {
    private static final int COLS = 5;

    private EditText field;
    private LinearLayout results;
    private int cardW, cardH, hGap;
    private final Map<String, ResolveInfo> searchable = new LinkedHashMap<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        findSearchableApps();

        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.pageBackground(this, Ui.glow(this, 0xFF5B6BA8)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(0, Ui.dp(this, 36), 0, Ui.dp(this, 56));

        col.addView(Ui.text(this, "Search", 34, Ui.TEXT, Ui.MEDIUM), Ui.gutter(this, 0));

        field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("Apps, or something to search for in your apps");
        field.setHintTextColor(Ui.TEXT3);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(20);
        field.setTypeface(Ui.REGULAR);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setInputType(EditorInfo.TYPE_CLASS_TEXT);
        int p = Ui.dp(this, 16);
        field.setPadding(p, p, p, p);
        field.setBackground(Ui.round(Ui.withAlpha(0xFFFFFFFF, 0x1A), Ui.dp(this, 14)));
        field.setOnFocusChangeListener((v, f) -> field.setBackground(
                Ui.round(Ui.withAlpha(0xFFFFFFFF, f ? 0x33 : 0x1A), Ui.dp(this, 14))));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable s) { update(); }
        });
        field.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard();
                View first = results.getChildCount() > 1 ? results.getChildAt(1) : null;
                if (first != null) first.requestFocus(View.FOCUS_DOWN);
                return true;
            }
            return false;
        });
        col.addView(field, Ui.gutter(this, 20));

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setClipChildren(false);
        col.addView(results, Ui.matchWrap());

        int usable = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.GUTTER);
        hGap = Ui.dp(this, 24);
        cardW = (usable - (COLS - 1) * hGap) / COLS;
        cardH = cardW * 9 / 16;

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        update();
        field.requestFocus();
        field.postDelayed(this::showKeyboard, 250);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level < TRIM_MEMORY_UI_HIDDEN) return;
        results.removeAllViews();
        AppRepo.trimArtwork(null);
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (results.getChildCount() == 0) update();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        AppRepo.trimArtwork(Prefs.favoritePkgs(this));
    }

    @Override
    public void finish() {
        hideKeyboard();
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** Apps that accept a search query (ACTION_SEARCH), one entry per app. */
    private void findSearchableApps() {
        PackageManager pm = getPackageManager();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_SEARCH), 0)) {
            String pkg = ri.activityInfo.packageName;
            if (!ri.activityInfo.exported || pkg.equals(getPackageName()) || searchable.containsKey(pkg)) continue;
            if (pkg.startsWith("com.android.") || pkg.contains("frameworkpackagestubs")) continue;
            if (AppRepo.find(this, pkg) == null) continue; // Only apps the user can see in TJLauncher.
            searchable.put(pkg, ri);
        }
    }

    private void update() {
        String q = field.getText().toString().trim();
        results.removeAllViews();

        List<AppInfo> matches = new ArrayList<>();
        String needle = q.toLowerCase(Locale.ROOT);
        for (AppInfo a : AppRepo.all(this)) {
            if (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(needle)) matches.add(a);
        }

        if (!q.isEmpty() && (!searchable.isEmpty() || Nav.hasSystemSearch(this))) {
            results.addView(Ui.label(this, "Search for “" + q + "” in"), Ui.gutter(this, 30));
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClipChildren(false);
            if (Nav.hasSystemSearch(this)) row.addView(pill(R.drawable.ic_search, "Google", () -> Nav.searchFor(this, q)), pillLp(row));
            for (Map.Entry<String, ResolveInfo> e : searchable.entrySet()) {
                AppInfo app = AppRepo.find(this, e.getKey());
                String label = app != null ? app.label : e.getKey();
                ResolveInfo ri = e.getValue();
                row.addView(pill(R.drawable.ic_search, label, () -> searchIn(ri, label, q)), pillLp(row));
            }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.addView(row);
            results.addView(hs, Ui.gutter(this, 14));
        }

        results.addView(Ui.label(this, q.isEmpty() ? "All apps" : matches.isEmpty() ? "No apps match" : "Apps"),
                Ui.gutter(this, 30));
        List<View> cells = new ArrayList<>();
        for (AppInfo a : matches) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            AppCard card = new AppCard(this, a, cardW, cardH);
            card.setOnClickListener(v -> Nav.launch(this, a));
            cell.addView(card, new LinearLayout.LayoutParams(cardW, cardH));
            TextView label = Ui.text(this, a.label, 13, Ui.TEXT2, Ui.REGULAR);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(this, 12);
            cell.addView(label, llp);
            cells.add(cell);
        }
        if (!cells.isEmpty()) results.addView(Ui.grid(this, cells, COLS, cardW, hGap, Ui.dp(this, 22)), Ui.gutter(this, 18));
    }

    private View pill(int icon, String text, Runnable run) {
        TextView t = Ui.text(this, "Search " + text, 15, Ui.TEXT, Ui.MEDIUM);
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(Ui.tinted(this, icon, Ui.TEXT), null, null, null);
        t.setCompoundDrawablePadding(Ui.dp(this, 8));
        int h = Ui.dp(this, 18), v = Ui.dp(this, 10);
        t.setPadding(h, v, h, v);
        t.setFocusable(true);
        t.setBackground(Ui.round(Ui.withAlpha(0xFFFFFFFF, 0x1A), Ui.dp(this, 22)));
        t.setOnFocusChangeListener((x, f) -> {
            t.setBackground(Ui.round(f ? 0xFFFFFFFF : Ui.withAlpha(0xFFFFFFFF, 0x1A), Ui.dp(this, 22)));
            t.setTextColor(f ? Ui.INK : Ui.TEXT);
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(Ui.tinted(this, icon, f ? Ui.INK : Ui.TEXT), null, null, null);
        });
        t.setOnClickListener(x -> run.run());
        return t;
    }

    private LinearLayout.LayoutParams pillLp(LinearLayout row) {
        LinearLayout.LayoutParams lp = Ui.wrap();
        if (row.getChildCount() > 0) lp.leftMargin = Ui.dp(this, 12);
        return lp;
    }

    private void searchIn(ResolveInfo ri, String label, String q) {
        Intent i = new Intent(Intent.ACTION_SEARCH)
                .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                .putExtra(SearchManager.QUERY, q)
                .putExtra("query", q)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!Nav.start(this, i)) Nav.toast(this, "Couldn't search " + label);
    }

    private void showKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // From the results, any letter key jumps back to the search box.
        if (e.getAction() == KeyEvent.ACTION_DOWN && !field.hasFocus() && e.isPrintingKey()) {
            field.requestFocus();
        }
        return super.dispatchKeyEvent(e);
    }
}
