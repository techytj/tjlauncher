package io.github.techytj.tjlauncher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * The focus and press effect shared by Home's cards (apps and Continue watching). Focused, a card
 * pops out towards you: grows with a small spring, rises, casts a shadow in its own colour and a
 * glint of light sweeps across it once. Pressing OK pushes it in like a button.
 * Every card sits on a soft drop shadow that deepens and falls further as the card rises, so it
 * reads as 3D and its edge shows even when the artwork is white. The shadow is one small
 * pre-blurred alpha bitmap shared by every card of the same size; nothing else is off-screen.
 */
final class CardPop {
    private static final OvershootInterpolator POP = new OvershootInterpolator(1.3f);
    private static final long POP_MS = 240, PRESS_MS = 70, GLINT_MS = 600;
    /** A tap on OK lasts ~50 ms; the pushed-in look is held at least this long so it's seen. */
    static final long MIN_PRESS_MS = 120;
    /** How long a card waits after a click before opening, so press and spring-back show. */
    static final long OPEN_DELAY_MS = MIN_PRESS_MS + 90;
    static final float FOCUSED = 1.1f, LIFTED = 1.13f, PRESSED = 0.98f;
    private long pressedAt;
    private final Runnable release = () -> apply(true, false, false);

    private final View card, ring;
    private final float dp;
    private final int radius;
    /** 0 = resting on the page, 1 = popped out; drives the drop shadow. */
    private float lift;
    private ValueAnimator liftAnim;
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap shadow;
    private int shadowPad;
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glintAt = new Matrix();
    private ValueAnimator glintAnim;
    private float glintT = -1f;

    CardPop(View card, View ring, int shadowColor, int radius) {
        this.card = card;
        this.ring = ring;
        this.radius = radius;
        dp = card.getResources().getDisplayMetrics().density;
        card.setWillNotDraw(false);
        shadowPaint.setColor(0xFF000000);
        card.setOutlineSpotShadowColor(shadowColor);
        card.setOutlineAmbientShadowColor(shadowColor);
    }

    /** OK went down or up on the card (from its setPressed). */
    void pressed(boolean down, boolean focused, boolean lifted) {
        card.removeCallbacks(release);
        if (down) {
            pressedAt = android.os.SystemClock.uptimeMillis();
            apply(focused, true, lifted);
            return;
        }
        long held = android.os.SystemClock.uptimeMillis() - pressedAt;
        if (focused && !lifted && held < MIN_PRESS_MS) card.postDelayed(release, MIN_PRESS_MS - held);
        else apply(focused, false, lifted);
    }

    /** Re-applies the look for the card's state; {@code lifted} is the move-mode state on Home. */
    void apply(boolean focused, boolean pressed, boolean lifted) {
        if (pressed && focused && !lifted) {
            card.animate().scaleX(PRESSED).scaleY(PRESSED).translationY(dp).translationZ(0)
                    .setDuration(PRESS_MS).setInterpolator(Ui.EASE).start();
            ring.animate().alpha(0.55f).setDuration(PRESS_MS).start();
            liftTo(0f, PRESS_MS);
            return;
        }
        boolean up = focused || lifted;
        float s = lifted ? LIFTED : focused ? FOCUSED : 1f;
        card.animate().scaleX(s).scaleY(s)
                .translationY(up ? -3 * dp : 0)
                .translationZ(up ? 16 * dp : 0)
                .setDuration(up ? POP_MS : Ui.FOCUS_MS)
                .setInterpolator(up ? POP : Ui.EASE).start();
        ring.animate().alpha(up ? 1f : 0f).setDuration(Ui.FOCUS_MS).start();
        liftTo(up ? 1f : 0f, up ? POP_MS : Ui.FOCUS_MS);
    }

    private void liftTo(float target, long ms) {
        if (liftAnim != null) liftAnim.cancel();
        if (lift == target) return;
        liftAnim = ValueAnimator.ofFloat(lift, target);
        liftAnim.setDuration(ms);
        liftAnim.setInterpolator(Ui.EASE);
        liftAnim.addUpdateListener(a -> { lift = (float) a.getAnimatedValue(); card.invalidate(); });
        liftAnim.start();
    }

