package io.github.techytj.tjlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

/**
 * TJLauncher's own icons drawn as small pieces of coloured crystal glass: a rounded square of
 * tinted glass, lighter at the top, with a bright rim catching the light, a curved gloss across
 * the upper half, a soft glow inside, and the white symbol floating on it with a faint shadow.
 * Each icon is rendered once into a small bitmap and cached (a few KB each).
 */
final class GlassIcon {
    /** Glass colours, picked per icon so a screen of them reads as a set. */
    private static final int[] HUES = {
            0xFF3B82F6, // blue
            0xFF8B5CF6, // violet
            0xFF14B8A6, // teal
            0xFFF97316, // orange
            0xFFEC4899, // pink
            0xFF22C55E, // green
            0xFF6366F1, // indigo
            0xFFEAB308, // amber
            0xFFEF4444, // red
            0xFF0EA5E9, // sky
    };

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(512 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    /** A glass tile {@code sizeDp} square holding icon {@code res}, in its own colour. */
    static Drawable of(Context c, int res, int sizeDp) {
        return of(c, res, sizeDp, hueFor(c, res));
    }

    static Drawable of(Context c, int res, int sizeDp, int hue) {
        int px = Ui.dp(c, sizeDp);
        String key = res + ":" + px + ":" + hue;
        Bitmap b = CACHE.get(key);
        if (b == null) {
            b = render(c, res, px, hue);
            CACHE.put(key, b);
        }
        return new BitmapDrawable(c.getResources(), b);
    }

    /** A stable colour per icon, with hand-picked ones for the familiar symbols. */
    static int hueFor(Context c, int res) {
        String n;
        try { n = c.getResources().getResourceEntryName(res); } catch (RuntimeException e) { n = ""; }
        switch (n) {
            case "ic_tune": case "ic_info": case "ic_search": return HUES[0];
            case "ic_jellyfin": case "ic_gamepad": case "ic_rows": return HUES[1];
            case "ic_wifi": case "ic_remote": case "ic_net_wifi": return HUES[2];
            case "ic_power": case "ic_volume": case "ic_speaker": return HUES[3];
            case "ic_music": case "ic_star": return HUES[4];
            case "ic_language": case "ic_refresh": case "ic_open": case "ic_play": return HUES[5];
            case "ic_apps": case "ic_sort": case "ic_edit": return HUES[6];
            case "ic_clock": case "ic_chart": case "ic_pip": return HUES[7];
            case "ic_lock": case "ic_rocket": case "ic_delete": case "ic_remove": return HUES[8];
            case "ic_settings": case "ic_code": case "ic_tv": case "ic_add": case "ic_move": return HUES[9];
            default: return HUES[Math.abs(n.hashCode()) % HUES.length];
        }
    }

    private static Bitmap render(Context c, int res, int s, int hue) {
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float pad = s * 0.04f, r = s * 0.27f;
        RectF box = new RectF(pad, pad, s - pad, s - pad);

        // Body: tinted glass, light at the top-left, deeper at the bottom-right, slightly see-through.
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setShader(new LinearGradient(0, pad, s * 0.35f, s - pad,
                new int[]{withAlpha(mix(hue, Color.WHITE, 0.35f), 0xF0), withAlpha(hue, 0xE6), withAlpha(mix(hue, Color.BLACK, 0.35f), 0xF0)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRoundRect(box, r, r, body);

        // Inner glow rising from the bottom, as if light passes through the glass.
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(s / 2f, s * 1.02f, s * 0.62f,
                new int[]{withAlpha(mix(hue, Color.WHITE, 0.6f), 0x8C), withAlpha(hue, 0)}, null, Shader.TileMode.CLAMP));
        cv.drawRoundRect(box, r, r, glow);

        // Gloss: a curved sheet of reflected light over the upper half.
        cv.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(box, r, r, android.graphics.Path.Direction.CW);
        cv.clipPath(clip);
        Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
        gloss.setShader(new LinearGradient(0, pad, 0, s * 0.55f,
                new int[]{0x73FFFFFF, 0x14FFFFFF}, null, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(-s * 0.35f, -s * 0.62f, s * 1.35f, s * 0.5f), gloss);
        cv.restore();

        // Rim: bright where the light hits (top-left), fading round to the bottom-right.
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, s * 0.03f));
        rim.setShader(new LinearGradient(0, 0, s, s,
                new int[]{0xE6FFFFFF, 0x33FFFFFF, 0x66FFFFFF}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        float h = rim.getStrokeWidth() / 2f;
        cv.drawRoundRect(new RectF(box.left + h, box.top + h, box.right - h, box.bottom - h), r - h, r - h, rim);

        // Symbol: white, floating, with a soft shadow beneath it.
        Drawable g = c.getDrawable(res).mutate();
        int gs = Math.round(s * 0.52f), gx = (s - gs) / 2, gy = (s - gs) / 2;
        Bitmap glyph = Bitmap.createBitmap(gs, gs, Bitmap.Config.ARGB_8888);
        g.setBounds(0, 0, gs, gs);
        g.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        g.draw(new Canvas(glyph));
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setMaskFilter(new BlurMaskFilter(Math.max(1f, s * 0.035f), BlurMaskFilter.Blur.NORMAL));
        sh.setColor(withAlpha(mix(hue, Color.BLACK, 0.6f), 0x99));
        Bitmap alpha = glyph.extractAlpha();
        cv.drawBitmap(alpha, gx, gy + s * 0.025f, sh);
        alpha.recycle();
        cv.drawBitmap(glyph, gx, gy, null);
        glyph.recycle();
        return b;
    }

    private static int withAlpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }

    private static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
