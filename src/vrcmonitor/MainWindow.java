package vrcmonitor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.BadLocationException;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.HashMap;

/**
 * The main window: a dashboard of friend cards and your own instance log,
 * plus the background work (polling + live websocket) that feeds them.
 */
final class MainWindow extends JFrame {

    private static final int TRACKER_POLL_SECONDS = 20; // fallback poll for tracked friends
    private static final int MAX_LOG_LINES = 1000;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final String[] FILTER_LABELS = {"All friends", "In-game", "Active", "Offline"};
    private static final String[] FILTER_STATES = {null, "online", "active", "offline"};
    private static final String[] SORT_LABELS   = {"Sort: status", "Sort: name", "Sort: last checked"};

    private final VRChatApiClient api;
    private final Runnable onSessionExpired;
    private final Settings settings = Settings.load();

    // ── Background work ──────────────────────────────────────────────────────
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4, r -> {
        Thread t = new Thread(r, "monitor-worker");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> userCheckTask;
    private ScheduledFuture<?> selfPollTask;
    private final AtomicBoolean checkingUsers = new AtomicBoolean(false);
    private final AtomicBoolean sessionExpiredHandled = new AtomicBoolean(false);
    private VRChatPipeline pipeline;
    private volatile boolean pipelineConnected = false;

    // ── State ────────────────────────────────────────────────────────────────
    private final List<MonitoredUser> monitoredUsers = new CopyOnWriteArrayList<>();
    private final Map<String, UserInstanceTracker> trackers = new ConcurrentHashMap<>();
    private final InstanceHistory selfHistory = new InstanceHistory(AppPaths.SELF_INSTANCES);
    private volatile boolean selfOnline = false;
    private final AtomicInteger selfChecks = new AtomicInteger();
    private TrayIcon trayIcon;

    // ── Widgets (Swing thread only) ──────────────────────────────────────────
    private final CardLayout viewLayout = new CardLayout();
    private final JPanel views = new JPanel(viewLayout);
    private final CardLayout friendsBodyLayout = new CardLayout();
    private final JPanel friendsBody = new JPanel(friendsBodyLayout);
    private final CardGrid grid = new CardGrid();
    private final Map<String, FriendCard> cards = new HashMap<>();

    private final Ui.Pill wsPill = new Ui.Pill(11, false);
    private StatCard statOnline;
    private StatCard statActive;
    private StatCard statOffline;
    private StatCard statSelf;
    private final JTextField searchField = new JTextField();
    private final JComboBox<String> filterBox = new JComboBox<>(FILTER_LABELS);
    private final JComboBox<String> sortBox = new JComboBox<>(SORT_LABELS);

    private final Ui.Pill selfPill = new Ui.Pill(12, true);
    private final JLabel selfChecksLabel = Ui.label("checks: 0", Theme.mono(Font.PLAIN, 11), Theme.TEXT_FAINT);
    private final JTextPane selfLogPane = new JTextPane();

    private final JTextArea logArea = new JTextArea();
    private JDialog logDialog;
    private Glass.Backdrop backdrop;

    MainWindow(VRChatApiClient api, Runnable onSessionExpired) {
        this.api = api;
        this.onSessionExpired = onSessionExpired;

        buildUI();
        loadUsers();
        int loaded = selfHistory.load();
        if (loaded > 0) log("Loaded " + loaded + " of your own instance records");
        refreshSelfLog();
        setupTray();

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (trayIcon != null) hideToTray(); else exitApp();
            }
        });

        startUserMonitoring(0);
        log("Monitoring started (every " + settings.userInterval + "s)");
        startSelfPolling(5);
        log("Instance tracker started (every " + settings.selfInterval + "s)");
        startPipeline();
    }

    // ═════════════════════════════════════════════════════════════════════════
    // UI construction
    // ═════════════════════════════════════════════════════════════════════════

    private void buildUI() {
        setTitle("vrchat-monitor");
        setSize(1040, 760);
        setMinimumSize(new Dimension(760, 520));
        setLocationRelativeTo(null);

        logArea.setEditable(false);
        logArea.setFont(Theme.mono(Font.PLAIN, 11));
        logArea.setOpaque(false);
        logArea.setForeground(Theme.TEXT_DIM);
        logArea.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        views.setOpaque(false);
        views.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        views.add(buildFriendsView(), "friends");
        views.add(buildSelfView(), "mine");

        backdrop = new Glass.Backdrop(this);
        JPanel root = backdrop;
        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(views, BorderLayout.CENTER);
        setContentPane(root);

        wsPill.set("Connecting", Theme.TEXT_DIM);
        selfPill.set(Ui.statusText("offline"), Ui.statusColor("offline"));
        refreshUserList();
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(16, 0)) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(Theme.GLASS_BAR);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(Theme.GLASS_BORDER);
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(12, 20, 12, 20));

        Ui.Segmented switcher = new Ui.Segmented(new String[]{"Friends", "My instances"},
            i -> viewLayout.show(views, i == 0 ? "friends" : "mine"));
        header.add(row(12,
            Ui.label("vrchat-monitor", Theme.mono(Font.BOLD, 16), Theme.ACCENT),
            Ui.label("v" + VRChatMonitor.version(), Theme.mono(Font.PLAIN, 11), Theme.TEXT_FAINT),
            switcher), BorderLayout.WEST);

        JButton addButton = Ui.primary("+ Add friend");
        addButton.addActionListener(e -> showAddFriend());
        JButton menuButton = Ui.ghost("···");
        menuButton.setFont(Theme.ui(Font.BOLD, 16));
        menuButton.setToolTipText("Menu");
        menuButton.addActionListener(e -> showMainMenu(menuButton));
        header.add(row(10, wsPill, addButton, menuButton), BorderLayout.EAST);
        return header;
    }

    private JPanel buildFriendsView() {
        JPanel view = new JPanel(new BorderLayout(0, 14));
        view.setOpaque(false);

        statOnline  = new StatCard("IN-GAME", Theme.DOT_ONLINE, () -> toggleFilter(1));
        statActive  = new StatCard("ACTIVE", Theme.DOT_ACTIVE, () -> toggleFilter(2));
        statOffline = new StatCard("OFFLINE", Theme.TEXT_DIM, () -> toggleFilter(3));
        statSelf    = new StatCard("YOU", Theme.ACCENT, null);
        statSelf.setValue("Offline");
        JPanel stats = new JPanel(new GridLayout(1, 4, 12, 0));
        stats.setOpaque(false);
        stats.add(statOnline);
        stats.add(statActive);
        stats.add(statOffline);
        stats.add(statSelf);

        Ui.placeholder(searchField, "Search friends");
        searchField.setFont(Theme.ui(Font.PLAIN, 13));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { refreshUserList(); }
            @Override public void removeUpdate(DocumentEvent e)  { refreshUserList(); }
            @Override public void changedUpdate(DocumentEvent e) { refreshUserList(); }
        });
        filterBox.addActionListener(e -> refreshUserList());
        sortBox.addActionListener(e -> refreshUserList());
        searchField.setOpaque(false);
        filterBox.setOpaque(false);
        sortBox.setOpaque(false);
        JPanel toolbar = new JPanel(new BorderLayout(10, 0));
        toolbar.setOpaque(false);
        toolbar.add(searchField, BorderLayout.CENTER);
        toolbar.add(row(10, filterBox, sortBox), BorderLayout.EAST);

        JPanel north = new JPanel(new BorderLayout(0, 12));
        north.setOpaque(false);
        north.add(stats, BorderLayout.NORTH);
        north.add(toolbar, BorderLayout.CENTER);
        view.add(north, BorderLayout.NORTH);

        JScrollPane gridScroll = new JScrollPane(grid);
        gridScroll.setBorder(BorderFactory.createEmptyBorder());
        gridScroll.setOpaque(false);
        gridScroll.getViewport().setOpaque(false);
        gridScroll.getVerticalScrollBar().setUnitIncrement(24);
        gridScroll.getVerticalScrollBar().setOpaque(false);

        JButton addButton = Ui.primary("+ Add friend");
        addButton.addActionListener(e -> showAddFriend());
        friendsBody.setOpaque(false);
        friendsBody.add(gridScroll, "grid");
        friendsBody.add(centerMessage("No friends yet", "Add someone to start watching their status.", addButton), "empty");
        friendsBody.add(centerMessage("No matches", "Nobody fits the current search or filter.", null), "nomatch");
        view.add(friendsBody, BorderLayout.CENTER);
        return view;
    }

    private JPanel buildSelfView() {
        JPanel view = new JPanel(new BorderLayout(0, 12));
        view.setOpaque(false);

        Ui.RoundedPanel bar = new Ui.RoundedPanel();
        bar.setLayout(new BorderLayout());
        bar.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 10));
        bar.add(row(12, Ui.label("Your status", Theme.ui(Font.PLAIN, 12), Theme.TEXT_DIM), selfPill, selfChecksLabel),
            BorderLayout.WEST);
        JButton clear = Ui.ghost("Clear log");
        clear.setForeground(Theme.ERROR);
        clear.addActionListener(e -> {
            selfHistory.clear();
            refreshSelfLog();
            log("Instance log cleared");
        });
        bar.add(clear, BorderLayout.EAST);
        view.add(bar, BorderLayout.NORTH);

        selfLogPane.setEditable(false);
        selfLogPane.setContentType("text/html");
        selfLogPane.setOpaque(false);
        selfLogPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        selfLogPane.addHyperlinkListener(this::openLink);
        JScrollPane scroll = new JScrollPane(selfLogPane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setOpaque(false);
        Ui.RoundedPanel logCard = new Ui.RoundedPanel(12);
        logCard.setLayout(new BorderLayout());
        logCard.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        logCard.add(scroll, BorderLayout.CENTER);
        view.add(logCard, BorderLayout.CENTER);

        view.add(Ui.label("Logs every new instance you join while in-game · click a world id to launch it",
            Theme.mono(Font.PLAIN, 10), Theme.TEXT_FAINT), BorderLayout.SOUTH);
        return view;
    }

    private JPanel centerMessage(String title, String sub, JButton action) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        JLabel t = Ui.label(title, Theme.ui(Font.BOLD, 18), Theme.TEXT);
        JLabel s = Ui.label(sub, Theme.ui(Font.PLAIN, 13), Theme.TEXT_DIM);
        t.setAlignmentX(Component.CENTER_ALIGNMENT);
        s.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(Box.createVerticalGlue());
        p.add(t);
        p.add(Box.createVerticalStrut(6));
        p.add(s);
        if (action != null) {
            action.setAlignmentX(Component.CENTER_ALIGNMENT);
            p.add(Box.createVerticalStrut(16));
            p.add(action);
        }
        p.add(Box.createVerticalGlue());
        return p;
    }

    /** Lays components out left to right, vertically centred, with a fixed gap. */
    private static JPanel row(int gap, JComponent... items) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        for (int i = 0; i < items.length; i++) {
            if (i > 0) p.add(Box.createHorizontalStrut(gap));
            items[i].setAlignmentY(Component.CENTER_ALIGNMENT);
            p.add(items[i]);
        }
        return p;
    }

    // ── Menus and dialogs ────────────────────────────────────────────────────

    private void showMainMenu(Component invoker) {
        JPopupMenu menu = new JPopupMenu();
        addItem(menu, "Check friends now", this::manualCheck);
        addItem(menu, "Settings…", this::showSettings);
        addItem(menu, "Activity log", this::showActivityLog);
        menu.addSeparator();
        addItem(menu, "Hide to tray", () -> { if (trayIcon != null) hideToTray(); else setState(Frame.ICONIFIED); });
        addItem(menu, "Exit", this::exitApp);
        menu.show(invoker, invoker.getWidth() - menu.getPreferredSize().width, invoker.getHeight());
    }

    private static void addItem(JPopupMenu menu, String text, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private void showSettings() {
        new SettingsDialog(this, settings, () -> {
            startUserMonitoring(2);
            startSelfPolling(2);
            log("Settings saved");
        }).setVisible(true);
    }

    private void showAddFriend() {
        new AddFriendDialog(this, api, scheduler, this::isAuthFailure, this::addFriend).setVisible(true);
    }

    private void showActivityLog() {
        if (logDialog == null) {
            logDialog = new JDialog(this, "Activity log", false);
            logDialog.setSize(680, 440);
            logDialog.setLocationRelativeTo(this);

            JScrollPane scroll = new JScrollPane(logArea);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setOpaque(false);
            Ui.RoundedPanel logCard = new Ui.RoundedPanel(12);
            logCard.setLayout(new BorderLayout());
            logCard.add(scroll, BorderLayout.CENTER);
            JButton clear = Ui.ghost("Clear");
            clear.addActionListener(e -> logArea.setText(""));
            JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            bar.setOpaque(false);
            bar.add(clear);

            JPanel panel = new Glass.Backdrop(logDialog, new BorderLayout(0, 8));
            panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            panel.add(logCard, BorderLayout.CENTER);
            panel.add(bar, BorderLayout.SOUTH);
            logDialog.setContentPane(panel);
        }
        logDialog.setVisible(true);
        logDialog.toFront();
    }

    private void openLink(HyperlinkEvent ev) {
        if (ev.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
        try { Desktop.getDesktop().browse(URI.create(ev.getDescription().replace("&amp;", "&"))); }
        catch (Exception ex) { log("Could not open link: " + ex.getMessage()); }
    }

    private void log(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append("[" + LocalDateTime.now().format(CLOCK) + "] " + message + "\n");
            if (logArea.getLineCount() > MAX_LOG_LINES) {
                try { logArea.replaceRange("", 0, logArea.getLineEndOffset(200)); }
                catch (BadLocationException ignored) { /* keep the log as is */ }
            }
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    /** Runs a background task; an unexpected exception is logged instead of silently cancelling the schedule. */
    private void safely(Runnable task) {
        try { task.run(); }
        catch (Throwable t) { log("Unexpected error: " + t); }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Friend list: filtering, sorting, cards
    // ═════════════════════════════════════════════════════════════════════════

    /** An immutable copy of what the list needs, so sorting is not disturbed by background updates. */
    private static final class Row {
        final MonitoredUser user;
        final String state;
        final LocalDateTime checked;
        final String lowerName;

        Row(MonitoredUser user) {
            this.user = user;
            this.state = user.lastStatus != null ? user.lastStatus : "unknown";
            this.checked = user.lastCheck;
            this.lowerName = user.displayName.toLowerCase();
        }

        int rank() {
            switch (state) {
                case "online":  return 0;
                case "active":  return 1;
                case "offline": return 2;
                default:        return 3;
            }
        }
    }

    private void toggleFilter(int index) {
        filterBox.setSelectedIndex(filterBox.getSelectedIndex() == index ? 0 : index);
    }

    private Comparator<Row> comparator() {
        Comparator<Row> byName = Comparator.comparing((Row r) -> r.lowerName);
        switch (sortBox.getSelectedIndex()) {
            case 1:  return byName;
            case 2:  return Comparator.comparing((Row r) -> r.checked, Comparator.nullsLast(Comparator.reverseOrder()))
                                      .thenComparing(byName);
            default: return Comparator.comparingInt(Row::rank).thenComparing(byName);
        }
    }

    /** Rebuilds the card grid and stat tiles from {@link #monitoredUsers}. Safe to call from any thread. */
    private void refreshUserList() {
        SwingUtilities.invokeLater(() -> {
            List<Row> all = new ArrayList<>();
            for (MonitoredUser u : monitoredUsers) all.add(new Row(u));

            // Keep one card per friend and refresh what each shows
            cards.keySet().removeIf(id -> findUser(id) == null);
            for (Row r : all) {
                FriendCard card = cards.computeIfAbsent(r.user.userId, id -> new FriendCard(r.user, cardActions));
                card.update(r.user, trackers.get(r.user.userId));
            }

            // Stat tiles count everyone, regardless of the filter
            int online = 0, active = 0, offline = 0;
            for (Row r : all) {
                if (r.state.equals("online")) online++;
                else if (r.state.equals("active")) active++;
                else if (r.state.equals("offline")) offline++;
            }
            statOnline.setValue(String.valueOf(online));
            statActive.setValue(String.valueOf(active));
            statOffline.setValue(String.valueOf(offline));
            statOnline.setSubtitle("of " + all.size() + " friends");
            int filter = filterBox.getSelectedIndex();
            statOnline.setActive(filter == 1);
            statActive.setActive(filter == 2);
            statOffline.setActive(filter == 3);

            // Apply search + filter + sort
            String query = searchField.getText().trim().toLowerCase();
            List<Row> visible = new ArrayList<>();
            for (Row r : all) {
                if (!query.isEmpty() && !r.lowerName.contains(query)) continue;
                if (FILTER_STATES[filter] != null && !FILTER_STATES[filter].equals(r.state)) continue;
                visible.add(r);
            }
            visible.sort(comparator());

            grid.removeAll();
            for (Row r : visible) grid.add(cards.get(r.user.userId));
            grid.revalidate();
            grid.repaint();

            friendsBodyLayout.show(friendsBody, all.isEmpty() ? "empty" : visible.isEmpty() ? "nomatch" : "grid");
        });
    }

    private final FriendCard.Actions cardActions = new FriendCard.Actions() {
        @Override public void openInstances(String userId) { openUserWindow(userId); }
        @Override public void setTracking(String userId, boolean enabled) { setTrackingEnabled(userId, enabled); }
        @Override public void copyId(String userId) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(userId), null);
            log("Copied user ID " + userId);
        }
        @Override public void remove(String userId) { confirmRemove(userId); }
    };

    // ═════════════════════════════════════════════════════════════════════════
    // Session expiry
    // ═════════════════════════════════════════════════════════════════════════

    /** If the exception is a 401, ends the session (once) and returns true. */
    private boolean isAuthFailure(Exception e) {
        if (e instanceof ApiException && ((ApiException) e).isAuthError()) {
            handleSessionExpired();
            return true;
        }
        return false;
    }

    private void handleSessionExpired() {
        if (!sessionExpiredHandled.compareAndSet(false, true)) return;
        SwingUtilities.invokeLater(() -> {
            shutdown();
            JOptionPane.showMessageDialog(null, "Your VRChat session has expired. Please sign in again.",
                "Session expired", JOptionPane.WARNING_MESSAGE);
            onSessionExpired.run();
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Friend status monitoring
    // ═════════════════════════════════════════════════════════════════════════

    private MonitoredUser findUser(String userId) {
        for (MonitoredUser u : monitoredUsers) if (u.userId.equals(userId)) return u;
        return null;
    }

    private void startUserMonitoring(int initialDelaySeconds) {
        if (userCheckTask != null) userCheckTask.cancel(false);
        userCheckTask = scheduler.scheduleWithFixedDelay(
            () -> safely(this::checkUsers), initialDelaySeconds, settings.userInterval, TimeUnit.SECONDS);
    }

    private void manualCheck() {
        log("Manual check triggered...");
        scheduler.execute(() -> safely(this::checkUsers));
    }

    /** Asks the API for every watched friend's state, one after another. */
    private void checkUsers() {
        if (!checkingUsers.compareAndSet(false, true)) return; // a sweep is already running
        try {
            List<MonitoredUser> users = new ArrayList<>(monitoredUsers);
            for (int i = 0; i < users.size(); i++) {
                MonitoredUser user = users.get(i);
                try {
                    JsonObject profile = api.getUser(user.userId);
                    String state = Json.str(profile, "state", "");
                    applyStatus(user, state.isEmpty() ? "unknown" : state);
                } catch (Exception e) {
                    if (isAuthFailure(e)) return;
                    log("Error checking " + user.displayName + ": " + e.getMessage());
                }
                if (i < users.size() - 1) {
                    try { Thread.sleep(settings.userGap * 1000L); }
                    catch (InterruptedException ex) { Thread.currentThread().interrupt(); return; }
                }
            }
        } finally {
            checkingUsers.set(false);
        }
    }

    /**
     * The single place a friend's status changes, whether it came from polling or
     * the websocket. Detects transitions, notifies, and keeps trackers in sync.
     */
    private void applyStatus(MonitoredUser user, String newState) {
        String previous = user.lastStatus;
        user.lastStatus = newState;
        user.lastCheck  = LocalDateTime.now();

        if (previous != null && !previous.equals(newState)) announceTransition(user, previous, newState);

        UserInstanceTracker tracker = trackers.get(user.userId);
        if (tracker != null) {
            boolean online = "online".equals(newState);
            if (tracker.online != online) {
                tracker.online = online;
                SwingUtilities.invokeLater(() -> {
                    if (tracker.window != null && tracker.window.isDisplayable()) tracker.window.updateStatus(online);
                });
            }
        }
        refreshUserList();
    }

    private void announceTransition(MonitoredUser user, String from, String to) {
        String name = user.displayName;
        if (from.equals("offline") && to.equals("active")) {
            notifyUser(name + " is Active", name + " is now active on VRChat (website/app).");
            log(name + " is now active (not yet in-game).");
        } else if (from.equals("offline") && to.equals("online")) {
            notifyUser(name + " is In-Game!", name + " just launched VRChat and is in-game.");
            log(name + " came online in-game!");
        } else if (from.equals("active") && to.equals("online")) {
            notifyUser(name + " Entered VRChat!", name + " went from active \u2192 in-game.");
            log(name + " moved from active to in-game.");
        } else {
            log(name + ": " + from + " \u2192 " + to);
        }
    }

    private void notifyUser(String title, String message) {
        if (!settings.notifications) return;
        scheduler.execute(() -> {
            try {
                Notifier.send(title, message);
            } catch (Exception e) {
                TrayIcon tray = trayIcon;
                if (tray != null) tray.displayMessage(title, message, TrayIcon.MessageType.INFO);
            }
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Own instance tracking
    // ═════════════════════════════════════════════════════════════════════════

    private void startSelfPolling(int initialDelaySeconds) {
        if (selfPollTask != null) selfPollTask.cancel(false);
        selfPollTask = scheduler.scheduleWithFixedDelay(
            () -> safely(this::pollSelf), initialDelaySeconds, settings.selfInterval, TimeUnit.SECONDS);
    }

    /**
     * One request to /auth/user tells us both whether we are in-game and where.
     * ("presence.world" is the reliable in-game signal; "state" only reflects the website.)
     */
    private void pollSelf() {
        try {
            JsonObject me = api.getSelf();
            int checks = selfChecks.incrementAndGet();

            JsonObject presence = Json.obj(me, "presence");
            String world    = Json.str(presence, "world", "");
            String instance = Json.str(presence, "instance", "");
            boolean online  = world.startsWith("wrld_");

            SwingUtilities.invokeLater(() -> {
                String state = online ? "online" : "offline";
                selfChecksLabel.setText("checks: " + checks);
                selfPill.set(Ui.statusText(state), Ui.statusColor(state));
                statSelf.setValue(Ui.statusText(state));
                statSelf.setSubtitle("checked " + LocalDateTime.now().format(CLOCK));
            });
            if (online != selfOnline) {
                selfOnline = online;
                log("instance tracker: " + (online ? "online" : "offline"));
            }

            if (online && !instance.isEmpty() && selfHistory.add(new InstanceRecord(world, instance, false))) {
                log("New instance logged: " + world + " / " + instance);
                refreshSelfLog();
            }
        } catch (Exception e) {
            if (isAuthFailure(e)) return;
            log("Instance tracker error: " + e.getMessage());
        }
    }

    private void refreshSelfLog() {
        SwingUtilities.invokeLater(() -> {
            selfLogPane.setText(InstanceLogHtml.render(selfHistory.snapshot(),
                "No instances logged yet. Go online in VRChat and the tracker will record your visits."));
            selfLogPane.setCaretPosition(0);
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Per-friend instance tracking
    // ═════════════════════════════════════════════════════════════════════════

    private UserInstanceTracker trackerFor(String userId) {
        return trackers.computeIfAbsent(userId, id -> {
            MonitoredUser user = findUser(id);
            UserInstanceTracker t = new UserInstanceTracker(id, user != null ? user.displayName : id);
            t.history.load();
            t.online = user != null && "online".equals(user.lastStatus);
            return t;
        });
    }

    private void setTrackingEnabled(String userId, boolean enabled) {
        if (enabled) {
            UserInstanceTracker t = trackerFor(userId);
            startTracking(t);
            log("Instance tracking enabled for " + t.displayName);
        } else {
            UserInstanceTracker t = trackers.get(userId);
            if (t == null) return;
            stopTracking(t);
            log("Instance tracking disabled for " + t.displayName);
        }
        refreshUserList();
    }

    private void startTracking(UserInstanceTracker t) {
        synchronized (t) {
            t.tracking = true;
            if (t.pollTask == null || t.pollTask.isDone())
                t.pollTask = scheduler.scheduleWithFixedDelay(
                    () -> safely(() -> pollTrackedUser(t)), 5, TRACKER_POLL_SECONDS, TimeUnit.SECONDS);
        }
    }

    private void stopTracking(UserInstanceTracker t) {
        synchronized (t) {
            t.tracking = false;
            if (t.pollTask != null) t.pollTask.cancel(false);
            t.pollTask = null;
        }
    }

    /** Fallback for when the websocket missed something: asks the API where the friend is. */
    private void pollTrackedUser(UserInstanceTracker t) {
        if (!t.tracking || !t.online) return;
        try {
            JsonObject profile = api.getUser(t.userId);
            recordLocation(t.userId, Json.str(profile, "location", ""), false);
        } catch (Exception e) {
            if (isAuthFailure(e)) return;
            log("Instance poll error (" + t.displayName + "): " + e.getMessage());
        }
    }

    /**
     * Records a friend's location if it is new. Location looks like
     * {@code wrld_xxx:12345~region(eu)}; everything after the colon is the instance id
     * (the region matters for the launch link, so it is kept).
     */
    private void recordLocation(String userId, String location, boolean viaWebSocket) {
        UserInstanceTracker t = trackers.get(userId);
        if (t == null || !t.tracking || location == null || !location.startsWith("wrld_")) return;

        int colon = location.indexOf(':');
        String world    = colon > 0 ? location.substring(0, colon) : location;
        String instance = colon > 0 && colon < location.length() - 1 ? location.substring(colon + 1) : "unknown";

        if (!t.history.add(new InstanceRecord(world, instance, viaWebSocket))) return;
        t.online = true;
        log((viaWebSocket ? "[ws] " : "[poll] ") + "new instance for " + t.displayName + ": " + world + " / " + instance);
        refreshUserList();
        SwingUtilities.invokeLater(() -> {
            if (t.window != null && t.window.isDisplayable()) t.window.refreshLog();
        });
    }

    /** Opens (or focuses) the instance-history popout, turning tracking on if needed. */
    private void openUserWindow(String userId) {
        UserInstanceTracker t = trackerFor(userId);
        if (!t.tracking) {
            startTracking(t);
            refreshUserList();
            log("Instance tracking auto-enabled for " + t.displayName);
        }
        if (t.window != null && t.window.isDisplayable()) {
            t.window.toFront();
            t.window.requestFocus();
        } else {
            t.window = new UserInstanceWindow(t, this);
            t.window.setVisible(true);
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Websocket
    // ═════════════════════════════════════════════════════════════════════════

    private void startPipeline() {
        pipeline = new VRChatPipeline(api, new VRChatPipeline.Listener() {
            @Override public void onConnected() {
                pipelineConnected = true;
                setPipelineLabel("Live feed", Theme.DOT_ONLINE);
            }
            @Override public void onDisconnected(String reason) {
                pipelineConnected = false;
                setPipelineLabel("Reconnecting", Theme.WARNING);
            }
            @Override public void onAuthFailed() {
                pipelineConnected = false;
                setPipelineLabel("Unauthorized", Theme.ERROR);
                handleSessionExpired();
            }
            @Override public void onFriendLocation(String userId, String location) {
                if (findUser(userId) == null) return;
                log("[ws] friend-location: " + userId + " → " + location);
                recordLocation(userId, location, true);
            }
            @Override public void onFriendOnline(String userId, String location) {
                MonitoredUser user = findUser(userId);
                if (user == null) return;
                log("[ws] friend-online: " + user.displayName);
                applyStatus(user, "online");
                if (!location.isEmpty()) recordLocation(userId, location, true);
            }
            @Override public void onFriendActive(String userId) {
                MonitoredUser user = findUser(userId);
                if (user == null) return;
                log("[ws] friend-active: " + user.displayName);
                applyStatus(user, "active");
            }
            @Override public void onFriendOffline(String userId) {
                MonitoredUser user = findUser(userId);
                if (user == null) return;
                log("[ws] friend-offline: " + user.displayName);
                applyStatus(user, "offline");
            }
            @Override public void onLog(String message) { log(message); }
        });
        pipeline.connect();
    }

    private void setPipelineLabel(String text, Color color) {
        SwingUtilities.invokeLater(() -> wsPill.set(text, color));
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Users list changes
    // ═════════════════════════════════════════════════════════════════════════

    /** Adds a friend. Returns an error message for the dialog to show, or null on success. */
    private String addFriend(String id, String name) {
        if (id.isEmpty() || name.isEmpty()) return "Enter both a user ID and a display name.";
        if (findUser(id) != null) return "That friend is already in your list.";
        monitoredUsers.add(new MonitoredUser(id, name));
        refreshUserList();
        saveUsers();
        log("Added " + name + " to monitoring list");
        scheduler.execute(() -> safely(this::checkUsers)); // show their status right away
        return null;
    }

    private void confirmRemove(String userId) {
        MonitoredUser user = findUser(userId);
        if (user == null) return;
        int answer = JOptionPane.showConfirmDialog(this, "Remove " + user.displayName + " from your list?",
            "Remove friend", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        monitoredUsers.remove(user);
        UserInstanceTracker t = trackers.remove(userId);
        if (t != null) {
            stopTracking(t);
            if (t.window != null) t.window.dispose();
        }
        refreshUserList();
        saveUsers();
        log("Removed " + user.displayName + " from monitoring list");
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Persistence
    // ═════════════════════════════════════════════════════════════════════════

    private void saveUsers() {
        try {
            JsonArray arr = new JsonArray();
            for (MonitoredUser u : monitoredUsers) {
                JsonObject o = new JsonObject();
                o.addProperty("user_id", u.userId);
                o.addProperty("display_name", u.displayName);
                arr.add(o);
            }
            AppPaths.write(AppPaths.USERS, Json.PRETTY.toJson(arr));
        } catch (Exception e) {
            log("Failed to save users: " + e.getMessage());
        }
    }

    private void loadUsers() {
        try {
            if (!Files.exists(AppPaths.USERS)) return;
            JsonArray arr = Json.GSON.fromJson(Files.readString(AppPaths.USERS), JsonArray.class);
            if (arr == null) return;
            for (int i = 0; i < arr.size(); i++) {
                JsonObject o = arr.get(i).getAsJsonObject();
                monitoredUsers.add(new MonitoredUser(o.get("user_id").getAsString(), o.get("display_name").getAsString()));
            }
            refreshUserList();
            log("Loaded " + monitoredUsers.size() + " users from file");
        } catch (Exception e) {
            log("Failed to load users: " + e.getMessage());
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // System tray and shutdown
    // ═════════════════════════════════════════════════════════════════════════

    private void setupTray() {
        if (!SystemTray.isSupported()) { log("system tray not supported"); return; }
        try {
            int size = 16;
            BufferedImage icon = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = icon.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.ACCENT);
            g.fillOval(2, 2, size - 4, size - 4);
            g.dispose();

            PopupMenu menu = new PopupMenu();
            MenuItem show = new MenuItem("show window");
            show.addActionListener(e -> showFromTray());
            menu.add(show);
            MenuItem exit = new MenuItem("exit");
            exit.addActionListener(e -> exitApp());
            menu.add(exit);

            trayIcon = new TrayIcon(icon, "vrchat-monitor", menu);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> showFromTray());
            trayIcon.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) showFromTray();
                }
            });
            SystemTray.getSystemTray().add(trayIcon);
            log("system tray icon ready");
        } catch (Exception e) {
            trayIcon = null;
            log("failed to set up system tray: " + e.getMessage());
        }
    }

    private void showFromTray() {
        if (!isVisible() && backdrop != null) backdrop.refresh(); // window is hidden, so the snapshot is clean
        setVisible(true);
        setState(Frame.NORMAL);
        toFront();
    }

    private void hideToTray() {
        setVisible(false);
        log("minimized to tray");
    }

    /** Stops background work, removes the tray icon and closes our windows. */
    private void shutdown() {
        scheduler.shutdownNow();
        if (pipeline != null) pipeline.disconnect();
        if (trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
        for (UserInstanceTracker t : trackers.values())
            if (t.window != null) t.window.dispose();
        if (logDialog != null) logDialog.dispose();
        dispose();
    }

    private void exitApp() {
        shutdown();
        System.exit(0);
    }
}
