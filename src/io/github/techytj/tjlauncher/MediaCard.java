package io.github.techytj.tjlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * A 16:9 card for a Jellyfin item: thumbnail (or its title until it loads) and a progress bar.
 * Pops out when focused and presses in like a button ({@link CardPop}), same as app cards.
 */
final class MediaCard extends FrameLayout {
    final Jellyfin.Item item;
    private final ImageView image;
    private final TextView fallback;
    private final View ring;
    private final FrameLayout face;
    private final CardPop pop;

    MediaCard(Context c, Jellyfin.Item item, int w, int h) {
        super(c);
        this.item = item;
        setFocusable(true);
        setClickable(true);
        setLongClickable(true);
        setContentDescription(item.title);
        final int radius = Ui.dp(c, 12);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        // The face holds the artwork, clipped to rounded corners; the card itself stays unclipped
        // so its drop shadow can fall outside it.
        face = CardPop.face(this, radius);
        face.setBackgroundColor(0xFF1A1D24);
        setElevation(Ui.dp(c, 2));

        fallback = Ui.text(c, item.title, 14, Ui.TEXT2, Ui.MEDIUM);
        fallback.setGravity(Gravity.CENTER);
        fallback.setMaxLines(2);
        fallback.setEllipsize(TextUtils.TruncateAt.END);
        int p = Ui.dp(c, 10);
        fallback.setPadding(p, p, p, p);
        face.addView(fallback, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        image = new ImageView(c);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        face.addView(image, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        if (item.progress > 0.01) {
            View track = new View(c);
            track.setBackgroundColor(0x66000000);
            face.addView(track, new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 4), Gravity.BOTTOM));
            View bar = new View(c);
            bar.setBackgroundColor(0xFFAA5CC3); // Jellyfin purple
            face.addView(bar, new LayoutParams(Math.max(Ui.dp(c, 4), (int) (w * item.progress)), Ui.dp(c, 4), Gravity.BOTTOM));
        }

        // Crystal glass over the thumbnail, same as app tiles.
        View glass = new View(c);
        glass.setBackground(new GlassOverlay(radius, c.getResources().getDisplayMetrics().density));
        face.addView(glass, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        ring = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(radius);
        g.setStroke(Ui.dp(c, 3), 0xFFFFFFFF);
        ring.setBackground(CardPop.ring(this, g, radius));
        ring.setAlpha(0f);
        face.addView(ring, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        pop = new CardPop(this, ring, 0xFFAA5CC3, radius); // shadow in Jellyfin purple
    }

    /** A copy of the thumbnail for the options panel, or null if it hasn't loaded. */
    android.graphics.drawable.Drawable imageDrawable() {
        android.graphics.drawable.Drawable d = image.getDrawable();
        return d == null ? null : d.getConstantState().newDrawable().mutate();
    }

    void setImage(Bitmap b) {
        image.setImageBitmap(b);
        fallback.setVisibility(b == null ? VISIBLE : INVISIBLE);
    }

    @Override
    protected void onFocusChanged(boolean f, int dir, android.graphics.Rect prev) {
        super.onFocusChanged(f, dir, prev);
        pop.apply(f, isPressed(), false);
        pop.focusChanged(f, false);
    }

    /** OK held down: pushed in like a button. */
    @Override
    public void setPressed(boolean pressed) {
        boolean was = isPressed();
        super.setPressed(pressed);
        if (was != pressed && pop != null) pop.pressed(pressed, isFocused(), false);
    }

    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        pop.draw(canvas);
    }

    @Override
    protected void onDraw(android.graphics.Canvas canvas) {
        pop.drawShadow(canvas);
        super.onDraw(canvas);
    }
}
