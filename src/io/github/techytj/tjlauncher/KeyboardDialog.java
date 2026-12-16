package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * TJLauncher's own on-screen keyboard for short text (row names, server addresses). It's driven by
 * the D-pad, so it works on every TV whatever keyboard the system is set to (some, like SHIELD,
 * default to "type on your phone"). A physical or remote keyboard can type into it too.
 */
final class KeyboardDialog {
    private static final String[] LETTERS = {"1234567890", "qwertyuiop", "asdfghjkl:", "zxcvbnm./-"};
    /** What each key gives with Shift, as on a US keyboard (capitals, and the symbols above the numbers). */
    private static final String[] SHIFTED = {"!@#$%^&*()", "QWERTYUIOP", "ASDFGHJKL;", "ZXCVBNM>?_"};

    private final Activity a;
    private final Dialog d;
    private final StringBuilder text = new StringBuilder();
    private final TextView field;
    private final TextView[][] keys = new TextView[LETTERS.length][];
    private boolean upper;

    private KeyboardDialog(Activity a, String title, String initial, String hint, Consumer<String> done) {
        this.a = a;
        if (initial != null) text.append(initial);
        d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 32);
        panel.setPadding(p, Ui.dp(a, 28), p, Ui.dp(a, 28));
        panel.setBackground(Ui.round(0xFF151922, Ui.dp(a, 20)));

        panel.addView(Ui.text(a, title, 22, Ui.TEXT, Ui.MEDIUM), Ui.matchWrap());

        field = Ui.text(a, "", 22, Ui.TEXT, Ui.REGULAR);
        field.setSingleLine(true);
        field.setEllipsize(TextUtils.TruncateAt.START);
        field.setHint(hint);
        field.setHintTextColor(Ui.TEXT3);
        int fp = Ui.dp(a, 14);
        field.setPadding(fp, fp, fp, fp);
        field.setBackground(Ui.round(0x1AFFFFFF, Ui.dp(a, 12)));
        LinearLayout.LayoutParams flp = Ui.matchWrap();
        flp.topMargin = Ui.dp(a, 16);
        flp.bottomMargin = Ui.dp(a, 18);
        panel.addView(field, flp);

        for (int r = 0; r < LETTERS.length; r++) {
            LinearLayout row = new LinearLayout(a);
            keys[r] = new TextView[LETTERS[r].length()];
            for (int i = 0; i < LETTERS[r].length(); i++) {
                final int rr = r, ii = i;
                TextView k = key(String.valueOf(LETTERS[r].charAt(i)), () -> press(rr, ii, upper));
                // Hold OK: the Shift version of this key, like holding Shift on a keyboard.
                k.setOnLongClickListener(v -> { press(rr, ii, !upper); return true; });
                keys[r][i] = k;
                row.addView(k, keyLp(1));
            }
            wrapAround(row);
            panel.addView(row, Ui.matchWrap());
        }
        LinearLayout last = new LinearLayout(a);
        last.addView(key("⇧", this::shift), keyLp(1.5f));
        last.addView(key("space", () -> type(" ")), keyLp(4));
        last.addView(key("⌫", this::backspace), keyLp(1.5f));
        last.addView(key("Clear", () -> { text.setLength(0); show(); }), keyLp(1.5f));
        TextView ok = key("Done", () -> {
            String v = text.toString().trim();
            if (v.isEmpty()) return;
            d.dismiss();
            done.accept(v);
        });
        last.addView(ok, keyLp(2));
        wrapAround(last);
        wrapTopBottom(keys[0], last);
        panel.addView(last, Ui.matchWrap());

        TextView help = Ui.text(a, "OK types · Hold OK for capitals and symbols · BACK cancels", 13, Ui.TEXT3, Ui.REGULAR);
        help.setGravity(Gravity.END);
        LinearLayout.LayoutParams hl = Ui.matchWrap();
        hl.topMargin = Ui.dp(a, 12);
        panel.addView(help, hl);

