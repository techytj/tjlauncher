package io.github.techytj.tjlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * TJLauncher's keyboard as a system keyboard, so every app (search boxes in Symfonium, Plex, a
 * browser…) gets the same D-pad keyboard instead of "type on your phone". The keys never take
 * Android focus: the remote's arrows move a highlight we draw ourselves, the way TV keyboards do,
 * so the app keeps its text field focused and sees the text as it's typed.
 */
public final class TJKeyboard extends InputMethodService {
    private static final String[] LETTERS = {"1234567890", "qwertyuiop", "asdfghjkl:", "zxcvbnm./-"};
    private static final String[] SHIFTED = {"!@#$%^&*()", "QWERTYUIOP", "ASDFGHJKL;", "ZXCVBNM>?_"};

    private static final int SHIFT = 0, SPACE = 1, BACKSPACE = 2, CLEAR = 3, DONE = 4;
    private static final String[] BOTTOM = {"⇧", "space", "⌫", "Clear", "Done"};
    private static final float[] BOTTOM_W = {1.5f, 4, 1.5f, 1.5f, 2};

    /** keys[row][col]; the last row is the bottom row. */
    private final List<TextView[]> keys = new ArrayList<>();
    private final List<GradientDrawable[]> bgs = new ArrayList<>();
    private int row = 1, col;
    private boolean upper;
    /** OK is being held and its long-press (Shift version) already fired. */
    private boolean longFired;

    // ---------------------------------------------------------------- setup state (used by Settings)

    static ComponentName component(Context c) {
        return new ComponentName(c, TJKeyboard.class);
    }

    static String id(Context c) {
        return component(c).flattenToShortString();
    }

