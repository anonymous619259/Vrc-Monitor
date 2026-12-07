package vrcmonitor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.TableModelEvent;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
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
import java.util.HashMap;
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

/**
 * The main window: the watched-friends table, your own instance log, and the
 * background work (polling + live websocket) that feeds them.
 */
final class MainWindow extends JFrame {

    private static final int DEFAULT_USER_INTERVAL = 60; // seconds between friend status sweeps
    private static final int DEFAULT_USER_GAP      = 1;  // seconds between users within a sweep
    private static final int DEFAULT_SELF_INTERVAL = 20; // seconds between own-presence polls
    private static final int TRACKER_POLL_SECONDS  = 20; // fallback poll for tracked friends

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final VRChatApiClient api;
    private final Runnable onSessionExpired;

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
    private volatile int userGapSeconds = DEFAULT_USER_GAP;
    private VRChatPipeline pipeline;
    private volatile boolean pipelineConnected = false;

    // ── State ────────────────────────────────────────────────────────────────
    private final List<MonitoredUser> monitoredUsers = new CopyOnWriteArrayList<>();
    private final Map<String, UserInstanceTracker> trackers = new ConcurrentHashMap<>();
    private final InstanceHistory selfHistory = new InstanceHistory(AppPaths.SELF_INSTANCES);
    private volatile boolean selfOnline = false;
    private final AtomicInteger selfChecks = new AtomicInteger();
    private TrayIcon trayIcon;

    // ── Widgets ──────────────────────────────────────────────────────────────
    private DefaultTableModel tableModel;
    private JTable userTable;
    private JTextField userIdField;
    private JTextField displayNameField;
    private JTextArea logArea;
    private JSpinner intervalSpinner;
    private JLabel pipelineLabel;

