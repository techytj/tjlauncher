import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Renders TJLauncher's launcher banner and icon from the TechyTJ chip logo
 * (tools/brand/techytj_logo.svg, redrawn here in Java2D so the build needs no SVG tools).
 * Run: java tools/GenAssets.java res
 */
public class GenAssets {
    static final Color BG = new Color(0x0F1220), CHIP = new Color(0x161B2E);
    static final Color CYAN = new Color(0x3DDCFF), VIOLET = new Color(0xA78BFA);
    static final Color INK = new Color(0xE6F7FF);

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

    static BasicStroke stroke(float w, int cap, int join) { return new BasicStroke(w, cap, join, 10f); }

    static Path2D poly(float... xy) {
        Path2D p = new Path2D.Float();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        return p;
    }

    /** The chip logo, drawn in the SVG's 200x200 space at (x, y) scaled to size px. */
    static void logo(BufferedImage im, float x, float y, float size, boolean background) {
        float k = size / 200f;
        Graphics2D g = gfx(im);
        g.translate(x, y);
        g.scale(k, k);

        if (background) {
            g.setColor(BG);
            g.fill(new RoundRectangle2D.Float(0, 0, 200, 200, 48, 48));
        }

        // Pins
        g.setColor(new Color(CYAN.getRed(), CYAN.getGreen(), CYAN.getBlue(), 204));
        g.setStroke(stroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_MITER));
        for (int p : new int[]{66, 86, 100, 114, 134}) {
            g.draw(new Line2D.Float(p, 50, p, 32));
            g.draw(new Line2D.Float(p, 150, p, 168));
            g.draw(new Line2D.Float(50, p, 32, p));
            g.draw(new Line2D.Float(150, p, 168, p));
        }

        // Chip body
        RoundRectangle2D body = new RoundRectangle2D.Float(50, 50, 100, 100, 16, 16);
        g.setColor(CHIP);
        g.fill(body);
        g.setColor(CYAN);
        g.setStroke(stroke(5, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.draw(body);
        g.setStroke(stroke(3, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.draw(new Arc2D.Float(44, 54, 12, 12, 270, 90, Arc2D.OPEN)); // pin-1 notch

        // "Techy" in segmented strokes
        g.setColor(INK);
        g.setStroke(stroke(2, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
        g.draw(poly(75, 60, 81, 60)); g.draw(poly(78, 60, 78, 70));                 // T
        g.draw(poly(92, 60, 86, 60, 86, 70, 92, 70, 92, 65, 86, 65));               // e
        g.draw(poly(103, 60, 97, 60, 97, 70, 103, 70));                             // c
        g.draw(poly(108, 60, 108, 70)); g.draw(poly(108, 65, 114, 65, 114, 70));    // h
        g.draw(poly(119, 60, 119, 65, 125, 65)); g.draw(poly(125, 60, 125, 70));    // y

        // T crossbar
        g.setColor(Color.WHITE);
        g.setStroke(stroke(9, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.draw(poly(70, 80, 128, 80));
        g.dispose();

        // Blocky J with a glow: a blurred copy underneath, then the sharp stroke
        Shape j = stroke(11, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER).createStrokedShape(poly(100, 80, 100, 130, 82, 130, 82, 116));
        glow(im, x, y, k, j, 2.5f);

        g = gfx(im);
        g.translate(x, y);
        g.scale(k, k);
        g.setColor(CYAN);
        g.fill(j);

        // Traces and pads
        g.setColor(VIOLET);
        g.setStroke(stroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(poly(128, 80, 144, 80, 144, 100));
        g.draw(poly(82, 116, 72, 116, 72, 102));
        g.fill(new Rectangle2D.Float(140, 96, 8, 8));
        g.fill(new Rectangle2D.Float(68, 98, 8, 8));
        g.setColor(Color.WHITE);
        g.fill(new Rectangle2D.Float(124, 76, 8, 8));
        g.dispose();
    }

    /** Gaussian-ish blur of shape (in logo units) composited onto im, like the SVG's feGaussianBlur. */
    static void glow(BufferedImage im, float x, float y, float k, Shape shape, float sigma) {
        BufferedImage layer = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = gfx(layer);
        g.translate(x, y);
        g.scale(k, k);
        g.setColor(CYAN);
        g.fill(shape);
        g.dispose();
        float s = Math.max(0.6f, sigma * k);
        int r = (int) Math.ceil(s * 3);
        float[] w = new float[2 * r + 1];
        float sum = 0;
        for (int i = -r; i <= r; i++) sum += w[i + r] = (float) Math.exp(-(i * i) / (2 * s * s));
        for (int i = 0; i < w.length; i++) w[i] /= sum;
        ConvolveOp h = new ConvolveOp(new Kernel(w.length, 1, w), ConvolveOp.EDGE_NO_OP, null);
        ConvolveOp v = new ConvolveOp(new Kernel(1, w.length, w), ConvolveOp.EDGE_NO_OP, null);
        BufferedImage blurred = v.filter(h.filter(layer, null), null);
        Graphics2D out = im.createGraphics();
        out.drawImage(blurred, 0, 0, null);
        out.dispose();
    }

    static void banner(File out, int w, int h) throws Exception {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = gfx(im);
        g.setPaint(new GradientPaint(0, 0, BG, w, h, new Color(0x1A1640)));
        g.fillRect(0, 0, w, h);
        g.dispose();

        float size = 150;
        logo(im, 2, (h - size) / 2f, size, false);

        g = gfx(im);
        float tx = 150, maxW = w - tx - 12;
        Font title = new Font("SansSerif", Font.BOLD, 40);
        while (g.getFontMetrics(title).stringWidth("TJLauncher") > maxW) title = title.deriveFont(title.getSize2D() - 1);
        g.setFont(title);
        g.setColor(Color.WHITE);
        g.drawString("TJ", tx, h / 2f + 8);
        int tj = g.getFontMetrics().stringWidth("TJ");
        g.setColor(CYAN);
        g.drawString("Launcher", tx + tj, h / 2f + 8);
        g.setColor(VIOLET);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.drawString("b y   T e c h y T J", tx + 2, h / 2f + 32);
        g.dispose();
        write(im, out);
    }

    static void icon(File out, int s) throws Exception {
        BufferedImage im = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        logo(im, 0, 0, s, true);
        write(im, out);
    }

    static void write(BufferedImage im, File out) throws Exception {
        out.getParentFile().mkdirs();
        ImageIO.write(im, "png", out);
    }
}
