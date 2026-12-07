package vrcmonitor;

import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.IllegalComponentStateException;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Robot;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * The frosted-glass window background.
 *
 * Swing cannot blur what is behind a window, so this fakes it: when the window is
 * created it takes a screenshot of the desktop, blurs it, and paints that (plus a
 * dark tint and a soft highlight) as the window's background. The picture is
 * positioned by screen coordinates, so it lines up with the desktop while the
 * window is dragged around.
 */
final class Glass {
    private Glass() {}

    /** Use as a window's content pane; everything placed on it sits on frosted glass. */
    static class Backdrop extends JPanel {
        private final Window owner;
        private BufferedImage blurred;
        private Rectangle shotBounds;

        Backdrop(Window owner) {
            this(owner, new BorderLayout());
        }

        Backdrop(Window owner, LayoutManager layout) {
            super(layout);
            this.owner = owner;
            setOpaque(true);
            setBackground(Theme.BG);
            capture();
            owner.addComponentListener(new ComponentAdapter() {
                @Override public void componentMoved(ComponentEvent e)   { repaint(); }
                @Override public void componentResized(ComponentEvent e) { repaint(); }
            });
        }

        /**
         * Takes a fresh snapshot of the desktop. Call it only while the window is hidden,
         * otherwise the window ends up in its own background.
         */
        void refresh() {
            capture();
            repaint();
        }

        private void capture() {
            try {
                Rectangle all = virtualBounds();
                BufferedImage shot = new Robot().createScreenCapture(all);
                blurred = blur(shot);
                shotBounds = all;
            } catch (Exception | Error e) {
                blurred = null; // no screen access (e.g. headless): fall back to a plain tinted background
            }
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth(), h = getHeight();

            g2.setColor(Theme.BG);
            g2.fillRect(0, 0, w, h);

            if (blurred != null && isShowing()) {
                try {
                    Point p = getLocationOnScreen();
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.drawImage(blurred, shotBounds.x - p.x, shotBounds.y - p.y, shotBounds.width, shotBounds.height, null);
                } catch (IllegalComponentStateException ignored) {
                    // not on screen yet; the tint below is enough for this frame
                }
            }

            g2.setColor(Theme.GLASS_TINT);
            g2.fillRect(0, 0, w, h);
            g2.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 30),
                0, Math.max(1f, h * 0.5f), new Color(255, 255, 255, 0)));
            g2.fillRect(0, 0, w, h);
            g2.dispose();
        }
    }

    // ── Snapshot + blur ──────────────────────────────────────────────────────

    /** The rectangle covering every screen. */
    private static Rectangle virtualBounds() {
        GraphicsDevice[] screens = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        Rectangle all = screens[0].getDefaultConfiguration().getBounds();
        for (int i = 1; i < screens.length; i++) all = all.union(screens[i].getDefaultConfiguration().getBounds());
        return all;
    }

    /** Shrinks the picture to about 1/8 size, then blurs it. Painting it back at full size gives a soft, wide blur. */
    private static BufferedImage blur(BufferedImage src) {
        BufferedImage img = src;
        for (int i = 0; i < 3; i++) img = half(img);

        int w = img.getWidth(), h = img.getHeight();
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        for (int pass = 0; pass < 3; pass++) boxBlur(px, w, h, 3);
        return img;
    }

    private static BufferedImage half(BufferedImage in) {
        int w = Math.max(1, in.getWidth() / 2), h = Math.max(1, in.getHeight() / 2);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(in, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static void boxBlur(int[] px, int w, int h, int radius) {
        int[] tmp = new int[px.length];
        blurLines(px, tmp, w, h, radius, true);
        blurLines(tmp, px, w, h, radius, false);
    }

    /** One direction of a box blur, using a sliding window per row (or column). */
    private static void blurLines(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int lines  = horizontal ? h : w;
        int length = horizontal ? w : h;
        int stride = horizontal ? 1 : w;
        int n = 2 * r + 1;

        for (int line = 0; line < lines; line++) {
            int base = horizontal ? line * w : line;
            int rs = 0, gs = 0, bs = 0;
            for (int k = -r; k <= r; k++) {
                int c = in[base + clamp(k, length - 1) * stride];
                rs += (c >> 16) & 0xFF;
                gs += (c >> 8) & 0xFF;
                bs += c & 0xFF;
            }
            for (int i = 0; i < length; i++) {
                out[base + i * stride] = 0xFF000000 | ((rs / n) << 16) | ((gs / n) << 8) | (bs / n);
                int add = in[base + clamp(i + r + 1, length - 1) * stride];
                int rem = in[base + clamp(i - r, length - 1) * stride];
                rs += ((add >> 16) & 0xFF) - ((rem >> 16) & 0xFF);
                gs += ((add >> 8) & 0xFF)  - ((rem >> 8) & 0xFF);
                bs += (add & 0xFF)         - (rem & 0xFF);
            }
        }
    }

    private static int clamp(int v, int max) {
        return v < 0 ? 0 : Math.min(v, max);
    }
}
