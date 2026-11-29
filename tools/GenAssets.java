import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders Lumen's launcher banner and icon. Run: java tools/GenAssets.java res */
public class GenAssets {
    static final Color BG_A = new Color(0x0B1020), BG_B = new Color(0x221B4D);
    static final Color RING_A = new Color(0x67E8F9), RING_B = new Color(0x8B5CF6);

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        File res = new File(args.length > 0 ? args[0] : "res");
        banner(new File(res, "drawable-xhdpi/banner.png"), 320, 180);
        icon(new File(res, "mipmap-xhdpi/ic_launcher.png"), 96);
        icon(new File(res, "mipmap-xxxhdpi/ic_launcher.png"), 192);
    }

    static Graphics2D gfx(BufferedImage im) {
        Graphics2D g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    static void logo(Graphics2D g, float cx, float cy, float r) {
        RadialGradientPaint glow = new RadialGradientPaint(new Point2D.Float(cx, cy), r * 1.9f,
                new float[]{0f, 1f}, new Color[]{new Color(124, 140, 255, 90), new Color(124, 140, 255, 0)});
        g.setPaint(glow);
        g.fill(new Ellipse2D.Float(cx - r * 1.9f, cy - r * 1.9f, r * 3.8f, r * 3.8f));
        g.setPaint(new GradientPaint(cx - r, cy - r, RING_A, cx + r, cy + r, RING_B));
        g.setStroke(new BasicStroke(r * 0.26f));
        float rr = r * 0.84f;
        g.draw(new Ellipse2D.Float(cx - rr, cy - rr, rr * 2, rr * 2));
        g.setColor(Color.WHITE);
        float d = r * 0.38f;
        g.fill(new Ellipse2D.Float(cx - d / 2, cy - d / 2, d, d));
    }

    static void banner(File out, int w, int h) throws Exception {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = gfx(im);
        g.setPaint(new GradientPaint(0, 0, BG_A, w, h, BG_B));
        g.fillRect(0, 0, w, h);
        logo(g, 78, h / 2f, 34);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 52));
        g.drawString("Lumen", 132, h / 2f + 12);
        g.setColor(new Color(0xA5B4FC));
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        g.drawString("L A U N C H E R", 135, h / 2f + 38);
        g.dispose();
        write(im, out);
    }

    static void icon(File out, int s) throws Exception {
        BufferedImage im = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = gfx(im);
        g.setPaint(new GradientPaint(0, 0, BG_A, s, s, BG_B));
        float m = s * 0.04f;
        g.fill(new RoundRectangle2D.Float(m, m, s - 2 * m, s - 2 * m, s * 0.44f, s * 0.44f));
        logo(g, s / 2f, s / 2f, s * 0.27f);
        g.dispose();
        write(im, out);
    }

    static void write(BufferedImage im, File out) throws Exception {
        out.getParentFile().mkdirs();
        ImageIO.write(im, "png", out);
    }
}
