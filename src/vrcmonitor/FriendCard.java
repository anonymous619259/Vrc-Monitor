package vrcmonitor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;

/** One friend as a card: avatar, name, status badge, last check, and a menu of actions. */
final class FriendCard extends Ui.RoundedPanel {

    interface Actions {
        void openInstances(String userId);
        void setTracking(String userId, boolean enabled);
        void copyId(String userId);
        void remove(String userId);
    }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final String userId;
    private final Actions actions;
    private final Ui.Avatar avatar = new Ui.Avatar();
    private final JLabel nameLabel = Ui.label("", Theme.ui(Font.BOLD, 15), Theme.TEXT);
    private final Ui.Pill badge = new Ui.Pill(12, true);
    private final JLabel detail = Ui.label("", Theme.ui(Font.PLAIN, 11), Theme.TEXT_DIM);
    private boolean tracking;

    FriendCard(MonitoredUser user, Actions actions) {
        this.userId  = user.userId;
        this.actions = actions;

        setLayout(new BorderLayout(14, 0));
        setBorder(BorderFactory.createEmptyBorder(14, 14, 12, 8));

        JPanel avatarWrap = new JPanel(new BorderLayout());
        avatarWrap.setOpaque(false);
        avatarWrap.add(avatar, BorderLayout.NORTH);
        add(avatarWrap, BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        nameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        badge.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(nameLabel);
        info.add(Box.createVerticalStrut(8));
        info.add(badge);
        info.add(Box.createVerticalStrut(8));
        info.add(detail);
        add(info, BorderLayout.CENTER);

        JButton menuButton = Ui.ghost("···");
        menuButton.setFont(Theme.ui(Font.BOLD, 14));
        menuButton.setToolTipText("Actions");
        menuButton.addActionListener(e -> showMenu(menuButton, 0, menuButton.getHeight()));
        JPanel menuWrap = new JPanel(new BorderLayout());
        menuWrap.setOpaque(false);
        menuWrap.add(menuButton, BorderLayout.NORTH);
        add(menuWrap, BorderLayout.EAST);

        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { setHover(true); }
            @Override public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint((Component) e.getSource(), e.getPoint(), FriendCard.this);
                if (!new Rectangle(getSize()).contains(p)) setHover(false);
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) actions.openInstances(userId);
            }
            @Override public void mousePressed(MouseEvent e)  { maybePopup(e); }
            @Override public void mouseReleased(MouseEvent e) { maybePopup(e); }
            private void maybePopup(MouseEvent e) {
                if (e.isPopupTrigger()) showMenu(e.getComponent(), e.getX(), e.getY());
            }
        });

        update(user, null);
    }

    /** Refreshes what the card shows. {@code tracker} may be null when the friend is not tracked. */
    void update(MonitoredUser user, UserInstanceTracker tracker) {
        String state = user.lastStatus != null ? user.lastStatus : "unknown";
        avatar.set(user.displayName, state);
        badge.set(Ui.statusText(state), Ui.statusColor(state));
        nameLabel.setText(user.displayName);
        setToolTipText(user.userId);

        tracking = tracker != null && tracker.tracking;
        String text = user.lastCheck != null ? "checked " + user.lastCheck.format(CLOCK) : "not checked yet";
        if (tracking) {
            InstanceRecord last = tracker.history.latest();
            text += last != null ? "  ·  last: " + shortWorld(last.worldId) : "  ·  tracking";
        }
        detail.setText(text);
    }

    private static String shortWorld(String worldId) {
        return worldId.length() > 14 ? worldId.substring(0, 13) + "…" : worldId;
    }

    private void setHover(boolean hover) {
        setFill(hover ? Theme.GLASS_PANEL_HOVER : Theme.GLASS_PANEL);
        setBorderColor(hover ? Theme.GLASS_BORDER_HOVER : Theme.GLASS_BORDER);
        avatar.setRing(hover ? Theme.SURFACE2 : Theme.SURFACE);
    }

    private void showMenu(Component invoker, int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem view = new JMenuItem("View instances");
        view.addActionListener(e -> actions.openInstances(userId));

        JCheckBoxMenuItem track = new JCheckBoxMenuItem("Track instances", tracking);
        track.addActionListener(e -> actions.setTracking(userId, track.isSelected()));

        JMenuItem copy = new JMenuItem("Copy user ID");
        copy.addActionListener(e -> actions.copyId(userId));

        JMenuItem remove = new JMenuItem("Remove");
        remove.setForeground(Theme.ERROR);
        remove.addActionListener(e -> actions.remove(userId));

        menu.add(view);
        menu.add(track);
        menu.add(copy);
        menu.addSeparator();
        menu.add(remove);
        menu.show(invoker, x, y);
    }
}
