package io.lumen.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Settings shortcut: icon, title and a one-line description. Turns white when focused. */
final class SettingTile extends LinearLayout {
    private final GradientDrawable bg;
    private final ImageView icon;
    private final TextView title;
    private final TextView desc;
    private final int restColor;

    SettingTile(Context c, int iconRes, String titleText, String descText, int heightPx, boolean featured) {
        super(c);
        setOrientation(VERTICAL);
        setFocusable(true);
        setClickable(true);
        setContentDescription(titleText);
        setMinimumHeight(heightPx);
        int p = Ui.dp(c, 18);
        setPadding(p, p, p, p);
        restColor = featured ? 0x2E8AB4FF : 0x12FFFFFF;
        bg = Ui.round(restColor, Ui.dp(c, 14));
        if (featured) bg.setStroke(Ui.dp(c, 1), 0x558AB4FF);
        setBackground(bg);

        icon = new ImageView(c);
        icon.setImageDrawable(c.getDrawable(iconRes).mutate());
        icon.setImageTintList(ColorStateList.valueOf(featured ? 0xFFA8C7FF : Ui.TEXT));
        addView(icon, new LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26)));

        title = Ui.text(c, titleText, 15, Ui.TEXT, Ui.MEDIUM);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams tlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 14);
        addView(title, tlp);

        desc = Ui.text(c, descText, 12, Ui.TEXT2, Ui.REGULAR);
        desc.setMaxLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setLineSpacing(Ui.dp(c, 2), 1f);
        LayoutParams dlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(c, 6);
        addView(desc, dlp);
    }

    void setDescription(String s) {
        desc.setText(s);
    }

    @Override
    protected void onFocusChanged(boolean f, int direction, Rect prev) {
        super.onFocusChanged(f, direction, prev);
        bg.setColor(f ? 0xFFFFFFFF : restColor);
        icon.setImageTintList(ColorStateList.valueOf(f ? Ui.INK : Ui.TEXT));
        title.setTextColor(f ? Ui.INK : Ui.TEXT);
        desc.setTextColor(f ? 0xB30B0D12 : Ui.TEXT2);
        Ui.focusScale(this, f, 1.05f);
        animate().translationZ(f ? Ui.dp(getContext(), 10) : 0).setDuration(Ui.FOCUS_MS).start();
    }
}
