package io.github.techytj.tjlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A 16:9 app tile. Shows the TV banner, or the icon on an accent gradient when there is none.
 * Focus and press effects come from {@link CardPop}, with the shadow in the app's colour.
 */
final class AppCard extends FrameLayout {
    final AppInfo app;
    private final View ring;
    private final FrameLayout face;
    private final GradientDrawable ringBg;
    private final ImageView badge;
    private final int radius;
    private boolean moving;
    private CardPop pop;

    AppCard(Context c, AppInfo app, int w, int h) {
        super(c);
        this.app = app;
        radius = Ui.dp(c, 12);
        setFocusable(true);
        setClickable(true);
        setLongClickable(true);
        setContentDescription(app.label);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        // The face holds the artwork, clipped to rounded corners; the card itself stays unclipped
        // so its drop shadow can fall outside it.
        face = CardPop.face(this, radius);
        setElevation(Ui.dp(c, 2));

        Drawable banner = app.newBanner();
        if (banner != null) {
            face.setBackgroundColor(0xFF1A1D24);
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(banner);
            face.addView(iv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        } else {
            face.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Ui.shade(app.accent(), 0.62f), Ui.shade(app.accent(), 0.26f)}));
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            ImageView icon = new ImageView(c);
            icon.setImageDrawable(app.newIcon());
            int s = Math.round(h * 0.44f);
            col.addView(icon, new LinearLayout.LayoutParams(s, s));
            TextView t = Ui.text(c, app.label, h > Ui.dp(c, 100) ? 14 : 12, Ui.TEXT, Ui.MEDIUM);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w - Ui.dp(c, 16), LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(c, 8);
            col.addView(t, lp);
            face.addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        // Crystal glass over the artwork: gloss, haze, depth and a light-catching rim.
        View glass = new View(c);
        glass.setBackground(new GlassOverlay(radius, c.getResources().getDisplayMetrics().density));
        face.addView(glass, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        badge = new ImageView(c);
        badge.setImageDrawable(Ui.tinted(c, R.drawable.ic_star, 0xFFFFD54F));
        int bp = Ui.dp(c, 4);
        badge.setPadding(bp, bp, bp, bp);
        badge.setBackground(Ui.round(0xB3000000, Ui.dp(c, 12)));
        badge.setVisibility(GONE);
        LayoutParams blp = new LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.TOP | Gravity.END);
        blp.topMargin = blp.rightMargin = Ui.dp(c, 6);
        face.addView(badge, blp);

        ring = new View(c);
        ringBg = new GradientDrawable();
        ringBg.setCornerRadius(radius);
        ringBg.setColor(0);
        ringBg.setStroke(Ui.dp(c, 3), 0xFFFFFFFF);
        ring.setBackground(CardPop.ring(this, ringBg, radius));
        ring.setAlpha(0f);
        face.addView(ring, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        pop = new CardPop(this, ring, app.accent(), radius);
    }

    void setPinned(boolean pinned) {
        badge.setVisibility(pinned ? VISIBLE : GONE);
    }

    /** "Lifted" state while the card is being reordered. */
    void setMoving(boolean m) {
        moving = m;
        ringBg.setStroke(Ui.dp(getContext(), m ? 4 : 3), m ? 0xFF8AB4FF : 0xFFFFFFFF);
        applyState();
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        applyState();
        pop.focusChanged(gainFocus, moving);
    }

    /** OK held down on the card: View sets this on key down and clears it on key up. */
    @Override
    public void setPressed(boolean pressed) {
        boolean was = isPressed();
        super.setPressed(pressed);
        if (was != pressed && pop != null) pop.pressed(pressed, isFocused(), moving);
    }

    private void applyState() {
        pop.apply(isFocused(), isPressed(), moving);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        pop.draw(canvas);
    }

    @Override
    protected void onDraw(android.graphics.Canvas canvas) {
        pop.drawShadow(canvas);
        super.onDraw(canvas);
    }
}
