package io.lumen.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

/**
 * Soft, blurred artwork of the focused app, faded out towards the left and bottom so it
 * melts into the page. Cross-fades when the artwork changes.
 */
final class BackdropView extends View {
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint mask = new Paint();
    private final Rect dst = new Rect();
    private Bitmap cur, prev;
    private float t = 1f;
    private ValueAnimator anim;
    private static final float STRENGTH = 0.62f;

    BackdropView(Context c) {
        super(c);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** Forgets the artwork and frees the off-screen layer (used while Lumen is hidden). */
    void clear() {
        if (anim != null) anim.cancel();
        cur = prev = null;
        setLayerType(LAYER_TYPE_NONE, null);
        invalidate();
    }

    void setBitmap(Bitmap b) {
        if (getLayerType() != LAYER_TYPE_HARDWARE) setLayerType(LAYER_TYPE_HARDWARE, null);
        if (b == cur) return;
        prev = cur;
        cur = b;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(520);
        anim.setInterpolator(Ui.EASE);
        anim.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        t = 0f;
        anim.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        dst.set(0, 0, w, h);
        Shader horiz = new LinearGradient(0, 0, w, 0, new int[]{0x00000000, 0x80000000, 0xFF000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        Shader vert = new LinearGradient(0, 0, 0, h, new int[]{0xFF000000, 0xB0000000, 0x00000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        mask.setShader(new ComposeShader(horiz, vert, PorterDuff.Mode.DST_IN));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (cur == null && prev == null) return;
        int sc = c.saveLayer(0, 0, getWidth(), getHeight(), null);
        if (prev != null && t < 1f) {
            bmp.setAlpha(Math.round(255 * STRENGTH * (1f - t)));
            c.drawBitmap(prev, null, dst, bmp);
        }
        if (cur != null) {
            bmp.setAlpha(Math.round(255 * STRENGTH * t));
            c.drawBitmap(cur, null, dst, bmp);
        }
        c.drawRect(dst, mask);
        c.restoreToCount(sc);
    }
}
