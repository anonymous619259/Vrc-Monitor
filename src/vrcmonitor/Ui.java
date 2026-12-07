package vrcmonitor;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.function.IntConsumer;

/** Small reusable widgets and helpers for the dashboard look. */
final class Ui {
    private Ui() {}

    // ── Status helpers ───────────────────────────────────────────────────────

    static Color statusColor(String state) {
        if ("online".equals(state)) return Theme.DOT_ONLINE;
        if ("active".equals(state)) return Theme.DOT_ACTIVE;
        return Theme.DOT_OFFLINE;
    }

    static String statusText(String state) {
        if ("online".equals(state))  return "In-game";
        if ("active".equals(state))  return "Active";
        if ("offline".equals(state)) return "Offline";
        return "Unknown";
    }

    // ── Factories ────────────────────────────────────────────────────────────

    static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    /** Call-to-action button: a deep-purple frosted button. */
    static JButton primary(String text) {
        GlassButton b = new GlassButton(text,
            Theme.alpha(Theme.ACCENT_DIM, 190), Theme.alpha(Theme.ACCENT, 215), Theme.alpha(Theme.ACCENT_DIM, 235),
            new Color(255, 255, 255, 70), new Color(255, 255, 255, 120));
        b.setFont(Theme.ui(Font.BOLD, 12));
        b.setForeground(Color.WHITE);
        return b;
    }

    /** Secondary button: dark frosted glass. */
    static JButton ghost(String text) {
        GlassButton b = new GlassButton(text,
            Theme.GLASS_BUTTON, Theme.GLASS_BUTTON_HOVER, Theme.GLASS_BUTTON_PRESS,
            Theme.GLASS_BUTTON_EDGE, new Color(255, 255, 255, 90));
        b.setFont(Theme.ui(Font.PLAIN, 12));
        b.setForeground(new Color(205, 205, 215));
        b.setMargin(new Insets(4, 10, 4, 10));
        return b;
    }

    static void placeholder(JTextField field, String text) {
        field.putClientProperty("JTextField.placeholderText", text);
    }

