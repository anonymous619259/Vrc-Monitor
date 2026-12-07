package vrcmonitor;

import javax.swing.JPanel;
import javax.swing.Scrollable;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;

/**
 * Lays its children out as a wrapping grid of equal-height cards that stretch
 * to fill the width. Put it in a scroll pane; it follows the viewport width.
 */
final class CardGrid extends JPanel implements Scrollable {
    private static final int GAP = 12;
    private static final int MIN_CARD_WIDTH = 290;
    private static final int CARD_HEIGHT = 116;

    CardGrid() {
        super(null);
        setOpaque(false);
    }

    private static int columns(int width) {
        return Math.max(1, (width + GAP) / (MIN_CARD_WIDTH + GAP));
    }

    @Override public void doLayout() {
        int cols = columns(getWidth());
        int cardWidth = (getWidth() - (cols - 1) * GAP) / cols;
        int i = 0;
        for (Component c : getComponents()) {
            c.setBounds((i % cols) * (cardWidth + GAP), (i / cols) * (CARD_HEIGHT + GAP), cardWidth, CARD_HEIGHT);
            i++;
        }
    }

    @Override public Dimension getPreferredSize() {
        int width = getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : 900;
        int cols = columns(width);
        int rows = (getComponentCount() + cols - 1) / cols;
        return new Dimension(width, rows == 0 ? 0 : rows * CARD_HEIGHT + (rows - 1) * GAP);
    }

    // ── Scrollable ───────────────────────────────────────────────────────────

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 24; }
    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return CARD_HEIGHT; }
    @Override public boolean getScrollableTracksViewportWidth()  { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }
}
