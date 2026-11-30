package io.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Shared look: palette, type, spacing helpers and small drawing utilities. */
final class Ui {
    static final int BG = 0xFF07090D;
    static final int SURFACE = 0xFF12151C;
    static final int TEXT = 0xF2FFFFFF;
    static final int TEXT2 = 0xA3FFFFFF;
    static final int TEXT3 = 0x66FFFFFF;
    static final int INK = 0xFF0B0D12;
    static final int DEFAULT_ACCENT = 0xFF4F5D8C;

    static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    static final DecelerateInterpolator EASE = new DecelerateInterpolator(1.6f);
    static final int FOCUS_MS = 170;

    /** Horizontal page margin, in dp. Everything aligns to this. */
    static final int GUTTER = 48;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = text(c, sp, color, tf);
        t.setText(s);
        return t;
    }

    /** Small all-caps section label. */
    static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 12, TEXT2, MEDIUM);
        t.setLetterSpacing(0.16f);
        return t;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static Drawable tinted(Context c, int res, int color) {
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        return d;
    }

    static Drawable copy(Drawable d) {
        if (d == null) return null;
        Drawable.ConstantState cs = d.getConstantState();
        return cs != null ? cs.newDrawable().mutate() : d;
    }

    static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    static int shade(int color, float f) {
        return Color.argb(Color.alpha(color),
                Math.round(Color.red(color) * f),
                Math.round(Color.green(color) * f),
                Math.round(Color.blue(color) * f));
    }

    /** Picks a pleasant, saturation-weighted accent colour from artwork. */
    static int accentOf(Drawable src) {
        if (src == null) return DEFAULT_ACCENT;
        try {
            Drawable d = copy(src);
            int w = 32, h = 18;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, w, h);
            d.draw(new Canvas(b));
            float[] hsv = new float[3];
            double sr = 0, sg = 0, sb = 0, sw = 0, ar = 0, ag = 0, ab = 0;
            int n = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = b.getPixel(x, y);
                    if (Color.alpha(p) < 128) continue;
                    Color.colorToHSV(p, hsv);
                    double wt = hsv[1] * hsv[2];
                    wt *= wt;
                    sr += Color.red(p) * wt; sg += Color.green(p) * wt; sb += Color.blue(p) * wt; sw += wt;
                    ar += Color.red(p); ag += Color.green(p); ab += Color.blue(p); n++;
                }
            }
            b.recycle();
            boolean colourful = sw > 1.5;
            int c;
            if (colourful) c = Color.rgb((int) (sr / sw), (int) (sg / sw), (int) (sb / sw));
            else if (n > 0) c = Color.rgb((int) (ar / n), (int) (ag / n), (int) (ab / n));
            else return DEFAULT_ACCENT;
            Color.colorToHSV(c, hsv);
            hsv[1] = colourful ? Math.max(0.35f, Math.min(hsv[1], 0.85f)) : Math.min(hsv[1], 0.18f);
            hsv[2] = Math.max(0.55f, Math.min(hsv[2], 0.85f));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) {
            return DEFAULT_ACCENT;
        }
    }

    /** A tiny copy of the artwork; scaled up with filtering it reads as a soft blur. */
    static Bitmap soft(Drawable src, int fallback) {
        // Sample very coarsely: a 6x4 grid scaled up with filtering reads as a smooth colour wash.
        Bitmap tiny = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
        Canvas tc = new Canvas(tiny);
        if (src != null) {
            tc.drawColor(shade(fallback, 0.5f));
            Drawable d = copy(src);
            d.setBounds(0, 0, 32, 18);
            d.draw(tc);
        } else {
            tc.drawColor(shade(fallback, 0.8f));
        }
        Bitmap small = Bitmap.createScaledBitmap(tiny, 6, 4, true);
        Bitmap med = Bitmap.createScaledBitmap(small, 24, 16, true);
        tiny.recycle();
        small.recycle();
        return med;
    }

    /** Page background: near-black with an accent glow in the top-left corner. */
    static GradientDrawable glow(Context c, int accent) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(dp(c, 900));
        g.setGradientCenter(0.12f, 0.0f);
        g.setColors(new int[]{withAlpha(accent, 0x4A), withAlpha(accent, 0)});
        return g;
    }

    static Drawable pageBackground(Context c, GradientDrawable glow) {
        return new LayerDrawable(new Drawable[]{new ColorDrawable(BG), glow});
    }

    static String duration(long ms) {
        long m = ms / 60000;
        if (m < 1) return "under a minute";
        long h = m / 60;
        m = m % 60;
        if (h == 0) return m + " min";
        return m == 0 ? h + " h" : h + " h " + m + " min";
    }

    /** "[OK] Open" style hint chip. */
    static View keyHint(Context c, String key, String what) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = text(c, key, 11, TEXT, MEDIUM);
        k.setLetterSpacing(0.08f);
        GradientDrawable bg = round(0x14FFFFFF, dp(c, 5));
        bg.setStroke(dp(c, 1), 0x40FFFFFF);
        k.setBackground(bg);
        k.setPadding(dp(c, 7), dp(c, 3), dp(c, 7), dp(c, 3));
        l.addView(k);
        TextView t = text(c, what, 13, TEXT2, REGULAR);
        LinearLayout.LayoutParams lp = wrap();
        lp.leftMargin = dp(c, 8);
        l.addView(t, lp);
        return l;
    }

    static void setHints(LinearLayout bar, String... pairs) {
        bar.removeAllViews();
        Context c = bar.getContext();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            LinearLayout.LayoutParams lp = wrap();
            if (i > 0) lp.leftMargin = dp(c, 22);
            bar.addView(keyHint(c, pairs[i], pairs[i + 1]), lp);
        }
    }

    /** Lays views out in fixed-size cells, left aligned, row by row. */
    static LinearLayout grid(Context c, List<? extends View> cells, int cols, int cellW, int hGap, int vGap) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(c);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rp.topMargin = vGap;
                col.addView(row, rp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cellW, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i % cols != 0) lp.leftMargin = hGap;
            row.addView(cells.get(i), lp);
        }
        return col;
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Match-width params with the standard page gutter on both sides. */
    static LinearLayout.LayoutParams gutter(Context c, int topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.leftMargin = lp.rightMargin = dp(c, GUTTER);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    static View spacer(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    static void focusScale(View v, boolean focused, float scale) {
        float s = focused ? scale : 1f;
        v.animate().scaleX(s).scaleY(s).setDuration(FOCUS_MS).setInterpolator(EASE).start();
    }

    /** A one-line text prompt (system dialog with the on-screen keyboard). */
    static void prompt(android.app.Activity a, String title, String initial, String hint,
                       java.util.function.Consumer<String> done) {
        android.widget.EditText e = new android.widget.EditText(a);
        e.setSingleLine(true);
        e.setText(initial);
        e.setHint(hint);
        e.setSelection(e.getText().length());
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        int p = dp(a, 24);
        box.setPadding(p, dp(a, 8), p, 0);
        box.addView(e);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (dlg, w) -> {
                    String v = e.getText().toString().trim();
                    if (!v.isEmpty()) done.accept(v);
                })
                .setNegativeButton("Cancel", null)
                .create();
        e.setOnEditorActionListener((v, action, ev) -> {
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
    }
}