    static void antialias(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    // ── Glass button ─────────────────────────────────────────────────────────

    /** A translucent rounded button with a soft top highlight and a thin light edge. */
    static final class GlassButton extends JButton {
        private final Color fill, hoverFill, pressFill, edge, hoverEdge;

        GlassButton(String text, Color fill, Color hoverFill, Color pressFill, Color edge, Color hoverEdge) {
            super(text);
            this.fill      = fill;
            this.hoverFill = hoverFill;
            this.pressFill = pressFill;
            this.edge      = edge;
            this.hoverEdge = hoverEdge;
            setContentAreaFilled(false);
            setOpaque(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            putClientProperty("JComponent.minimumWidth", 0);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            antialias(g2);
            ButtonModel m = getModel();
            boolean lit = isEnabled() && m.isRollover();
            Color bg = !isEnabled() ? Theme.alpha(fill, fill.getAlpha() / 2)
                     : m.isPressed() ? pressFill
                     : lit ? hoverFill : fill;

            RoundRectangle2D.Float shape =
                new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.setColor(bg);
            g2.fill(shape);
            g2.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 28),
                0, Math.max(1, getHeight()), new Color(255, 255, 255, 0)));
            g2.fill(shape);
            g2.setColor(lit ? hoverEdge : edge);
            g2.draw(shape);
            g2.dispose();

            super.paintComponent(g); // text
        }
    }

    // ── Rounded panel ────────────────────────────────────────────────────────

    /** A panel with a rounded, bordered background. */
    static class RoundedPanel extends JPanel {
        private Color fill   = Theme.GLASS_PANEL;
        private Color border = Theme.GLASS_BORDER;
        private final int arc;

        RoundedPanel() { this(16); }

        RoundedPanel(int arc) {
            this.arc = arc;
            setOpaque(false);
        }

        void setFill(Color c)        { fill = c;   repaint(); }
        void setBorderColor(Color c) { border = c; repaint(); }
        Color getFill()              { return fill; }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            antialias(g2);
            RoundRectangle2D.Float shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, arc, arc);
            g2.setColor(fill);
            g2.fill(shape);
            g2.setColor(border);
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ── Pill (status badge) ──────────────────────────────────────────────────

    /** A rounded badge with a dot and text, tinted with one colour. */
    static class Pill extends JComponent {
        private final Font font;
        private String text = "";
        private Color color = Theme.DOT_OFFLINE;

        Pill(int fontSize, boolean bold) {
            font = Theme.ui(bold ? Font.BOLD : Font.PLAIN, fontSize);
            setFont(font);
            setOpaque(false);
        }

        void set(String text, Color color) {
            this.text  = text;
            this.color = color;
            revalidate();
            repaint();
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font);
            return new Dimension(24 + fm.stringWidth(text) + 12, fm.getHeight() + 8);
        }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }
        @Override public Dimension getMaximumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            antialias(g2);
            int w = getWidth(), h = getHeight();
            g2.setColor(Theme.alpha(color, 40));
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(color);
            g2.fillOval(10, (h - 8) / 2, 8, 8);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, 24, (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    // ── Avatar ───────────────────────────────────────────────────────────────

    /** A coloured circle with the person's initial and a status dot. */
    static class Avatar extends JComponent {
        static final int SIZE = 48;
        private String initial = "?";
        private Color base   = Theme.ACCENT_DIM;
        private Color status = Theme.DOT_OFFLINE;
        private Color ring   = Theme.SURFACE;

        Avatar() {
            setOpaque(false);
            Dimension d = new Dimension(SIZE, SIZE);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        void set(String name, String state) {
            initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
            float hue = ((name.hashCode() & 0x7fffffff) % 360) / 360f;
            base   = Color.getHSBColor(hue, 0.45f, 0.55f);
            status = statusColor(state);
            repaint();
        }

        /** The colour behind the avatar, so the status dot's outline blends in. */
        void setRing(Color c) { ring = c; repaint(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            antialias(g2);
            int d = 44;
            g2.setColor(base);
            g2.fillOval(0, 0, d, d);
            g2.setColor(Color.WHITE);
            g2.setFont(Theme.ui(Font.BOLD, 18));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initial, (d - fm.stringWidth(initial)) / 2, (d - fm.getHeight()) / 2 + fm.getAscent());
            g2.setColor(ring);
            g2.fillOval(30, 30, 18, 18);
            g2.setColor(status);
            g2.fillOval(33, 33, 12, 12);
            g2.dispose();
        }
    }

    // ── Segmented control ────────────────────────────────────────────────────

    /** A row of mutually exclusive buttons, like a tab bar in a rounded track. */
    static class Segmented extends RoundedPanel {
        Segmented(String[] labels, IntConsumer onSelect) {
            super(14);
            setLayout(new FlowLayout(FlowLayout.LEFT, 3, 3));
            setFill(Theme.GLASS_BUTTON);
            ButtonGroup group = new ButtonGroup();
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                SegmentButton b = new SegmentButton(labels[i]);
                b.addActionListener(e -> onSelect.accept(index));
                group.add(b);
                add(b);
                if (i == 0) b.setSelected(true);
            }
        }
    }

    private static final class SegmentButton extends JToggleButton {
        SegmentButton(String text) {
            super(text);
            setFont(Theme.ui(Font.BOLD, 12));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder(6, 18, 6, 18));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addItemListener(e -> setForeground(isSelected() ? Color.WHITE : Theme.TEXT_DIM));
            setForeground(Theme.TEXT_DIM);
        }

        @Override protected void paintComponent(Graphics g) {
            if (isSelected()) {
                Graphics2D g2 = (Graphics2D) g.create();
                antialias(g2);
                g2.setColor(Theme.alpha(Theme.ACCENT, 215));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
