package io.lumen.tv;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Home apps laid out in rows (scrolls vertically inside whatever ScrollView holds it), with an
 * optional trailing tile and a "move" mode: the lifted card follows the D-pad in all four
 * directions while the others slide out of its way; OK or Back drops it.
 */
final class FavoriteGrid {
    interface Listener {
        void onCardFocused(AppCard card);
        void onCardClicked(AppCard card);
        void onCardLongPressed(AppCard card);
        void onMoved(List<AppInfo> order);
    }

    final LinearLayout view;
    private final Context c;
    private final int cols, w, h, hGap, vGap;
    private final Listener listener;
    private final List<AppInfo> items = new ArrayList<>();
    private final Map<AppInfo, AppCard> cards = new IdentityHashMap<>();
    private View trailing;
    private AppCard moving;

    FavoriteGrid(Context c, int cols, int w, int h, int hGap, int vGap, Listener l) {
        this.c = c;
        this.cols = cols;
        this.w = w;
        this.h = h;
        this.hGap = hGap;
        this.vGap = vGap;
        this.listener = l;
        view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setClipChildren(false);
        view.setClipToPadding(false);
    }

    void setTrailing(View v) { trailing = v; }

    List<AppInfo> items() { return items; }

    boolean sameAs(List<AppInfo> other) {
        if (other.size() != items.size()) return false;
        for (int i = 0; i < other.size(); i++) if (other.get(i) != items.get(i)) return false;
        return true;
    }

    void setItems(List<AppInfo> list) {
        items.clear();
        items.addAll(list);
        cards.clear();
        moving = null;
        for (AppInfo a : items) {
            AppCard card = new AppCard(c, a, w, h);
            card.setOnFocusChangeListener((v, f) -> { if (f) listener.onCardFocused((AppCard) v); });
            card.setOnClickListener(v -> listener.onCardClicked((AppCard) v));
            card.setOnLongClickListener(v -> {
                listener.onCardLongPressed((AppCard) v);
                return true;
            });
            cards.put(a, card);
        }
        layout();
    }

    /** All tiles in display order: the cards, then the trailing tile. */
    private List<View> cells() {
        List<View> out = new ArrayList<>();
        for (AppInfo a : items) out.add(cards.get(a));
        if (trailing != null) out.add(trailing);
        return out;
    }

    /** (Re)places the existing tile views into rows, keeping the same view instances. */
    private void layout() {
        for (int r = 0; r < view.getChildCount(); r++) ((ViewGroup) view.getChildAt(r)).removeAllViews();
        view.removeAllViews();
        List<View> cells = cells();
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(c);
                row.setClipChildren(false);
                row.setClipToPadding(false);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h);
                if (i > 0) rp.topMargin = vGap;
                view.addView(row, rp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
            if (i % cols != 0) lp.leftMargin = hGap;
            View cell = cells.get(i);
            // The trailing tile is shared and may still sit in a previous layout.
            if (cell.getParent() instanceof ViewGroup) ((ViewGroup) cell.getParent()).removeView(cell);
            row.addView(cell, lp);
        }
    }

    int indexOf(View v) {
        if (!(v instanceof AppCard)) return -1;
        AppInfo a = ((AppCard) v).app;
        for (int i = 0; i < items.size(); i++) if (items.get(i) == a && cards.get(a) == v) return i;
        return -1;
    }

    boolean contains(View v) {
        return v != null && (v == trailing || indexOf(v) >= 0);
    }

    /** The tile at {@code i} (or the trailing tile past the end), or null if empty. */
    View cell(int i) {
        List<View> cells = cells();
        return cells.isEmpty() ? null : cells.get(Math.max(0, Math.min(i, cells.size() - 1)));
    }

    /** Focuses the tile at {@code i}, clamped; falls through to the trailing tile. */
    boolean focusIndex(int i) {
        List<View> cells = cells();
        if (cells.isEmpty()) return false;
        return cells.get(Math.max(0, Math.min(i, cells.size() - 1))).requestFocus();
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
                if (down) moveBy(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) moveBy(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) moveBy(-cols);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) moveBy(cols);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BACK:
                if (!down) endMove();
                return true;
            default:
                return false;
        }
    }

    private void moveBy(int d) {
        int i = items.indexOf(moving.app);
        int j = Math.max(0, Math.min(items.size() - 1, i + d));
        if (i < 0 || j == i) return;

        // Remember where every tile is on screen now, re-flow, then slide each from old to new.
        Map<View, int[]> before = new IdentityHashMap<>();
        for (View v : cells()) before.put(v, pos(v, true));
        items.add(j, items.remove(i));
        final AppCard m = moving;
        layout();
        m.requestFocus();
        view.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                view.getViewTreeObserver().removeOnPreDrawListener(this);
                for (Map.Entry<View, int[]> e : before.entrySet()) {
                    View v = e.getKey();
                    int[] now = pos(v, false);
                    float dx = e.getValue()[0] - now[0], dy = e.getValue()[1] - now[1];
                    if (dx == 0 && dy == 0) continue;
                    ObjectAnimator.ofPropertyValuesHolder(v,
                            PropertyValuesHolder.ofFloat(View.TRANSLATION_X, dx, 0f),
                            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, dy, 0f))
                            .setDuration(220).start();
                }
                int margin = vGap * 2;
                m.requestRectangleOnScreen(new Rect(-hGap, -margin, m.getWidth() + hGap, m.getHeight() + margin), false);
                return true;
            }
        });
    }

    private int[] pos(View v, boolean withTranslation) {
        Rect r = new Rect(0, 0, 0, 0);
        if (v.getParent() == null) return new int[]{0, 0};
        view.offsetDescendantRectToMyCoords(v, r);
        int tx = withTranslation ? Math.round(v.getTranslationX()) : 0;
        int ty = withTranslation ? Math.round(v.getTranslationY()) : 0;
        return new int[]{r.left + tx, r.top + ty};
    }

    private void endMove() {
        AppCard m = moving;
        moving = null;
        m.setMoving(false);
        listener.onMoved(new ArrayList<>(items));
    }
}
