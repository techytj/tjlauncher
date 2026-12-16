package io.github.techytj.tjlauncher;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Dashed tile at the end of a row, e.g. "Edit apps". */
final class ActionCard extends FrameLayout {
    private final GradientDrawable bg;
    private final ImageView icon;
    private final TextView text;

    ActionCard(Context c, int iconRes, String label) {
        super(c);
        setFocusable(true);
        setClickable(true);
        setContentDescription(label);
        bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(c, 12));
        bg.setColor(0x0AFFFFFF);
        bg.setStroke(Ui.dp(c, 1.5f), 0x47FFFFFF, Ui.dp(c, 7), Ui.dp(c, 5));
        setBackground(bg);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        icon = new ImageView(c);
        icon.setImageDrawable(Ui.tinted(c, iconRes, 0xFFFFFFFF));
        icon.setAlpha(0.65f);
        col.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 30), Ui.dp(c, 30)));
        text = Ui.text(c, label, 14, Ui.TEXT2, Ui.MEDIUM);
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.topMargin = Ui.dp(c, 8);
        col.addView(text, lp);
        addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onFocusChanged(boolean f, int direction, Rect prev) {
        super.onFocusChanged(f, direction, prev);
        bg.setColor(f ? 0x26FFFFFF : 0x0AFFFFFF);
        bg.setStroke(Ui.dp(getContext(), f ? 2.5f : 1.5f), f ? 0xE6FFFFFF : 0x47FFFFFF,
                Ui.dp(getContext(), 7), Ui.dp(getContext(), 5));
        icon.setAlpha(f ? 1f : 0.65f);
        text.setTextColor(f ? Ui.TEXT : Ui.TEXT2);
        Ui.focusScale(this, f, 1.08f);
    }
}
