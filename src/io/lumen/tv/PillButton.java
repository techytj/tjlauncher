package io.lumen.tv;

import android.animation.LayoutTransition;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Round icon button that expands into a labelled pill when focused. */
final class PillButton extends LinearLayout {
    private final GradientDrawable bg;
    private final ImageView icon;
    private final TextView label;

    PillButton(Context c, int iconRes, String text) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        setContentDescription(text);
        int h = Ui.dp(c, 44);
        setMinimumWidth(h);
        setMinimumHeight(h);
        setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
        bg = Ui.round(0x1AFFFFFF, h / 2f);
        setBackground(bg);
        LayoutTransition lt = new LayoutTransition();
        lt.enableTransitionType(LayoutTransition.CHANGING);
        lt.setDuration(Ui.FOCUS_MS);
        setLayoutTransition(lt);

        icon = new ImageView(c);
        icon.setImageDrawable(Ui.tinted(c, iconRes, Ui.TEXT));
        addView(icon, new LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
        label = Ui.text(c, text, 15, Ui.INK, Ui.MEDIUM);
        label.setVisibility(GONE);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(c, 8);
        lp.rightMargin = Ui.dp(c, 4);
        addView(label, lp);
    }

    @Override
    protected void onFocusChanged(boolean f, int direction, Rect prev) {
        super.onFocusChanged(f, direction, prev);
        bg.setColor(f ? 0xFFFFFFFF : 0x1AFFFFFF);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(f ? Ui.INK : Ui.TEXT));
        label.setVisibility(f ? VISIBLE : GONE);
        Ui.focusScale(this, f, 1.06f);
    }
}
