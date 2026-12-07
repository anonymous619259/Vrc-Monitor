package vrcmonitor;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** A summary tile: small title, big coloured value, optional subtitle. Can act as a filter button. */
final class StatCard extends Ui.RoundedPanel {
    private final JLabel valueLabel;
    private final JLabel subLabel;
    private final Color accent;

    StatCard(String title, Color accent, Runnable onClick) {
        this.accent = accent;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JLabel titleLabel = Ui.label(title, Theme.ui(Font.PLAIN, 11), Theme.TEXT_DIM);
        valueLabel = Ui.label("0", Theme.ui(Font.BOLD, 26), accent);
        subLabel   = Ui.label(" ", Theme.ui(Font.PLAIN, 11), Theme.TEXT_FAINT);
        for (JLabel l : new JLabel[]{titleLabel, valueLabel, subLabel}) {
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(l);
        }

        if (onClick != null) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) onClick.run();
                }
            });
        }
    }

    void setValue(String value)    { valueLabel.setText(value); }
    void setSubtitle(String text)  { subLabel.setText(text.isEmpty() ? " " : text); }

    /** Highlights the card's border (used to show which filter is selected). */
    void setActive(boolean active) { setBorderColor(active ? accent : Theme.GLASS_BORDER); }
}
