package io.lumen.tv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Turns an app's artwork into a tile of crystal glass: a curved gloss of reflected light over
 * the top, a faint frosted haze, depth shading along the bottom, a bright rim where the light
 * catches the top-left edge and a thin highlight just inside it. Laid over the artwork; drawn
 * with a few gradients (shaders rebuilt only when the size changes), no bitmaps or layers.
 */
final class GlassOverlay extends Drawable {
    private final float radius, density;
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haze = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint depth = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF box = new RectF(), glossOval = new RectF(), rimBox = new RectF(), innerBox = new RectF();

    GlassOverlay(float radius, float density) {
        this.radius = radius;
        this.density = density;
        rim.setStyle(Paint.Style.STROKE);
        inner.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float w = b.width(), h = b.height();
        box.set(b);
        clip.reset();
        clip.addRoundRect(box, radius, radius, Path.Direction.CW);

        // Gloss: a wide curved sheet over the top ~45%, bright at the top edge.
        glossOval.set(b.left - w * 0.25f, b.top - h * 1.05f, b.right + w * 0.25f, b.top + h * 0.45f);
        gloss.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.45f,
                new int[]{0x66FFFFFF, 0x1FFFFFFF, 0x08FFFFFF}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        // Haze: the faint frosting of glass, a touch lighter towards the top-left.
        haze.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0x1AFFFFFF, 0x00FFFFFF, 0x0DFFFFFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        // Depth: the glass thickening towards the bottom edge.
        depth.setShader(new LinearGradient(0, b.bottom - h * 0.35f, 0, b.bottom,
                new int[]{0x00000000, 0x40000000}, null, Shader.TileMode.CLAMP));

        float sw = Math.max(1f, 1.6f * density);
        rim.setStrokeWidth(sw);
        rim.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xE6FFFFFF, 0x40FFFFFF, 0x1AFFFFFF, 0x73FFFFFF}, new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        rimBox.set(box.left + sw / 2, box.top + sw / 2, box.right - sw / 2, box.bottom - sw / 2);

        float iw = Math.max(1f, density);
        inner.setStrokeWidth(iw);
        inner.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.5f,
                new int[]{0x59FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        float in = sw + iw;
        innerBox.set(box.left + in, box.top + in, box.right - in, box.bottom - in);
    }

    @Override
    public void draw(Canvas c) {
        c.save();
        c.clipPath(clip);
        c.drawRect(box, haze);
        c.drawRect(box, depth);
        c.drawOval(glossOval, gloss);
        c.restore();
        c.drawRoundRect(innerBox, Math.max(0, radius - 3 * density), Math.max(0, radius - 3 * density), inner);
        c.drawRoundRect(rimBox, radius, radius, rim);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
