package vrcmonitor;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Draws a coloured dot plus the status text in the table's "status" column. */
final class StatusCellRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(JTable table, Object value,
            boolean isSelected, boolean hasFocus, int row, int col) {
        String text = value == null ? "unknown" : value.toString();

        final Color dotColor;
        switch (text.toLowerCase()) {
            case "online": dotColor = Theme.DOT_ONLINE; break;
            case "active": dotColor = Theme.DOT_ACTIVE; break;
            default:       dotColor = Theme.DOT_OFFLINE; break;
        }

        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        panel.setOpaque(true);
        panel.setBackground(isSelected ? Theme.ACCENT_DIM : (row % 2 == 0 ? Theme.SURFACE : Theme.SURFACE2));

        JLabel dot = new JLabel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(dotColor);
                int size = 8;
                g2.fillOval(2, (getHeight() - size) / 2, size, size);
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(12, 16));

        JLabel label = new JLabel(text);
        label.setFont(Theme.mono(Font.PLAIN, 12));
        label.setForeground(isSelected ? Theme.TEXT : dotColor);

        panel.add(dot);
        panel.add(label);
        return panel;
    }
}
