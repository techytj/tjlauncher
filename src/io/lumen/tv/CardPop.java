package io.lumen.tv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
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
 * Only view properties are animated, plus a gradient drawn while the glint runs: no extra layers.
 */
final class CardPop {
    private static final OvershootInterpolator POP = new OvershootInterpolator(1.3f);
    private static final long POP_MS = 240, PRESS_MS = 70, GLINT_MS = 600;
    static final float FOCUSED = 1.1f, LIFTED = 1.13f, PRESSED = 1.03f;

    private final View card, ring;
    private final float dp;
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glintAt = new Matrix();
    private ValueAnimator glintAnim;
    private float glintT = -1f;

    CardPop(View card, View ring, int shadowColor) {
        this.card = card;
        this.ring = ring;
        dp = card.getResources().getDisplayMetrics().density;
        card.setOutlineSpotShadowColor(shadowColor);
        card.setOutlineAmbientShadowColor(shadowColor);
    }

    /** Re-applies the look for the card's state; {@code lifted} is the move-mode state on Home. */
    void apply(boolean focused, boolean pressed, boolean lifted) {
        if (pressed && focused && !lifted) {
            card.animate().scaleX(PRESSED).scaleY(PRESSED).translationY(0).translationZ(2 * dp)
                    .setDuration(PRESS_MS).setInterpolator(Ui.EASE).start();
            ring.animate().alpha(0.55f).setDuration(PRESS_MS).start();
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
    }

    void focusChanged(boolean focused, boolean lifted) {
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
        canvas.drawRect(0, 0, w, h, glint);
    }
}
