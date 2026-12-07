package vrcmonitor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.event.HyperlinkEvent;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Font;
import java.net.URI;

/** Popout window listing every instance one friend was seen in. Create and use on the Swing thread. */
final class UserInstanceWindow extends JFrame {
    private final UserInstanceTracker tracker;
    private final JTextPane logPane = new JTextPane();
    private final JLabel statusLabel = new JLabel();
    private final JLabel countLabel = new JLabel();

    UserInstanceWindow(UserInstanceTracker tracker, JFrame parent) {
        this.tracker = tracker;

        setTitle("instances  ·  " + tracker.displayName);
        setSize(700, 520);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setLocationRelativeTo(parent);

        JPanel root = new Glass.Backdrop(this, new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

        Ui.RoundedPanel controls = new Ui.RoundedPanel(12);
        controls.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 0));
        controls.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));

        JLabel name = new JLabel(tracker.displayName);
        name.setFont(Theme.ui(Font.BOLD, 13));
        name.setForeground(Theme.ACCENT);
        controls.add(name);
        controls.add(Box.createHorizontalStrut(16));

        statusLabel.setFont(Theme.mono(Font.PLAIN, 11));
        controls.add(statusLabel);
        controls.add(Box.createHorizontalStrut(16));

        countLabel.setFont(Theme.mono(Font.PLAIN, 11));
        countLabel.setForeground(Theme.TEXT_FAINT);
        controls.add(countLabel);
        controls.add(Box.createHorizontalStrut(16));

        JButton clear = Ui.ghost("clear");
        clear.setFont(Theme.ui(Font.PLAIN, 11));
        clear.setForeground(Theme.ERROR);
        clear.addActionListener(e -> { tracker.history.clear(); refreshLog(); });
        controls.add(clear);
        root.add(controls, BorderLayout.NORTH);

        logPane.setEditable(false);
        logPane.setContentType("text/html");
        logPane.setOpaque(false);
        logPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        logPane.addHyperlinkListener(ev -> {
            if (ev.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
            try { Desktop.getDesktop().browse(URI.create(ev.getDescription().replace("&amp;", "&"))); }
            catch (Exception ignored) { /* no browser available */ }
        });
        JScrollPane scroll = new JScrollPane(logPane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setOpaque(false);
        Ui.RoundedPanel logCard = new Ui.RoundedPanel(12);
        logCard.setLayout(new BorderLayout());
        logCard.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        logCard.add(scroll, BorderLayout.CENTER);
        root.add(logCard, BorderLayout.CENTER);

        JLabel info = new JLabel("  live via websocket, with a /users/" + tracker.userId
            + " poll every 20s as backup · click a world id to launch");
        info.setFont(Theme.mono(Font.PLAIN, 10));
        info.setForeground(Theme.TEXT_FAINT);
        info.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        root.add(info, BorderLayout.SOUTH);

        setContentPane(root);
        updateStatus(tracker.online);
        refreshLog();
    }

    void updateStatus(boolean online) {
        statusLabel.setText(online ? "● online" : "● offline");
        statusLabel.setForeground(online ? Theme.DOT_ONLINE : Theme.DOT_OFFLINE);
    }

    void refreshLog() {
        countLabel.setText("logged: " + tracker.history.size());
        logPane.setText(InstanceLogHtml.render(tracker.history.snapshot(),
            "No instances logged yet. They are recorded while " + tracker.displayName + " is online in VRChat."));
        logPane.setCaretPosition(0);
    }
}