    static boolean enabled(Context c) {
        InputMethodManager imm = c.getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) {
            if (i.getComponent().equals(component(c))) return true;
        }
        return false;
    }

    static boolean isDefault(Context c) {
        String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (cur == null) return false;
        ComponentName cn = ComponentName.unflattenFromString(cur);
        return component(c).equals(cn);
    }

    // ---------------------------------------------------------------- the keyboard

    @Override
    public View onCreateInputView() {
        keys.clear();
        bgs.clear();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        panel.setPadding(p, Ui.dp(this, 18), p, Ui.dp(this, 14));
        panel.setBackground(Ui.round(0xF2151922, Ui.dp(this, 20)));

        for (int r = 0; r < LETTERS.length; r++) {
            LinearLayout line = new LinearLayout(this);
            int n = LETTERS[r].length();
            TextView[] ks = new TextView[n];
            GradientDrawable[] bs = new GradientDrawable[n];
            for (int i = 0; i < n; i++) {
                final int rr = r, ii = i;
                bs[i] = Ui.round(0x14FFFFFF, Ui.dp(this, 10));
                ks[i] = key(label(r, i), bs[i], () -> { row = rr; col = ii; activate(false); paint(); });
                line.addView(ks[i], keyLp(1));
            }
            keys.add(ks);
            bgs.add(bs);
            panel.addView(line, Ui.matchWrap());
        }
        LinearLayout last = new LinearLayout(this);
        TextView[] ks = new TextView[BOTTOM.length];
        GradientDrawable[] bs = new GradientDrawable[BOTTOM.length];
        for (int i = 0; i < BOTTOM.length; i++) {
            final int ii = i;
            bs[i] = Ui.round(0x14FFFFFF, Ui.dp(this, 10));
            ks[i] = key(BOTTOM[i], bs[i], () -> { row = LETTERS.length; col = ii; activate(false); paint(); });
            last.addView(ks[i], keyLp(BOTTOM_W[i]));
        }
        keys.add(ks);
        bgs.add(bs);
        panel.addView(last, Ui.matchWrap());

        TextView help = Ui.text(this, "OK types · Hold OK for capitals and symbols · BACK closes", 12, Ui.TEXT3, Ui.REGULAR);
        help.setGravity(Gravity.END);
        LinearLayout.LayoutParams hl = Ui.matchWrap();
        hl.topMargin = Ui.dp(this, 8);
        panel.addView(help, hl);

        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 820), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(this, 24);
        wrap.addView(panel, lp);
        paint();
        return wrap;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (upper) shift();
        longFired = false;
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE;
        if (!restarting) { row = numeric ? 0 : 1; col = 0; }
        if (keys.size() > LETTERS.length) keys.get(LETTERS.length)[DONE].setText(actionLabel(info));
        paint();
    }

    /** TVs often report a "keyboard" (the remote), which would stop Android showing ours. Always show it. */
    @Override
    public boolean onEvaluateInputViewShown() {
        super.onEvaluateInputViewShown();
        return true;
    }

    @Override
    public boolean onShowInputRequested(int flags, boolean configChange) {
        return true;
    }

    /** Never the full-screen text box: the app's own field stays visible above the keyboard. */
    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    // ---------------------------------------------------------------- remote

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (!isInputViewShown() || keys.isEmpty()) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: move(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: move(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (e.getRepeatCount() == 0) longFired = false;
                else if (!longFired && e.getRepeatCount() >= 1 && e.getEventTime() - e.getDownTime() >= 450) {
                    longFired = true;
                    activate(true);
                }
                return true;
            case KeyEvent.KEYCODE_DEL:
                backspace();
                return true;
            default:
                // A real keyboard (or a remote with letter keys) types straight into the app.
                int ch = e.getUnicodeChar();
                if (ch > 0 && !Character.isISOControl(ch)) {
                    commit(String.valueOf((char) ch));
                    return true;
                }
                return super.onKeyDown(code, e);
        }
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (!isInputViewShown() || keys.isEmpty()) return super.onKeyUp(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (!longFired && !e.isCanceled()) activate(false);
                longFired = false;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DEL:
                return true;
            default:
                return super.onKeyUp(code, e);
        }
    }

    /** Arrow keys wrap around at the edges; between rows they land on the key in the same place. */
    private void move(int dr, int dc) {
        int rows = keys.size();
        if (dc != 0) {
            int n = keys.get(row).length;
            col = (col + dc + n) % n;
        } else {
            float mid = centre(row, col);
            row = (row + dr + rows) % rows;
            col = nearest(row, mid);
        }
        paint();
    }

    /** Where a key's centre sits across the keyboard, 0..1. */
    private float centre(int r, int c) {
        float[] w = weights(r);
        float total = 0, before = 0;
        for (int i = 0; i < w.length; i++) { if (i < c) before += w[i]; total += w[i]; }
        return (before + w[c] / 2) / total;
    }

    private int nearest(int r, float x) {
        int best = 0;
        float d = Float.MAX_VALUE;
        for (int i = 0; i < keys.get(r).length; i++) {
            float di = Math.abs(centre(r, i) - x);
            if (di < d) { d = di; best = i; }
        }
        return best;
    }

    private float[] weights(int r) {
        if (r == LETTERS.length) return BOTTOM_W;
        float[] w = new float[LETTERS[r].length()];
        java.util.Arrays.fill(w, 1);
        return w;
    }

    private void activate(boolean held) {
        if (row < LETTERS.length) {
            commit(String.valueOf(((held != upper) ? SHIFTED : LETTERS)[row].charAt(col)));
            if (upper) shift();
            return;
        }
        switch (col) {
            case SHIFT: shift(); break;
            case SPACE: commit(" "); break;
            case BACKSPACE: backspace(); break;
            case CLEAR: clear(); break;
            case DONE: done(); break;
        }
    }

    // ---------------------------------------------------------------- typing

    private void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(s, 1);
    }

    private void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else ic.deleteSurroundingText(1, 0);
    }

    private void clear() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.beginBatchEdit();
        CharSequence before = ic.getTextBeforeCursor(10000, 0);
        CharSequence after = ic.getTextAfterCursor(10000, 0);
        ic.deleteSurroundingText(before == null ? 0 : before.length(), after == null ? 0 : after.length());
        ic.endBatchEdit();
    }

    /** Search / Go / Send / Done: whatever the app asked for, then the keyboard gets out of the way. */
    private void done() {
        EditorInfo info = getCurrentInputEditorInfo();
        boolean multiLine = info != null && (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (multiLine && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            commit("\n");
            return;
        }
        if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        requestHideSelf(0);
    }

    private static String actionLabel(EditorInfo info) {
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "Done";
        switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_NEXT: return "Next";
            default: return "Done";
        }
    }

    // ---------------------------------------------------------------- drawing

    private String label(int r, int i) {
        return String.valueOf((upper ? SHIFTED : LETTERS)[r].charAt(i));
    }

    private void shift() {
        upper = !upper;
        for (int r = 0; r < LETTERS.length && r < keys.size(); r++) {
            for (int i = 0; i < keys.get(r).length; i++) keys.get(r)[i].setText(label(r, i));
        }
        paint();
    }

    private void paint() {
        for (int r = 0; r < keys.size(); r++) {
            for (int i = 0; i < keys.get(r).length; i++) {
                boolean on = r == row && i == col;
                boolean lit = on || (upper && r == LETTERS.length && i == SHIFT);
                bgs.get(r)[i].setColor(on ? 0xFFFFFFFF : lit ? 0x40FFFFFF : 0x14FFFFFF);
                keys.get(r)[i].setTextColor(on ? Ui.INK : Ui.TEXT);
            }
        }
    }

    private TextView key(String label, GradientDrawable bg, Runnable tap) {
        TextView k = Ui.text(this, label, 18, Ui.TEXT, Ui.MEDIUM);
        k.setGravity(Gravity.CENTER);
        k.setFocusable(false);
        k.setBackground(bg);
        k.setOnClickListener(v -> tap.run());
        return k;
    }

    private LinearLayout.LayoutParams keyLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), weight);
        int m = Ui.dp(this, 3);
        lp.setMargins(m, m, m, m);
        return lp;
    }
}