    private JTextPane selfLogPane;
    private JSpinner selfIntervalSpinner;
    private JLabel selfStatusLabel;
    private JLabel selfChecksLabel;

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
        log("Monitoring started (every " + intervalSpinner.getValue() + "s)");
        startSelfPolling(5);
        log("Instance tracker started (every " + selfIntervalSpinner.getValue() + "s)");
        startPipeline();
    }

    // ═════════════════════════════════════════════════════════════════════════
    // UI construction
    // ═════════════════════════════════════════════════════════════════════════

    private void buildUI() {
        setTitle("vrchat-monitor");
        setSize(960, 760);
        setLocationRelativeTo(null);
        getContentPane().setBackground(Theme.BG);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(Theme.ui(Font.PLAIN, 13));
        tabs.putClientProperty("JTabbedPane.tabType", "underlined");
        tabs.addTab("monitor", buildMonitorTab());
        tabs.addTab("instances", buildSelfInstancesTab());
        add(tabs);
    }

    private JPanel buildMonitorTab() {
        JPanel main = new JPanel(new BorderLayout(12, 12));
        main.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        main.setBackground(Theme.BG);

        // Add-user form
        JPanel form = surfacePanel();
        form.setLayout(new BorderLayout(10, 0));
        form.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel inputs = new JPanel(new GridBagLayout());
        inputs.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 6, 4, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        inputs.add(dimLabel("user id"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        userIdField = textField();
        inputs.add(userIdField, gbc);
        gbc.gridx = 2; gbc.weightx = 0;
        JButton searchBtn = button("search", Theme.SURFACE2);
        searchBtn.addActionListener(e -> showUserSearch());
        inputs.add(searchBtn, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        inputs.add(dimLabel("display name"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        displayNameField = textField();
        inputs.add(displayNameField, gbc);
        gbc.gridx = 2; gbc.weightx = 0;
        JButton addBtn = button("+ add", Theme.ACCENT);
        addBtn.setForeground(Color.WHITE);
        addBtn.addActionListener(e -> addUser());
        inputs.add(addBtn, gbc);

        form.add(inputs, BorderLayout.CENTER);
        main.add(form, BorderLayout.NORTH);

        // Users table
        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setBackground(Theme.BG);

        tableModel = new DefaultTableModel(new String[]{"name", "user id", "status", "last check", "track", ""}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return c == 4 || c == 5; }
            @Override public Class<?> getColumnClass(int c) { return c == 4 ? Boolean.class : Object.class; }
        };
        userTable = new JTable(tableModel);
        userTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        userTable.setFont(Theme.mono(Font.PLAIN, 12));
        userTable.setRowHeight(30);
        userTable.setIntercellSpacing(new Dimension(0, 1));
        styleTable(userTable);
        userTable.getColumnModel().getColumn(2).setCellRenderer(new StatusCellRenderer());
        fixColumnWidth(4, 50);
        fixColumnWidth(5, 90);
        HistoryButtonCell historyButton = new HistoryButtonCell();
        userTable.getColumnModel().getColumn(5).setCellRenderer(historyButton);
        userTable.getColumnModel().getColumn(5).setCellEditor(historyButton);
        tableModel.addTableModelListener(e -> {
            if (e.getType() != TableModelEvent.UPDATE || e.getColumn() != 4) return;
            int row = e.getFirstRow();
            if (row >= 0 && row < monitoredUsers.size())
                setTracking(monitoredUsers.get(row).userId, (Boolean) tableModel.getValueAt(row, 4));
        });

        JScrollPane tableScroll = new JScrollPane(userTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        tableScroll.getViewport().setBackground(Theme.SURFACE);
        center.add(tableScroll, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        buttons.setBackground(Theme.BG);
        JButton removeBtn = button("remove", Theme.SURFACE2);
        removeBtn.setForeground(Theme.ERROR);
        removeBtn.addActionListener(e -> removeUser());
        JButton checkNowBtn = button("check now", Theme.SURFACE2);
        checkNowBtn.addActionListener(e -> manualCheck());
        buttons.add(removeBtn);
        buttons.add(checkNowBtn);
        center.add(buttons, BorderLayout.SOUTH);
        main.add(center, BorderLayout.CENTER);

        // Settings + log
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setBackground(Theme.BG);

        JPanel settings = surfacePanel();
        settings.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 6));
        settings.add(dimLabel("interval (s)"));
        intervalSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_USER_INTERVAL, 30, 3600, 30));
        intervalSpinner.setFont(Theme.ui(Font.PLAIN, 12));
        intervalSpinner.addChangeListener(e -> {
            int seconds = (Integer) intervalSpinner.getValue();
            startUserMonitoring(seconds);
            log("Check interval updated to " + seconds + "s");
        });
        settings.add(intervalSpinner);

        settings.add(Box.createHorizontalStrut(12));
        settings.add(dimLabel("gap between users (s)"));
        JSpinner gapSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_USER_GAP, 0, 30, 1));
        gapSpinner.setFont(Theme.ui(Font.PLAIN, 12));
        gapSpinner.addChangeListener(e -> {
            userGapSeconds = (Integer) gapSpinner.getValue();
            log("gap → " + userGapSeconds + "s");
        });
        settings.add(gapSpinner);

        settings.add(Box.createHorizontalStrut(12));
        JButton trayBtn = button("→ tray", Theme.SURFACE2);
        trayBtn.addActionListener(e -> { if (trayIcon != null) hideToTray(); else setState(Frame.ICONIFIED); });
        settings.add(trayBtn);

        settings.add(Box.createHorizontalStrut(12));
        pipelineLabel = new JLabel("● ws: connecting");
        pipelineLabel.setFont(Theme.mono(Font.PLAIN, 11));
        pipelineLabel.setForeground(Theme.TEXT_FAINT);
        settings.add(pipelineLabel);
        bottom.add(settings, BorderLayout.NORTH);

        JPanel logPanel = surfacePanel();
        logPanel.setLayout(new BorderLayout());
        JLabel logHeader = new JLabel("  activity log");
        logHeader.setFont(Theme.ui(Font.PLAIN, 11));
        logHeader.setForeground(Theme.TEXT_FAINT);
        logHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        logHeader.setPreferredSize(new Dimension(0, 24));
        logPanel.add(logHeader, BorderLayout.NORTH);

        logArea = new JTextArea(7, 50);
        logArea.setEditable(false);
        logArea.setFont(Theme.mono(Font.PLAIN, 11));
        logArea.setBackground(Theme.SURFACE);
        logArea.setForeground(Theme.TEXT_DIM);
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createEmptyBorder());
        logPanel.add(logScroll, BorderLayout.CENTER);
        bottom.add(logPanel, BorderLayout.CENTER);

        main.add(bottom, BorderLayout.SOUTH);
        return main;
    }

    private JPanel buildSelfInstancesTab() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        root.setBackground(Theme.BG);

        JPanel controls = surfacePanel();
        controls.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 6));

        controls.add(dimLabel("check every (s)"));
        selfIntervalSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_SELF_INTERVAL, 10, 3600, 10));
        selfIntervalSpinner.setFont(Theme.ui(Font.PLAIN, 12));
        selfIntervalSpinner.addChangeListener(e -> startSelfPolling((Integer) selfIntervalSpinner.getValue()));
        controls.add(selfIntervalSpinner);

        controls.add(Box.createHorizontalStrut(16));
        selfStatusLabel = new JLabel("● offline");
        selfStatusLabel.setFont(Theme.mono(Font.PLAIN, 11));
        selfStatusLabel.setForeground(Theme.DOT_OFFLINE);
        controls.add(selfStatusLabel);

        controls.add(Box.createHorizontalStrut(16));
        selfChecksLabel = new JLabel("checks: 0");
        selfChecksLabel.setFont(Theme.mono(Font.PLAIN, 11));
        selfChecksLabel.setForeground(Theme.TEXT_FAINT);
        controls.add(selfChecksLabel);

        controls.add(Box.createHorizontalStrut(16));
        JButton clearBtn = button("clear", Theme.SURFACE2);
        clearBtn.setForeground(Theme.ERROR);
        clearBtn.addActionListener(e -> {
            selfHistory.clear();
            refreshSelfLog();
            log("Instance log cleared");
        });
        controls.add(clearBtn);
        root.add(controls, BorderLayout.NORTH);

        selfLogPane = new JTextPane();
        selfLogPane.setEditable(false);
        selfLogPane.setContentType("text/html");
        selfLogPane.setBackground(Theme.SURFACE);
        selfLogPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        selfLogPane.addHyperlinkListener(this::openLink);
        JScrollPane scroll = new JScrollPane(selfLogPane);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        scroll.getViewport().setBackground(Theme.SURFACE);
        root.add(scroll, BorderLayout.CENTER);

        JLabel info = new JLabel("  polls /auth/user every N seconds · logs new instances while in-game · click world id to launch");
        info.setFont(Theme.mono(Font.PLAIN, 10));
        info.setForeground(Theme.TEXT_FAINT);
        info.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        root.add(info, BorderLayout.SOUTH);
        return root;
    }

    private void styleTable(JTable t) {
        t.setBackground(Theme.SURFACE);
        t.setForeground(Theme.TEXT);
        t.setGridColor(Theme.BORDER);
        t.setSelectionBackground(Theme.ACCENT_DIM);
        t.setSelectionForeground(Theme.TEXT);
        t.setShowVerticalLines(false);
        t.setShowHorizontalLines(true);
        t.getTableHeader().setFont(Theme.ui(Font.PLAIN, 11));
        t.getTableHeader().setBackground(Theme.SURFACE2);
        t.getTableHeader().setForeground(Theme.TEXT_DIM);
        t.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        t.putClientProperty("JTable.striped", true);
    }

    private void fixColumnWidth(int column, int width) {
        userTable.getColumnModel().getColumn(column).setMinWidth(width);
        userTable.getColumnModel().getColumn(column).setMaxWidth(width);
        userTable.getColumnModel().getColumn(column).setPreferredWidth(width);
    }

    private JPanel surfacePanel() {
        JPanel p = new JPanel();
        p.setBackground(Theme.SURFACE);
        p.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        return p;
    }

    private JLabel dimLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.ui(Font.PLAIN, 11));
        l.setForeground(Theme.TEXT_DIM);
        return l;
    }

    private JTextField textField() {
        JTextField f = new JTextField(20);
        f.setFont(Theme.ui(Font.PLAIN, 13));
        return f;
    }

    private JButton button(String text, Color bg) {
        JButton b = new JButton(text);
        b.setFont(Theme.ui(Font.PLAIN, 12));
        b.setBackground(bg);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void openLink(HyperlinkEvent ev) {
        if (ev.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
        try { Desktop.getDesktop().browse(URI.create(ev.getDescription().replace("&amp;", "&"))); }
        catch (Exception ex) { log("Could not open link: " + ex.getMessage()); }
    }

    private void log(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append("[" + LocalDateTime.now().format(CLOCK) + "] " + message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    /** Runs a background task; an unexpected exception is logged instead of silently cancelling the schedule. */
    private void safely(Runnable task) {
        try { task.run(); }
        catch (Throwable t) { log("Unexpected error: " + t); }
    }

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
        int interval = (Integer) intervalSpinner.getValue();
        userCheckTask = scheduler.scheduleWithFixedDelay(
            () -> safely(this::checkUsers), initialDelaySeconds, interval, TimeUnit.SECONDS);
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
                    try { Thread.sleep(userGapSeconds * 1000L); }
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
        int interval = (Integer) selfIntervalSpinner.getValue();
        selfPollTask = scheduler.scheduleWithFixedDelay(
            () -> safely(this::pollSelf), initialDelaySeconds, interval, TimeUnit.SECONDS);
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
                selfChecksLabel.setText("checks: " + checks);
                selfStatusLabel.setText(online ? "● online" : "● offline");
                selfStatusLabel.setForeground(online ? Theme.DOT_ONLINE : Theme.DOT_OFFLINE);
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

    private void setTracking(String userId, boolean enabled) {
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
        SwingUtilities.invokeLater(() -> {
            if (t.window != null && t.window.isDisplayable()) t.window.refreshLog();
        });
    }

    /** Opens (or focuses) the instance-history popout, turning tracking on if needed. */
    private void openUserWindow(String userId) {
        UserInstanceTracker t = trackerFor(userId);
        if (!t.tracking) {
            startTracking(t);
            refreshUserList(); // updates the "track" checkbox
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
                setPipelineLabel("● ws: live", Theme.DOT_ONLINE);
            }
            @Override public void onDisconnected(String reason) {
                pipelineConnected = false;
                setPipelineLabel("● ws: reconnecting", Theme.WARNING);
            }
            @Override public void onAuthFailed() {
                pipelineConnected = false;
                setPipelineLabel("● ws: unauthorized", Theme.ERROR);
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
        SwingUtilities.invokeLater(() -> {
            pipelineLabel.setText(text);
            pipelineLabel.setForeground(color);
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Users list
    // ═════════════════════════════════════════════════════════════════════════

    private void addUser() {
        String id   = userIdField.getText().trim();
        String name = displayNameField.getText().trim();
        if (id.isEmpty() || name.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter both User ID and Display Name", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (findUser(id) != null) {
            JOptionPane.showMessageDialog(this, "User already monitored", "Warning", JOptionPane.WARNING_MESSAGE);
            return;
        }
        monitoredUsers.add(new MonitoredUser(id, name));
        refreshUserList();
        saveUsers();
        log("Added " + name + " to monitoring list");
        userIdField.setText("");
        displayNameField.setText("");
    }

    private void removeUser() {
        int row = userTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a user to remove", "Warning", JOptionPane.WARNING_MESSAGE);
            return;
        }
        MonitoredUser user = findUser((String) tableModel.getValueAt(row, 1));
        if (user == null) return;

        monitoredUsers.remove(user);
        UserInstanceTracker t = trackers.remove(user.userId);
        if (t != null) {
            stopTracking(t);
            if (t.window != null) t.window.dispose();
        }
        refreshUserList();
        saveUsers();
        log("Removed " + user.displayName + " from monitoring list");
    }

    /** Rebuilds the table from {@link #monitoredUsers}, keeping the current selection. */
    private void refreshUserList() {
        SwingUtilities.invokeLater(() -> {
            int selectedRow = userTable.getSelectedRow();
            Object selectedId = selectedRow >= 0 ? tableModel.getValueAt(selectedRow, 1) : null;

            tableModel.setRowCount(0);
            for (MonitoredUser u : monitoredUsers) {
                UserInstanceTracker t = trackers.get(u.userId);
                tableModel.addRow(new Object[]{
                    u.displayName,
                    u.userId,
                    u.lastStatus != null ? u.lastStatus : "unknown",
                    u.lastCheck != null ? u.lastCheck.format(CLOCK) : "never",
                    t != null && t.tracking,
                    "instances"
                });
            }

            if (selectedId != null) {
                for (int row = 0; row < tableModel.getRowCount(); row++) {
                    if (selectedId.equals(tableModel.getValueAt(row, 1))) {
                        userTable.setRowSelectionInterval(row, row);
                        break;
                    }
                }
            }
        });
    }

    private void showUserSearch() {
        JDialog dialog = new JDialog(this, "search users", true);
        dialog.setSize(480, 520);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(Theme.BG);

        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        panel.setBackground(Theme.BG);

        JPanel top = new JPanel(new BorderLayout(10, 6));
        top.setBackground(Theme.BG);
        top.add(dimLabel("search by display name"), BorderLayout.NORTH);
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setBackground(Theme.BG);
        JTextField queryField = textField();
        JButton searchBtn = button("search", Theme.ACCENT);
        searchBtn.setForeground(Color.WHITE);
        row.add(queryField, BorderLayout.CENTER);
        row.add(searchBtn, BorderLayout.EAST);
        top.add(row, BorderLayout.CENTER);
        panel.add(top, BorderLayout.NORTH);

        DefaultListModel<String> listModel = new DefaultListModel<>();
        JList<String> list = new JList<>(listModel);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFont(Theme.mono(Font.PLAIN, 12));
        list.setBackground(Theme.SURFACE);
        list.setForeground(Theme.TEXT);
        list.setSelectionBackground(Theme.ACCENT_DIM);
        list.setSelectionForeground(Theme.TEXT);
        list.setFixedCellHeight(26);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        scroll.getViewport().setBackground(Theme.SURFACE);
        panel.add(scroll, BorderLayout.CENTER);

        // list entry text -> {userId, displayName}
        Map<String, String[]> results = new HashMap<>();

        searchBtn.addActionListener(e -> {
            String query = queryField.getText().trim();
            if (query.isEmpty()) return;
            listModel.clear();
            listModel.addElement("searching...");
            scheduler.execute(() -> {
                try {
                    JsonArray found = api.searchUsers(query);
                    SwingUtilities.invokeLater(() -> {
                        listModel.clear();
                        results.clear();
                        if (found.size() == 0) { listModel.addElement("no results"); return; }
                        for (int i = 0; i < found.size(); i++) {
                            JsonObject u = found.get(i).getAsJsonObject();
                            String id   = Json.str(u, "id");
                            String name = Json.str(u, "displayName");
                            if (id == null || name == null) continue;
                            String entry = name + "  (" + Json.str(u, "state", "unknown") + ")";
                            listModel.addElement(entry);
                            results.put(entry, new String[]{id, name});
                        }
                    });
                } catch (Exception ex) {
                    if (isAuthFailure(ex)) return;
                    SwingUtilities.invokeLater(() -> {
                        listModel.clear();
                        listModel.addElement("search failed: " + ex.getMessage());
                    });
                }
            });
        });

        JButton selectBtn = button("select", Theme.ACCENT);
        selectBtn.setForeground(Color.WHITE);
        selectBtn.addActionListener(e -> {
            String[] picked = results.get(list.getSelectedValue());
            if (picked == null) return;
            userIdField.setText(picked[0]);
            displayNameField.setText(picked[1]);
            dialog.dispose();
        });
        panel.add(selectBtn, BorderLayout.SOUTH);

        dialog.add(panel);
        queryField.addActionListener(e -> searchBtn.doClick());
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) selectBtn.doClick(); }
        });
        dialog.setVisible(true);
    }

    /** The "instances" button in each table row. One class draws it and handles the click. */
    private final class HistoryButtonCell extends AbstractCellEditor implements TableCellRenderer, TableCellEditor {
        private final JButton renderButton = makeButton();
        private final JButton editButton   = makeButton();
        private String userId;

        HistoryButtonCell() {
            editButton.addActionListener(e -> {
                String id = userId;
                fireEditingStopped();
                if (id != null) openUserWindow(id);
            });
        }

        private JButton makeButton() {
            JButton b = new JButton("instances");
            b.setFont(Theme.ui(Font.PLAIN, 11));
            b.setBackground(Theme.SURFACE2);
            b.setForeground(Theme.ACCENT);
            b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
            b.setCursor(new Cursor(Cursor.HAND_CURSOR));
            b.setOpaque(true);
            return b;
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            renderButton.setBackground(isSelected ? Theme.ACCENT_DIM : Theme.SURFACE2);
            return renderButton;
        }

        @Override public Component getTableCellEditorComponent(JTable table, Object value,
                boolean isSelected, int row, int column) {
            userId = row >= 0 && row < tableModel.getRowCount() ? (String) tableModel.getValueAt(row, 1) : null;
            editButton.setBackground(Theme.ACCENT_DIM);
            return editButton;
        }

        @Override public Object getCellEditorValue() { return "instances"; }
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
            Graphics2D g = icon.createGraphics();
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
        dispose();
    }

    private void exitApp() {
        shutdown();
        System.exit(0);
    }
}
