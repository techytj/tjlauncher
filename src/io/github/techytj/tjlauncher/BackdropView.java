package io.github.techytj.tjlauncher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

/**
 * Soft, blurred artwork of the focused app, faded out towards the left and bottom so it
 * melts into the page. Cross-fades when the artwork changes.
 */
final class BackdropView extends View {
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect dst = new Rect();
    private Bitmap cur, prev;
    private Shader curShader, prevShader, maskShader;
    private float t = 1f;
    private ValueAnimator anim;
    private static final float STRENGTH = 0.62f;

    BackdropView(Context c) {
        super(c);
        // Drawn with shaders, so no off-screen layer (a full-size GPU buffer) is needed.
    }

    /** Forgets the artwork and frees the off-screen layer (used while TJLauncher is hidden). */
    void clear() {
        if (anim != null) anim.cancel();
        cur = prev = null;
        curShader = prevShader = null;
        invalidate();
    }

    void setBitmap(Bitmap b) {

        if (b == cur) return;
        prev = cur;
        prevShader = curShader;
        cur = b;
        curShader = shaderFor(b);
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
        maskShader = new ComposeShader(horiz, vert, PorterDuff.Mode.DST_IN);
        curShader = shaderFor(cur);
        prevShader = shaderFor(prev);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (prevShader != null && t < 1f) {
            bmp.setShader(prevShader);
            bmp.setAlpha(Math.round(255 * STRENGTH * (1f - t)));
            c.drawRect(dst, bmp);
        }
        if (curShader != null) {
            bmp.setShader(curShader);
            bmp.setAlpha(Math.round(255 * STRENGTH * t));
            c.drawRect(dst, bmp);
        }
    }

    /** The artwork stretched over the view, faded out by the mask. */
    private Shader shaderFor(Bitmap b) {
        if (b == null || maskShader == null || dst.isEmpty()) return null;
        BitmapShader bs = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(dst.width() / (float) b.getWidth(), dst.height() / (float) b.getHeight());
        bs.setLocalMatrix(m);
        return new ComposeShader(bs, maskShader, PorterDuff.Mode.DST_IN);
    }
}
