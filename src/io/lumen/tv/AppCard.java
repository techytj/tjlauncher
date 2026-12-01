package io.lumen.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A 16:9 app tile. Shows the TV banner, or the icon on an accent gradient when there is none.
 * Focused, it pops out towards you: springs up in size, rises, casts a shadow in the app's own
 * colour and a glint of light sweeps across it once. Pressing OK pushes it in like a button.
 */
final class AppCard extends FrameLayout {
    private static final OvershootInterpolator POP = new OvershootInterpolator(2.2f);
    private static final long POP_MS = 260, PRESS_MS = 70, GLINT_MS = 620;
    final AppInfo app;
    private final View ring;
    private final GradientDrawable ringBg;
    private final ImageView badge;
    private final int radius;
    private boolean moving;
    /** The glint: a soft diagonal band of light, drawn only while it sweeps across. */
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glintAt = new Matrix();
    private ValueAnimator glintAnim;
    private float glintT = -1f;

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
        setClipToOutline(true);
        setElevation(Ui.dp(c, 2));
        // The lifted card's shadow takes the app's colour, so it seems to glow off the page.
        setOutlineSpotShadowColor(app.accent());
        setOutlineAmbientShadowColor(app.accent());

        Drawable banner = app.newBanner();
        if (banner != null) {
            setBackgroundColor(0xFF1A1D24);
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(banner);
            addView(iv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        } else {
            setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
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
            addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        badge = new ImageView(c);
        badge.setImageDrawable(Ui.tinted(c, R.drawable.ic_star, 0xFFFFD54F));
        int bp = Ui.dp(c, 4);
        badge.setPadding(bp, bp, bp, bp);
        badge.setBackground(Ui.round(0xB3000000, Ui.dp(c, 12)));
        badge.setVisibility(GONE);
        LayoutParams blp = new LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.TOP | Gravity.END);
        blp.topMargin = blp.rightMargin = Ui.dp(c, 6);
        addView(badge, blp);

        ring = new View(c);
        ringBg = new GradientDrawable();
        ringBg.setCornerRadius(radius);
        ringBg.setColor(0);
        ringBg.setStroke(Ui.dp(c, 3), 0xFFFFFFFF);
        ring.setBackground(ringBg);
        ring.setAlpha(0f);
        addView(ring, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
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
        if (gainFocus && !moving) sweepGlint(); else stopGlint();
    }

    /** OK held down on the card: View sets this on key down and clears it on key up. */
    @Override
    public void setPressed(boolean pressed) {
        boolean was = isPressed();
        super.setPressed(pressed);
        if (was != pressed) applyState();
    }

    private void applyState() {
        boolean f = isFocused(), p = isPressed() && f && !moving;
        float dp = getResources().getDisplayMetrics().density;
        if (p) {
            // Pushed in: smaller, back down on the page, shadow almost gone. Quick, like a key.
            animate().scaleX(1.05f).scaleY(1.05f).translationY(0).translationZ(3 * dp)
                    .setDuration(PRESS_MS).setInterpolator(Ui.EASE).start();
            ring.animate().alpha(0.55f).setDuration(PRESS_MS).start();
            return;
        }
        float s = moving ? 1.16f : f ? 1.14f : 1f;
        boolean up = f || moving;
        animate().scaleX(s).scaleY(s)
                .translationY(up ? -6 * dp : 0)
                .translationZ(up ? 26 * dp : 0)
                .setDuration(up ? POP_MS : Ui.FOCUS_MS)
                .setInterpolator(up ? POP : Ui.EASE).start();
        ring.animate().alpha(up ? 1f : 0f).setDuration(Ui.FOCUS_MS).start();
    }

    private void sweepGlint() {
        stopGlint();
        glintAnim = ValueAnimator.ofFloat(0f, 1f);
        glintAnim.setStartDelay(90);
        glintAnim.setDuration(GLINT_MS);
        glintAnim.setInterpolator(Ui.EASE);
        glintAnim.addUpdateListener(a -> { glintT = (float) a.getAnimatedValue(); invalidate(); });
        glintAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { glintT = -1f; invalidate(); }
        });
        glintAnim.start();
    }

    private void stopGlint() {
        if (glintAnim != null) glintAnim.cancel();
        glintAnim = null;
        if (glintT >= 0) { glintT = -1f; invalidate(); }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (glintT < 0) return;
        int w = getWidth(), h = getHeight();
        if (glint.getShader() == null) {
            // A band about a third of the card wide, slanted, brightest in the middle.
            glint.setShader(new LinearGradient(0, 0, w * 0.35f, h * 0.25f,
                    new int[]{0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }
        glintAt.setTranslate(-w * 0.45f + glintT * w * 1.5f, 0);
        glint.getShader().setLocalMatrix(glintAt);
        canvas.drawRect(0, 0, w, h, glint);
    }
}