        FrameLayout wrap = new FrameLayout(a);
        wrap.addView(panel, new FrameLayout.LayoutParams(Ui.dp(a, 760), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        d.setContentView(wrap);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0xB3000000));
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        // Never pop up the system keyboard on top of ours.
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        // Typing on a physical / remote keyboard also works.
        d.setOnKeyListener((dlg, code, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DEL) { backspace(); return true; }
            if (code == KeyEvent.KEYCODE_ENTER && !(d.getCurrentFocus() instanceof TextView)) { ok.performClick(); return true; }
            int ch = e.getUnicodeChar();
            if (ch > 0 && !Character.isISOControl(ch)) { type(String.valueOf((char) ch)); return true; }
            return false;
        });
        show();
        keys[1][0].post(() -> keys[1][0].requestFocus());
    }

    static void show(Activity a, String title, String initial, String hint, Consumer<String> done) {
        new KeyboardDialog(a, title, initial, hint, done).d.show();
    }

    private String label(int r, int i) {
        return String.valueOf((upper ? SHIFTED : LETTERS)[r].charAt(i));
    }

    /** A key on the grid, plain or shifted. The Shift key lasts for one key, like phone keyboards. */
    private void press(int r, int i, boolean shifted) {
        text.append((shifted ? SHIFTED : LETTERS)[r].charAt(i));
        if (upper) shift();
        show();
    }

    private void type(String s) {
        text.append(s);
        show();
    }

    private void backspace() {
        if (text.length() > 0) text.setLength(text.length() - 1);
        show();
    }

    private void shift() {
        upper = !upper;
        for (int r = 0; r < keys.length; r++) for (int i = 0; i < keys[r].length; i++) keys[r][i].setText(label(r, i));
    }

    private void show() {
        field.setText(text);
    }

    private TextView key(String label, Runnable run) {
        TextView k = Ui.text(a, label, 18, Ui.TEXT, Ui.MEDIUM);
        k.setGravity(Gravity.CENTER);
        k.setFocusable(true);
        k.setClickable(true);
        GradientDrawable bg = Ui.round(0x14FFFFFF, Ui.dp(a, 10));
        k.setBackground(bg);
        k.setOnFocusChangeListener((v, f) -> {
            bg.setColor(f ? 0xFFFFFFFF : 0x14FFFFFF);
            k.setTextColor(f ? Ui.INK : Ui.TEXT);
        });
        k.setOnClickListener(v -> run.run());
        return k;
    }

    /** LEFT on a row's first key goes to its last key, and RIGHT on the last key to the first. */
    private static void wrapAround(LinearLayout row) {
        int n = row.getChildCount();
        if (n < 2) return;
        View first = row.getChildAt(0), end = row.getChildAt(n - 1);
        first.setId(View.generateViewId());
        end.setId(View.generateViewId());
        first.setNextFocusLeftId(end.getId());
        end.setNextFocusRightId(first.getId());
    }

    /**
     * UP on the number row goes to the bottom row and DOWN on the bottom row goes to the number
     * row, landing on the key that sits in the same place across the keyboard.
     */
    private static void wrapTopBottom(TextView[] top, LinearLayout bottom) {
        int n = bottom.getChildCount();
        float[] end = new float[n];
        float total = 0;
        for (int b = 0; b < n; b++) {
            total += ((LinearLayout.LayoutParams) bottom.getChildAt(b).getLayoutParams()).weight;
            end[b] = total;
        }
        for (View v : top) if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        for (int b = 0; b < n; b++) if (bottom.getChildAt(b).getId() == View.NO_ID) bottom.getChildAt(b).setId(View.generateViewId());
        for (int t = 0; t < top.length; t++) {
            float mid = (t + 0.5f) / top.length * total;
            int b = 0;
            while (b < n - 1 && mid > end[b]) b++;
            top[t].setNextFocusUpId(bottom.getChildAt(b).getId());
        }
        for (int b = 0; b < n; b++) {
            float mid = ((b == 0 ? 0 : end[b - 1]) + end[b]) / 2 / total;
            int t = Math.min(top.length - 1, (int) (mid * top.length));
            bottom.getChildAt(b).setNextFocusDownId(top[t].getId());
        }
    }

    private LinearLayout.LayoutParams keyLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 52), weight);
        int m = Ui.dp(a, 3);
        lp.setMargins(m, m, m, m);
        return lp;
    }
}