    /** Call from the card's onDraw: the drop shadow under the card, outside its bounds. */
    void drawShadow(Canvas canvas) {
        int w = card.getWidth(), h = card.getHeight();
        if (w == 0 || h == 0) return;
        if (shadow == null || shadow.getWidth() != w + 2 * shadowPad || shadow.getHeight() != h + 2 * shadowPad) {
            shadowPad = Math.round(16 * dp);
            shadow = shadowBitmap(w, h, radius, shadowPad);
        }
        // Resting: close and faint. Popped out: deeper, lower and a little wider, like more height.
        float dy = (3 + 9 * lift) * dp;
        float grow = 1f + 0.04f * lift;
        shadowPaint.setAlpha(Math.round(110 + 120 * lift));
        canvas.save();
        canvas.translate(0, dy);
        canvas.scale(grow, grow, w / 2f, h / 2f);
        canvas.drawBitmap(shadow, -shadowPad, -shadowPad, shadowPaint);
        canvas.restore();
    }

    private static Bitmap cached;
    private static int cachedW, cachedH;

    /** A blurred rounded rectangle (alpha only), shared by every card of this size. */
    private static synchronized Bitmap shadowBitmap(int w, int h, int radius, int pad) {
        if (cached != null && cachedW == w && cachedH == h) return cached;
        Bitmap b = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ALPHA_8);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF000000);
        p.setMaskFilter(new BlurMaskFilter(pad * 0.6f, BlurMaskFilter.Blur.NORMAL));
        // Inset a little so the shadow peeks out mostly below, not as a halo all round.
        float in = pad * 0.15f;
        new Canvas(b).drawRoundRect(pad + in, pad + in, pad + w - in, pad + h - in, radius, radius, p);
        cached = b;
        cachedW = w;
        cachedH = h;
        return b;
    }

    /** The clipped inner layer that holds a card's artwork; the card itself stays unclipped. */
    static FrameLayout face(FrameLayout card, int radius) {
        FrameLayout f = new FrameLayout(card.getContext());
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        f.setClipToOutline(true);
        card.addView(f, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return f;
    }

    /**
     * The selection ring: {@code outer} (the white stroke) with a thin dark line just inside it,
     * so the ring still shows on white artwork.
     */
    static Drawable ring(View card, GradientDrawable outer, int radius) {
        float d = card.getResources().getDisplayMetrics().density;
        GradientDrawable inner = new GradientDrawable();
        inner.setCornerRadius(Math.max(0, radius - 3 * d));
        inner.setColor(0);
        inner.setStroke(Math.max(1, Math.round(1.5f * d)), 0x73000000);
        LayerDrawable l = new LayerDrawable(new Drawable[]{outer, inner});
        int in = Math.round(3 * d);
        l.setLayerInset(1, in, in, in, in);
        return l;
    }

    void focusChanged(boolean focused, boolean lifted) {
        card.removeCallbacks(release);
        stopGlint();
        if (focused && !lifted) sweepGlint();
    }

    private void sweepGlint() {
        glintAnim = ValueAnimator.ofFloat(0f, 1f);
        glintAnim.setStartDelay(90);
        glintAnim.setDuration(GLINT_MS);
        glintAnim.setInterpolator(Ui.EASE);
        glintAnim.addUpdateListener(a -> { glintT = (float) a.getAnimatedValue(); card.invalidate(); });
        glintAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { glintT = -1f; card.invalidate(); }
        });
        glintAnim.start();
    }

    private void stopGlint() {
        if (glintAnim != null) glintAnim.cancel();
        glintAnim = null;
        if (glintT >= 0) { glintT = -1f; card.invalidate(); }
    }

    /** Call at the end of the card's dispatchDraw. */
    void draw(Canvas canvas) {
        if (glintT < 0) return;
        int w = card.getWidth(), h = card.getHeight();
        if (glint.getShader() == null) {
            // A slanted band about a third of the card wide, brightest in the middle.
            glint.setShader(new LinearGradient(0, 0, w * 0.35f, h * 0.25f,
                    new int[]{0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }
        glintAt.setTranslate(-w * 0.45f + glintT * w * 1.5f, 0);
        glint.getShader().setLocalMatrix(glintAt);
        canvas.drawRoundRect(0, 0, w, h, radius, radius, glint);
    }
}
