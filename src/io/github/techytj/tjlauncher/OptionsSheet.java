package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Side sheet with a short list of actions. Traps focus until dismissed (Back closes it). */
final class OptionsSheet {
    static final class Option {
        final int icon;
        final String title;
        final Runnable run;

        Option(int icon, String title, Runnable run) {
            this.icon = icon;
            this.title = title;
            this.run = run;
        }
    }

    private final Activity activity;
    private final FrameLayout root;
    private final ViewGroup content;
    private final View scrim;
    private final LinearLayout panel;
    private final int width;
    private View restoreFocus;
    private View firstRow;
    private boolean showing;
    private TextView sub;

    OptionsSheet(Activity a, FrameLayout root, ViewGroup content, String title, String subtitle,
                 Drawable art, List<Option> options) {
        this.activity = a;
        this.root = root;
        this.content = content;
        width = Ui.dp(a, 380);

        scrim = new View(a);
        scrim.setBackgroundColor(0xB3000000);

        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(a, 32);
        panel.setPadding(p, p, p, p);
        panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF151922, 0xFF0E1117}));
        panel.setElevation(Ui.dp(a, 24));

        if (art != null) {
            ImageView iv = new ImageView(a);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(art);
            iv.setBackgroundColor(0xFF1A1D24);
            final int r = Ui.dp(a, 12);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
                }
            });
            iv.setClipToOutline(true);
            int w = width - 2 * p;
            panel.addView(iv, new LinearLayout.LayoutParams(w, w * 9 / 16));
        }
        // A title that is just a code (e.g. Quick Connect) is shown extra large.
        boolean code = title.matches("[0-9 ]{4,12}");
        TextView t = Ui.text(a, title, code ? 48 : 24, Ui.TEXT, Ui.MEDIUM);
        if (code) t.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams tlp = Ui.matchWrap();
        tlp.topMargin = Ui.dp(a, art != null ? 22 : 0);
        panel.addView(t, tlp);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = sub = Ui.text(a, subtitle, 14, Ui.TEXT2, Ui.REGULAR);
            s.setLineSpacing(Ui.dp(a, 3), 1f);
            LinearLayout.LayoutParams slp = Ui.matchWrap();
            slp.topMargin = Ui.dp(a, 8);
            panel.addView(s, slp);
        }
        View gap = new View(a);
        panel.addView(gap, new LinearLayout.LayoutParams(1, Ui.dp(a, 20)));
        // Long lists (e.g. an app picker) scroll; short ones sit centred as before.
        boolean long_ = options.size() > 7;
        LinearLayout list = long_ ? new LinearLayout(a) : panel;
        if (long_) list.setOrientation(LinearLayout.VERTICAL);
        for (Option o : options) {
            View row = row(o);
            if (firstRow == null) firstRow = row;
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 50));
            rlp.topMargin = Ui.dp(a, 4);
            list.addView(row, rlp);
        }
        if (long_) {
            panel.setGravity(Gravity.TOP);
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.setVerticalScrollBarEnabled(false);
            sv.setVerticalFadingEdgeEnabled(true);
            sv.setFadingEdgeLength(Ui.dp(a, 24));
            sv.addView(list);
            panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
    }

    private View row(Option o) {
        Activity a = activity;
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
        GradientDrawable bg = Ui.round(0x00FFFFFF, Ui.dp(a, 10));
        row.setBackground(bg);
        ImageView icon = new ImageView(a);
        icon.setImageDrawable(GlassIcon.of(a, o.icon, 32));
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)));
        TextView t = Ui.text(a, o.title, 16, Ui.TEXT, Ui.MEDIUM);
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.leftMargin = Ui.dp(a, 16);
        row.addView(t, lp);
        row.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0xFFFFFFFF : 0x00FFFFFF);
            t.setTextColor(f ? Ui.INK : Ui.TEXT);
        });
        row.setOnClickListener(v -> {
            dismiss();
            o.run.run();
        });
        return row;
    }

    boolean isShowing() { return showing; }

    /** Changes the text under the title in place (e.g. download progress). */
    void setSubtitle(String s) { if (sub != null) sub.setText(s); }

    void show() {
        if (showing) return;
        showing = true;
        restoreFocus = activity.getCurrentFocus();
        if (restoreFocus != null) restoreFocus.setPressed(false);
        content.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.addView(scrim, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(panel, new FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END));
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(200).start();
        panel.setTranslationX(width);
        panel.animate().translationX(0).setDuration(260).setInterpolator(Ui.EASE).start();
        if (firstRow != null) firstRow.requestFocus();
    }

    void dismiss() {
        if (!showing) return;
        showing = false;
        content.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (restoreFocus != null && restoreFocus.isAttachedToWindow()) restoreFocus.requestFocus();
        scrim.animate().alpha(0f).setDuration(180).withEndAction(() -> root.removeView(scrim)).start();
        panel.setFocusable(false);
        panel.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        panel.animate().translationX(width).setDuration(200).setInterpolator(Ui.EASE)
                .withEndAction(() -> root.removeView(panel)).start();
    }
}
