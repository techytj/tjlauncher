package io.lumen.tv;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Horizontally scrolling row of Home apps, with an optional trailing tile and a
 * "move" mode: the lifted card follows LEFT/RIGHT and OK/Back drops it.
 */
final class FavoriteRow {
    interface Listener {
        void onCardFocused(AppCard card);
        void onCardClicked(AppCard card);
        void onCardLongPressed(AppCard card);
        void onMoved(List<AppInfo> order);
    }

    final HorizontalScrollView scroll;
    private final LinearLayout strip;
    private final Context c;
    private final int w, h, gap;
    private final Listener listener;
    private final List<AppInfo> items = new ArrayList<>();
    private View trailing;
    private AppCard moving;

    FavoriteRow(Context c, int w, int h, int gap, int padH, int padV, Listener l) {
        this.c = c;
        this.w = w;
        this.h = h;
        this.gap = gap;
        this.listener = l;
        scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setFocusable(false);
        strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(padH, padV, padH, padV);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        scroll.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void setTrailing(View v) {
        trailing = v;
    }

    List<AppInfo> items() { return items; }

    boolean sameAs(List<AppInfo> other) {
        if (other.size() != items.size()) return false;
        for (int i = 0; i < other.size(); i++) if (other.get(i) != items.get(i)) return false;
        return true;
    }

    void setItems(List<AppInfo> list) {
        items.clear();
        items.addAll(list);
        moving = null;
        strip.removeAllViews();
        for (AppInfo a : items) {
            AppCard card = new AppCard(c, a, w, h);
            card.setOnFocusChangeListener((v, f) -> { if (f) listener.onCardFocused((AppCard) v); });
            card.setOnClickListener(v -> listener.onCardClicked((AppCard) v));
            card.setOnLongClickListener(v -> {
                listener.onCardLongPressed((AppCard) v);
                return true;
            });
            strip.addView(card, params());
        }
        if (trailing != null) strip.addView(trailing, params());
    }

    private LinearLayout.LayoutParams params() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.rightMargin = gap;
        return lp;
    }

    int indexOf(View card) {
        int i = strip.indexOfChild(card);
        return i < items.size() ? i : -1;
    }

    boolean contains(View v) {
        return v != null && v.getParent() == strip;
    }

    /** Focuses the card at {@code i}, clamped; falls through to the trailing tile. */
    boolean focusIndex(int i) {
        int n = strip.getChildCount();
        if (n == 0) return false;
        return strip.getChildAt(Math.max(0, Math.min(i, n - 1))).requestFocus();
    }

    boolean isMoving() { return moving != null; }

    void startMove(AppCard card) {
        moving = card;
        card.requestFocus();
        card.setMoving(true);
    }

    /** Consumes keys while a card is lifted. */
    boolean handleKey(KeyEvent e) {
        if (moving == null) return false;
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) shift(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) shift(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BACK:
                if (!down) endMove();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            default:
                return false;
        }
    }

    private void shift(int d) {
        int i = strip.indexOfChild(moving);
        int j = i + d;
        if (i < 0 || j < 0 || j >= items.size()) return;
        Collections.swap(items, i, j);
        View neighbor = strip.getChildAt(j);
        strip.removeView(neighbor);
        strip.addView(neighbor, i);
        float delta = (w + gap) * d;
        ObjectAnimator.ofFloat(moving, View.TRANSLATION_X, -delta, 0f).setDuration(Ui.FOCUS_MS).start();
        ObjectAnimator.ofFloat(neighbor, View.TRANSLATION_X, delta, 0f).setDuration(Ui.FOCUS_MS).start();
        final AppCard m = moving;
        strip.post(() -> m.requestRectangleOnScreen(new Rect(-gap * 2, 0, m.getWidth() + gap * 2, m.getHeight()), false));
    }

    private void endMove() {
        AppCard m = moving;
        moving = null;
        m.setMoving(false);
        listener.onMoved(new ArrayList<>(items));
    }
}
