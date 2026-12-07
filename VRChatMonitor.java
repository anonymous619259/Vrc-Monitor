import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import com.google.gson.*;
import okhttp3.*;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatClientProperties;

public class VRChatMonitor {

    // Palette — muted dark, one warm accent, nothing screaming "generated"
    static class Theme {
        static final Color BG          = new Color(18, 18, 20);
        static final Color SURFACE     = new Color(26, 26, 30);
        static final Color SURFACE2    = new Color(34, 34, 40);
        static final Color BORDER      = new Color(48, 48, 56);
        static final Color ACCENT      = new Color(124, 93, 250);   // soft violet
        static final Color ACCENT_DIM  = new Color(90, 65, 190);
        static final Color SUCCESS     = new Color(74, 197, 120);
        static final Color WARNING     = new Color(230, 168, 60);
        static final Color ERROR       = new Color(220, 80, 80);
        static final Color TEXT        = new Color(215, 215, 220);
        static final Color TEXT_DIM    = new Color(120, 120, 130);
        static final Color TEXT_FAINT  = new Color(70, 70, 80);

        // Status dot colors
        static final Color DOT_ONLINE  = new Color(74, 197, 120);
        static final Color DOT_ACTIVE  = new Color(230, 168, 60);
        static final Color DOT_OFFLINE = new Color(80, 80, 90);
    }

    // Prefer JetBrains Mono → Cascadia Code → Consolas → monospaced fallback
    public static Font createFont(int style, int size) {
        for (String name : new String[]{"JetBrains Mono", "Cascadia Code", "Cascadia Mono", "Consolas", Font.MONOSPACED}) {
            Font f = new Font(name, style, size);
            if (!f.getFamily().equals(Font.MONOSPACED) || name.equals(Font.MONOSPACED)) return f;
        }
        return new Font(Font.MONOSPACED, style, size);
    }

    public static Font uiFont(int style, int size) {
        // For UI labels — use a clean sans if available, fall through to monospaced
        for (String name : new String[]{"Segoe UI", "Inter", "SF Pro Text", "Helvetica Neue", Font.SANS_SERIF}) {
            Font f = new Font(name, style, size);
            if (!f.getFamily().equals(Font.SANS_SERIF) || name.equals(Font.SANS_SERIF)) return f;
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    public static void main(String[] args) {
        // FlatLaf dark base, then we override key tokens to match our palette
        FlatDarkLaf.setup();
        applyThemeTokens();

        SwingUtilities.invokeLater(() -> {
            new LoginWindow((apiClient, authCookie) ->
                SwingUtilities.invokeLater(() -> new MainWindow(apiClient, authCookie).setVisible(true))
            ).setVisible(true);
        });
    }

    private static void applyThemeTokens() {
        // Override FlatLaf base colors with our palette
        UIManager.put("@background",            Theme.BG);
        UIManager.put("@foreground",            Theme.TEXT);
        UIManager.put("@disabledForeground",    Theme.TEXT_DIM);

        UIManager.put("Panel.background",       Theme.BG);
        UIManager.put("TabbedPane.background",  Theme.BG);
        UIManager.put("TabbedPane.selectedBackground", Theme.SURFACE);
        UIManager.put("TabbedPane.underlineColor",     Theme.ACCENT);
        UIManager.put("TabbedPane.focusColor",         Theme.SURFACE2);

        UIManager.put("TextField.background",   Theme.SURFACE2);
        UIManager.put("TextField.foreground",   Theme.TEXT);
        UIManager.put("TextField.border",       BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(Theme.BORDER, 1, true),
            BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        UIManager.put("PasswordField.background", Theme.SURFACE2);

        UIManager.put("TextArea.background",    Theme.SURFACE2);
        UIManager.put("TextArea.foreground",    Theme.TEXT);

        UIManager.put("Table.background",       Theme.SURFACE);
        UIManager.put("Table.alternateRowColor",Theme.SURFACE2);
        UIManager.put("Table.foreground",       Theme.TEXT);
        UIManager.put("Table.gridColor",        Theme.BORDER);
        UIManager.put("Table.selectionBackground", Theme.ACCENT_DIM);
        UIManager.put("Table.selectionForeground", Theme.TEXT);
        UIManager.put("TableHeader.background", Theme.SURFACE2);
        UIManager.put("TableHeader.foreground", Theme.TEXT_DIM);
        UIManager.put("TableHeader.separatorColor", Theme.BORDER);

        UIManager.put("List.background",        Theme.SURFACE);
        UIManager.put("List.foreground",        Theme.TEXT);
        UIManager.put("List.selectionBackground", Theme.ACCENT_DIM);
        UIManager.put("List.selectionForeground", Theme.TEXT);

        UIManager.put("ScrollBar.width",        8);
        UIManager.put("ScrollBar.thumbArc",     999);
        UIManager.put("ScrollBar.thumb",        Theme.BORDER);
        UIManager.put("ScrollBar.track",        Theme.SURFACE);
        UIManager.put("ScrollPane.background",  Theme.SURFACE);

        UIManager.put("Button.arc",             6);
        UIManager.put("Component.arc",          6);
        UIManager.put("Button.background",      Theme.SURFACE2);
        UIManager.put("Button.foreground",      Theme.TEXT);
        UIManager.put("Button.focusedBorderColor", Theme.ACCENT);
        UIManager.put("Button.default.background", Theme.ACCENT);
        UIManager.put("Button.default.foreground", Color.WHITE);

        UIManager.put("Spinner.background",     Theme.SURFACE2);
        UIManager.put("Spinner.foreground",     Theme.TEXT);

        UIManager.put("OptionPane.background",  Theme.SURFACE);
        UIManager.put("OptionPane.messageForeground", Theme.TEXT);
    }

    // ── Shared pill-style status badge renderer ───────────────────────────────

    /** Renders a colored dot + text for status cells, instead of raw strings */
    static class StatusCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int col) {
            JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            p.setOpaque(true);
            p.setBackground(isSelected ? Theme.ACCENT_DIM
                : (row % 2 == 0 ? Theme.SURFACE : Theme.SURFACE2));

            String s = value == null ? "unknown" : value.toString().toLowerCase();
            Color dotColor;
            if      (s.equals("online")) dotColor = Theme.DOT_ONLINE;
            else if (s.equals("active")) dotColor = Theme.DOT_ACTIVE;
            else                         dotColor = Theme.DOT_OFFLINE;

            // Dot
            JLabel dot = new JLabel() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(dotColor);
                    int sz = 8; int y = (getHeight() - sz) / 2;
                    g2.fillOval(2, y, sz, sz);
                    g2.dispose();
                }
            };
            dot.setPreferredSize(new Dimension(12, 16));

            JLabel lbl = new JLabel(value == null ? "unknown" : value.toString());
            lbl.setFont(createFont(Font.PLAIN, 12));
            lbl.setForeground(isSelected ? Theme.TEXT : dotColor);

            p.add(dot); p.add(lbl);
            return p;
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Data models
// ─────────────────────────────────────────────────────────────────────────────

// ─────────────────────────────────────────────────────────────────────────────
// Per-user instance tracker state
// ─────────────────────────────────────────────────────────────────────────────

class UserInstanceTracker {
    final String userId;
    final String displayName;
    final List<InstanceRecord> history       = new ArrayList<>();
    final Set<String>          seenKeys      = new LinkedHashSet<>();
    volatile boolean           isOnline      = false;
    volatile boolean           trackInstance = false;
    volatile ScheduledFuture<?>instanceFuture = null;
    UserInstanceWindow         openWindow    = null;
    Path                       saveFile      = null;

    UserInstanceTracker(String userId, String displayName) {
        this.userId      = userId;
        this.displayName = displayName;
        String home = System.getProperty("user.home");
        this.saveFile = Paths.get(home, "VRChatMonitor",
            "user_instances_" + userId.replaceAll("[^a-zA-Z0-9_-]", "") + ".json");
    }

    void save() {
        try {
            JsonArray arr = new JsonArray();
            synchronized (history) { for (InstanceRecord r : history) arr.add(r.toJson()); }
            Files.writeString(saveFile,
                new GsonBuilder().setPrettyPrinting().create().toJson(arr));
        } catch (Exception e) { e.printStackTrace(); }
    }

    void load() {
        try {
            if (!Files.exists(saveFile)) return;
            JsonArray arr = new Gson().fromJson(Files.readString(saveFile), JsonArray.class);
            for (int i = 0; i < arr.size(); i++) {
                InstanceRecord r = InstanceRecord.fromJson(arr.get(i).getAsJsonObject());
                history.add(r);
                seenKeys.add(r.worldId + "|" + r.instanceId);
            }
        } catch (Exception e) { e.printStackTrace(); }
    }
}

class MonitoredUser {
    String userId;
    String displayName;
    String vrchatUsername;
    String lastStatus;
    LocalDateTime lastCheck;

    public MonitoredUser(String userId, String displayName) {
        this.userId      = userId;
        this.displayName = displayName;
    }
}

class InstanceRecord {
    final String instanceId;
    final String worldId;
    final LocalDateTime seenAt;
    final boolean fromWebSocket;

    InstanceRecord(String worldId, String instanceId, boolean fromWebSocket) {
        this.worldId       = worldId;
        this.instanceId    = instanceId;
        this.seenAt        = LocalDateTime.now();
        this.fromWebSocket = fromWebSocket;
    }

    InstanceRecord(String worldId, String instanceId, LocalDateTime seenAt, boolean fromWebSocket) {
        this.worldId       = worldId;
        this.instanceId    = instanceId;
        this.seenAt        = seenAt;
        this.fromWebSocket = fromWebSocket;
    }

    String launchUrl() {
        return "https://vrchat.com/home/launch?worldId=" + worldId + "&instanceId=" + instanceId;
    }

    JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("worldId",       worldId);
        o.addProperty("instanceId",    instanceId);
        o.addProperty("seenAt",        seenAt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        o.addProperty("fromWebSocket", fromWebSocket);
        return o;
    }

    static InstanceRecord fromJson(JsonObject o) {
        String wId = o.get("worldId").getAsString();
        String iId = o.get("instanceId").getAsString();
        LocalDateTime t = LocalDateTime.parse(
            o.get("seenAt").getAsString(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        boolean ws = o.has("fromWebSocket") && o.get("fromWebSocket").getAsBoolean();
        return new InstanceRecord(wId, iId, t, ws);
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// API client
// ─────────────────────────────────────────────────────────────────────────────

class VRChatAPIClient {
    private static final String BASE_URL = "https://api.vrchat.cloud/api/1";
    private final OkHttpClient httpClient;
    private String authCookie;
    private final Gson gson;

    public VRChatAPIClient() {
        this.httpClient = new OkHttpClient.Builder()
            .cookieJar(new CookieJar() {
                private final HashMap<String, List<Cookie>> store = new HashMap<>();
                @Override public void saveFromResponse(HttpUrl url, List<Cookie> cookies) { store.put(url.host(), cookies); }
                @Override public List<Cookie> loadForRequest(HttpUrl url) {
                    List<Cookie> c = store.get(url.host()); return c != null ? c : new ArrayList<>();
                }
            }).build();
        this.gson = new Gson();
    }

    public void   setAuthCookie(String c) { this.authCookie = c; }
    public String getAuthCookie()         { return authCookie; }

    /**
     * GET /auth/user — returns the currently authenticated user's full profile,
     * including location, state, etc. This is the correct endpoint for "me".
     * /users/me returns 404; only /auth/user works for self-lookup.
     */
    public JsonObject getSelf() throws IOException {
        Request request = new Request.Builder()
            .url(BASE_URL + "/auth/user")
            .header("Cookie", "auth=" + authCookie)
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("getSelf failed: " + response.code());
            return gson.fromJson(response.body().string(), JsonObject.class);
        }
    }

    public JsonObject login(String username, String password) throws IOException {
        Request request = new Request.Builder()
            .url(BASE_URL + "/auth/user")
            .header("Authorization", Credentials.basic(username, password))
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            String body = response.body().string();
            for (String cookie : response.headers("set-cookie"))
                if (cookie.startsWith("auth=")) authCookie = cookie.split(";")[0].substring(5);
            return gson.fromJson(body, JsonObject.class);
        }
    }

    public JsonObject verify2FA(String code, String type) throws IOException {
        JsonObject rb = new JsonObject();
        rb.addProperty("code", code);
        String endpoint = type.equals("totp") ? "/auth/twofactorauth/totp/verify"
                                              : "/auth/twofactorauth/emailotp/verify";
        Request request = new Request.Builder()
            .url(BASE_URL + endpoint)
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .post(RequestBody.create(gson.toJson(rb), MediaType.parse("application/json")))
            .build();
        try (Response response = httpClient.newCall(request).execute()) {
            String body = response.body().string();
            for (String cookie : response.headers("set-cookie"))
                if (cookie.startsWith("auth=")) authCookie = cookie.split(";")[0].substring(5);
            return gson.fromJson(body, JsonObject.class);
        }
    }

    /** GET /users/{userId} — for looking up OTHER users by ID. */
    public JsonObject getUser(String userId) throws IOException {
        Request request = new Request.Builder()
            .url(BASE_URL + "/users/" + userId)
            .header("Cookie", "auth=" + authCookie)
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("Request failed: " + response.code());
            return gson.fromJson(response.body().string(), JsonObject.class);
        }
    }

    public OkHttpClient getHttpClient() { return httpClient; }

    public JsonArray searchUsers(String query) throws IOException {
        HttpUrl url = HttpUrl.parse(BASE_URL + "/users").newBuilder()
            .addQueryParameter("search", query)
            .addQueryParameter("n", "10")
            .build();
        Request request = new Request.Builder()
            .url(url)
            .header("Cookie", "auth=" + authCookie)
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .get().build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("Search failed: " + response.code());
            return gson.fromJson(response.body().string(), JsonArray.class);
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// VRChat WebSocket pipeline  (wss://pipeline.vrchat.cloud)
// ─────────────────────────────────────────────────────────────────────────────

class VRChatPipeline {
    private static final String WS_URL = "wss://pipeline.vrchat.cloud/?authToken=";

    interface PipelineListener {
        /** Called for friend-location and friend-online events. */
        void onFriendLocation(String userId, String location);
        /** Called for friend-online (coming in-game). */
        void onFriendOnline(String userId, String location);
        /** Called for friend-offline. */
        void onFriendOffline(String userId);
        /** Called when the socket connects successfully. */
        void onConnected();
        /** Called when the socket closes/fails; host should schedule a reconnect. */
        void onDisconnected(String reason);
        void onLog(String message);
    }

    private final VRChatAPIClient  apiClient;
    private final PipelineListener listener;
    private final Gson             gson = new Gson();
    private volatile WebSocket     ws;
    private volatile boolean       closed = false;

    VRChatPipeline(VRChatAPIClient apiClient, PipelineListener listener) {
        this.apiClient = apiClient;
        this.listener  = listener;
    }

    void connect() {
        closed = false;
        String url = WS_URL + apiClient.getAuthCookie();
        Request req = new Request.Builder()
            .url(url)
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .build();
        ws = apiClient.getHttpClient().newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket s, okhttp3.Response r) {
                listener.onConnected();
                listener.onLog("pipeline connected");
            }
            @Override public void onMessage(WebSocket s, String text) {
                handleMessage(text);
            }
            @Override public void onFailure(WebSocket s, Throwable t, okhttp3.Response r) {
                if (!closed) {
                    listener.onLog("pipeline error: " + t.getMessage());
                    listener.onDisconnected(t.getMessage());
                }
            }
            @Override public void onClosed(WebSocket s, int code, String reason) {
                if (!closed) {
                    listener.onLog("pipeline closed: " + reason);
                    listener.onDisconnected(reason);
                }
            }
        });
    }

    void disconnect() {
        closed = true;
        if (ws != null) ws.close(1000, "shutdown");
    }

    private void handleMessage(String raw) {
        try {
            JsonObject msg = gson.fromJson(raw, JsonObject.class);
            if (!msg.has("type") || !msg.has("content")) return;

            String type = msg.get("type").getAsString();

            // content is a stringified JSON object
            String contentStr = msg.get("content").getAsString();
            JsonObject content;
            try {
                content = gson.fromJson(contentStr, JsonObject.class);
            } catch (Exception e) {
                return; // not JSON content (e.g. see-notification)
            }

            switch (type) {
                case "friend-location": {
                    String userId   = getStr(content, "userId");
                    String location = getStr(content, "location");
                    if (userId != null && location != null)
                        listener.onFriendLocation(userId, location);
                    break;
                }
                case "friend-online": {
                    String userId   = getStr(content, "userId");
                    String location = getStr(content, "location");
                    if (userId != null)
                        listener.onFriendOnline(userId, location != null ? location : "");
                    break;
                }
                case "friend-offline": {
                    String userId = getStr(content, "userId");
                    if (userId != null) listener.onFriendOffline(userId);
                    break;
                }
                // friend-active, friend-update, notification, etc. — ignored
            }
        } catch (Exception e) {
            listener.onLog("pipeline parse error: " + e.getMessage());
        }
    }

    private static String getStr(JsonObject o, String key) {
        if (!o.has(key) || o.get(key).isJsonNull()) return null;
        return o.get(key).getAsString();
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Login window
// ─────────────────────────────────────────────────────────────────────────────

class LoginWindow extends JFrame {
    private JTextField     usernameField;
    private JPasswordField passwordField;
    private JButton        loginButton;
    private JLabel         statusLabel;
    private JTextArea      logArea;

    private final VRChatAPIClient       apiClient;
    private final Path                  appDataDir;
    private final Path                  credentialsFile;
    private final Path                  authCookieFile;
    private final LoginSuccessCallback  successCallback;

    public LoginWindow(LoginSuccessCallback callback) {
        this.successCallback = callback;
        this.apiClient = new VRChatAPIClient();

        String home = System.getProperty("user.home");
        appDataDir      = Paths.get(home, "VRChatMonitor");
        credentialsFile = appDataDir.resolve("vrchat_credentials.json");
        authCookieFile  = appDataDir.resolve("vrchat_auth.json");

        try { Files.createDirectories(appDataDir); } catch (IOException e) { e.printStackTrace(); }

        setupUI();
        loadCredentials();
        new Thread(this::trySavedAuth).start();
    }

    private void setupUI() {
        setTitle("vrchat-monitor");
        setSize(400, 580);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);
        setLocationRelativeTo(null);
        getContentPane().setBackground(VRChatMonitor.Theme.BG);

        JPanel main = new JPanel();
        main.setLayout(new BoxLayout(main, BoxLayout.Y_AXIS));
        main.setBorder(BorderFactory.createEmptyBorder(36, 36, 24, 36));
        main.setBackground(VRChatMonitor.Theme.BG);

        // Header: monospace app name with accent color
        JLabel title = new JLabel("vrchat-monitor");
        title.setFont(VRChatMonitor.createFont(Font.BOLD, 22));
        title.setForeground(VRChatMonitor.Theme.ACCENT);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(title);

        JLabel sub = new JLabel("status tracker  v1.0");
        sub.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        sub.setForeground(VRChatMonitor.Theme.TEXT_DIM);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(sub);
        main.add(Box.createVerticalStrut(32));

        // Fields
        main.add(fieldPanel("username", usernameField = new JTextField()));
        main.add(Box.createVerticalStrut(12));
        main.add(fieldPanel("password", passwordField = new JPasswordField()));
        main.add(Box.createVerticalStrut(20));

        // Login button — FlatLaf default style makes it accent-colored
        loginButton = new JButton("sign in");
        loginButton.setFont(VRChatMonitor.uiFont(Font.PLAIN, 13));
        loginButton.putClientProperty("JButton.buttonType", "default");
        loginButton.setBackground(VRChatMonitor.Theme.ACCENT);
        loginButton.setForeground(Color.WHITE);
        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        loginButton.addActionListener(e -> performLogin());
        main.add(loginButton);
        main.add(Box.createVerticalStrut(10));

        statusLabel = new JLabel("ready");
        statusLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        statusLabel.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(statusLabel);
        main.add(Box.createVerticalStrut(20));

        // Log area — clean, borderless inside a subtle panel
        logArea = new JTextArea(10, 30);
        logArea.setEditable(false);
        logArea.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        logArea.setBackground(VRChatMonitor.Theme.SURFACE);
        logArea.setForeground(VRChatMonitor.Theme.TEXT_DIM);
        logArea.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        logArea.setLineWrap(true);

        JScrollPane sp = new JScrollPane(logArea);
        sp.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        sp.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(sp);

        add(main);
        passwordField.addActionListener(e -> performLogin());
        usernameField.addActionListener(e -> passwordField.requestFocus());
    }

    private JPanel fieldPanel(String labelText, JTextField field) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(VRChatMonitor.Theme.BG);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel lbl = new JLabel(labelText);
        lbl.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        lbl.setForeground(VRChatMonitor.Theme.TEXT_DIM);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(lbl);
        p.add(Box.createVerticalStrut(4));

        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        field.setFont(VRChatMonitor.uiFont(Font.PLAIN, 13));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(field);
        return p;
    }

    private JButton styledButton(String text, Color bg) {
        JButton b = new JButton(text);
        b.setFont(VRChatMonitor.uiFont(Font.PLAIN, 12));
        b.setBackground(bg);
        b.setForeground(bg.equals(VRChatMonitor.Theme.SURFACE2) ? VRChatMonitor.Theme.TEXT : Color.WHITE);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void log(String msg) {
        SwingUtilities.invokeLater(() -> { logArea.append(msg + "\n"); logArea.setCaretPosition(logArea.getDocument().getLength()); });
    }

    private void loadCredentials() {
        try {
            if (Files.exists(credentialsFile)) {
                JsonObject c = new Gson().fromJson(Files.readString(credentialsFile), JsonObject.class);
                usernameField.setText(c.get("username").getAsString());
                passwordField.setText(c.get("password").getAsString());
                log("Loaded saved credentials");
            }
        } catch (Exception e) { log("No saved credentials found"); }
    }

    private void saveCredentials() {
        try {
            JsonObject c = new JsonObject();
            c.addProperty("username", usernameField.getText());
            c.addProperty("password", new String(passwordField.getPassword()));
            Files.writeString(credentialsFile, new GsonBuilder().setPrettyPrinting().create().toJson(c));
            log("Credentials saved");
        } catch (Exception e) { log("Failed to save credentials: " + e.getMessage()); }
    }

    private void saveAuthCookie() {
        try {
            JsonObject a = new JsonObject();
            a.addProperty("auth", apiClient.getAuthCookie());
            Files.writeString(authCookieFile, new GsonBuilder().setPrettyPrinting().create().toJson(a));
            log("Auth cookie saved");
        } catch (Exception e) { log("Failed to save auth cookie: " + e.getMessage()); }
    }

    private String loadAuthCookie() {
        try {
            if (Files.exists(authCookieFile)) {
                JsonObject a = new Gson().fromJson(Files.readString(authCookieFile), JsonObject.class);
                return a.get("auth").getAsString();
            }
        } catch (Exception e) { log("No saved auth cookie"); }
        return null;
    }

    private void trySavedAuth() {
        String saved = loadAuthCookie();
        if (saved == null || usernameField.getText().trim().isEmpty()) return;
        SwingUtilities.invokeLater(() -> statusLabel.setText("Trying saved session..."));
        try {
            apiClient.setAuthCookie(saved);
            // Use getSelf() — the correct endpoint for self-profile
            JsonObject me = apiClient.getSelf();
            if (me != null && me.has("id")) {
                log("Logged in with saved session as: " + me.get("displayName").getAsString());
                saveCredentials();
                SwingUtilities.invokeLater(() -> { setVisible(false); successCallback.onLoginSuccess(apiClient, saved); });
            }
        } catch (Exception e) { log("Saved session expired, please login"); }
    }

    private void performLogin() {
        String user = usernameField.getText().trim();
        String pass = new String(passwordField.getPassword());
        if (user.isEmpty() || pass.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter username and password", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        loginButton.setEnabled(false);
        statusLabel.setText("Logging in...");
        new Thread(() -> {
            try {
                log("Attempting login...");
                JsonObject resp = apiClient.login(user, pass);
                if (resp.has("requiresTwoFactorAuth")) {
                    JsonArray types = resp.getAsJsonArray("requiresTwoFactorAuth");
                    SwingUtilities.invokeLater(() -> { statusLabel.setText("2FA Required"); show2FADialog(types); });
                } else { handleLoginSuccess(); }
            } catch (Exception e) {
                log("Login failed: " + e.getMessage());
                SwingUtilities.invokeLater(() -> {
                    statusLabel.setText("Login failed"); loginButton.setEnabled(true);
                    JOptionPane.showMessageDialog(this, "Login failed: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void show2FADialog(JsonArray types) {
        String[] options = new String[types.size()];
        for (int i = 0; i < types.size(); i++)
            options[i] = types.get(i).getAsString().equals("totp") ? "Authenticator App" : "Email Code";

        int choice = JOptionPane.showOptionDialog(this, "Select 2FA method:", "Two-Factor Authentication",
            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
        if (choice < 0) { loginButton.setEnabled(true); return; }

        String selectedType = types.get(choice).getAsString();
        String code = JOptionPane.showInputDialog(this, "Enter 2FA code:");
        if (code == null || code.trim().isEmpty()) { loginButton.setEnabled(true); return; }

        new Thread(() -> {
            try {
                log("Verifying 2FA code...");
                apiClient.verify2FA(code.trim(), selectedType);
                handleLoginSuccess();
            } catch (Exception e) {
                log("2FA verification failed: " + e.getMessage());
                SwingUtilities.invokeLater(() -> {
                    loginButton.setEnabled(true);
                    JOptionPane.showMessageDialog(this, "2FA verification failed", "Error", JOptionPane.ERROR_MESSAGE);
                });
            }
        }).start();
    }

    private void handleLoginSuccess() {
        log("Login successful!");
        saveCredentials();
        saveAuthCookie();
        SwingUtilities.invokeLater(() -> { setVisible(false); successCallback.onLoginSuccess(apiClient, apiClient.getAuthCookie()); });
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Main window
// ─────────────────────────────────────────────────────────────────────────────

class MainWindow extends JFrame {

    private final VRChatAPIClient     apiClient;
    private final List<MonitoredUser> monitoredUsers = new ArrayList<>();
    private DefaultTableModel         tableModel;
    private JTable                    userTable;
    private JTextField                userIdField;
    private JTextField                displayNameField;
    private JTextArea                 logArea;
    private JSpinner                  intervalSpinner;

    private ScheduledExecutorService  scheduler;
    private boolean                   isMonitoring = false;
    private Path                      usersFile;
    private Path                      selfInstanceFile;
    private TrayIcon                  trayIcon;

    private static final int DEFAULT_CHECK_INTERVAL   = 60;
    private static final int DEFAULT_USER_CHECK_DELAY = 1;
    private int userCheckDelay = DEFAULT_USER_CHECK_DELAY;

    // ── Instance tracker (self) ───────────────────────────────────────────────
    private final List<InstanceRecord> instanceHistory  = new ArrayList<>();
    private final Set<String>          seenInstanceKeys = new LinkedHashSet<>();

    // ── Per-user instance trackers ────────────────────────────────────────────
    private final Map<String, UserInstanceTracker> userTrackers = new HashMap<>();
    private ScheduledExecutorService userInstanceScheduler;

    private JTextPane  instanceLogPane;
    private JLabel     instanceStatusLabel;
    private JLabel     onlineCheckCountLabel;
    private JSpinner   onlineIntervalSpinner;

    private static final int DEFAULT_ONLINE_INTERVAL = 30;

    private ScheduledExecutorService instanceScheduler;
    private ScheduledFuture<?>       onlineCheckFuture;
    private ScheduledFuture<?>       instanceCheckFuture;

    private volatile boolean isSelfOnline    = false;
    private int              onlineCheckCount = 0;

    // ── WebSocket pipeline ────────────────────────────────────────────────────
    private VRChatPipeline   pipeline;
    private JLabel           pipelineStatusLabel;
    private volatile boolean pipelineConnected = false;
    private final String     authCookie;

    // ─────────────────────────────────────────────────────────────────────────

    public MainWindow(VRChatAPIClient apiClient, String authCookie) {
        this.apiClient         = apiClient;
        this.authCookie        = authCookie;
        this.scheduler             = Executors.newScheduledThreadPool(1);
        this.instanceScheduler     = Executors.newScheduledThreadPool(2);
        this.userInstanceScheduler = Executors.newScheduledThreadPool(4);

        String home = System.getProperty("user.home");
        usersFile          = Paths.get(home, "VRChatMonitor", "monitored_users.json");
        selfInstanceFile   = Paths.get(home, "VRChatMonitor", "self_instances.json");

        setupUI();
        loadUsers();
        loadSelfInstanceHistory();
        setupSystemTray();
        startMonitoring();
        startInstanceTrackerPolling();
        startPipeline();

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                minimizeToTray();
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // UI
    // ─────────────────────────────────────────────────────────────────────────

    private void setupUI() {
        setTitle("vrchat-monitor");
        setSize(960, 760);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        getContentPane().setBackground(VRChatMonitor.Theme.BG);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(VRChatMonitor.uiFont(Font.PLAIN, 13));
        tabs.putClientProperty("JTabbedPane.tabType", "underlined");
        tabs.addTab("monitor",  buildUserMonitorPanel());
        tabs.addTab("instances", buildInstanceTrackerPanel());
        add(tabs);
    }

    // ── Tab 1 ─────────────────────────────────────────────────────────────────

    private JPanel buildUserMonitorPanel() {
        JPanel main = new JPanel(new BorderLayout(12, 12));
        main.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        main.setBackground(VRChatMonitor.Theme.BG);

        // ── Add user row ──────────────────────────────────────────────────────
        JPanel topPanel = surfacePanel();
        topPanel.setLayout(new BorderLayout(10, 0));
        topPanel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        JPanel inputPanel = new JPanel(new GridBagLayout());
        inputPanel.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 6, 4, 6);
        gbc.fill   = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        inputPanel.add(dimLabel("user id"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        userIdField = styledTextField();
        inputPanel.add(userIdField, gbc);
        gbc.gridx = 2; gbc.weightx = 0;
        JButton searchBtn = styledButton("search", VRChatMonitor.Theme.SURFACE2);
        searchBtn.addActionListener(e -> showUserSearch());
        inputPanel.add(searchBtn, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        inputPanel.add(dimLabel("display name"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        displayNameField = styledTextField();
        inputPanel.add(displayNameField, gbc);
        gbc.gridx = 2; gbc.weightx = 0;
        JButton addBtn = styledButton("+ add", VRChatMonitor.Theme.ACCENT);
        addBtn.setForeground(Color.WHITE);
        addBtn.addActionListener(e -> addUser());
        inputPanel.add(addBtn, gbc);

        topPanel.add(inputPanel, BorderLayout.CENTER);
        main.add(topPanel, BorderLayout.NORTH);

        // ── User table ────────────────────────────────────────────────────────
        JPanel centerPanel = new JPanel(new BorderLayout(0, 8));
        centerPanel.setBackground(VRChatMonitor.Theme.BG);

        String[] cols = {"name", "user id", "status", "last check", "track", ""};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return c == 4 || c == 5; }
            @Override public Class<?> getColumnClass(int c) {
                if (c == 4) return Boolean.class;
                if (c == 5) return JButton.class;
                return Object.class;
            }
        };
        userTable = new JTable(tableModel);
        userTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        userTable.setFont(VRChatMonitor.createFont(Font.PLAIN, 12));
        userTable.setRowHeight(30);
        userTable.setShowVerticalLines(false);
        userTable.setShowHorizontalLines(true);
        userTable.setIntercellSpacing(new Dimension(0, 1));
        userTable.getColumnModel().getColumn(2).setCellRenderer(new VRChatMonitor.StatusCellRenderer());
        // Track checkbox column
        userTable.getColumnModel().getColumn(4).setMinWidth(50);
        userTable.getColumnModel().getColumn(4).setMaxWidth(50);
        userTable.getColumnModel().getColumn(4).setPreferredWidth(50);
        // Instances button column
        userTable.getColumnModel().getColumn(5).setMinWidth(90);
        userTable.getColumnModel().getColumn(5).setMaxWidth(90);
        userTable.getColumnModel().getColumn(5).setPreferredWidth(90);
        userTable.getColumnModel().getColumn(5).setCellRenderer(new HistoryButtonRenderer());
        userTable.getColumnModel().getColumn(5).setCellEditor(new HistoryButtonEditor(new JCheckBox()));
        // Listen for checkbox toggles in column 4
        tableModel.addTableModelListener(e -> {
            if (e.getColumn() == 4) {
                int row = e.getFirstRow();
                if (row >= 0 && row < monitoredUsers.size()) {
                    boolean checked = (Boolean) tableModel.getValueAt(row, 4);
                    setUserInstanceTracking(monitoredUsers.get(row).userId, checked);
                }
            }
        });
        styleTable(userTable);

        JScrollPane ts = new JScrollPane(userTable);
        ts.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        ts.getViewport().setBackground(VRChatMonitor.Theme.SURFACE);
        centerPanel.add(ts, BorderLayout.CENTER);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        btnRow.setBackground(VRChatMonitor.Theme.BG);
        JButton removeBtn   = styledButton("remove", VRChatMonitor.Theme.SURFACE2);
        JButton checkNowBtn = styledButton("check now", VRChatMonitor.Theme.SURFACE2);
        removeBtn.setForeground(VRChatMonitor.Theme.ERROR);
        removeBtn.addActionListener(e -> removeUser());
        checkNowBtn.addActionListener(e -> manualCheck());
        btnRow.add(removeBtn); btnRow.add(checkNowBtn);
        centerPanel.add(btnRow, BorderLayout.SOUTH);
        main.add(centerPanel, BorderLayout.CENTER);

        // ── Bottom: settings + log ────────────────────────────────────────────
        JPanel bottomPanel = new JPanel(new BorderLayout(0, 8));
        bottomPanel.setBackground(VRChatMonitor.Theme.BG);

        JPanel settings = surfacePanel();
        settings.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 6));
        settings.add(dimLabel("interval (s)"));
        intervalSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_CHECK_INTERVAL, 30, 3600, 30));
        styleSpinner(intervalSpinner);
        intervalSpinner.addChangeListener(e -> restartMonitoring((Integer) intervalSpinner.getValue()));
        settings.add(intervalSpinner);

        settings.add(Box.createHorizontalStrut(12));
        settings.add(dimLabel("gap between users (s)"));
        JSpinner delaySpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_USER_CHECK_DELAY, 0, 30, 1));
        styleSpinner(delaySpinner);
        delaySpinner.addChangeListener(e -> { userCheckDelay = (Integer) delaySpinner.getValue(); log("gap → " + userCheckDelay + "s"); });
        settings.add(delaySpinner);

        settings.add(Box.createHorizontalStrut(12));
        JButton minBtn = styledButton("→ tray", VRChatMonitor.Theme.SURFACE2);
        minBtn.addActionListener(e -> minimizeToTray());
        settings.add(minBtn);

        settings.add(Box.createHorizontalStrut(12));
        pipelineStatusLabel = new JLabel("● ws: connecting");
        pipelineStatusLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        pipelineStatusLabel.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        settings.add(pipelineStatusLabel);

        bottomPanel.add(settings, BorderLayout.NORTH);

        JPanel logPanel = surfacePanel();
        logPanel.setLayout(new BorderLayout());
        logPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true),
            BorderFactory.createEmptyBorder(0, 0, 0, 0)));

        JLabel logHeader = new JLabel("  activity log");
        logHeader.setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
        logHeader.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        logHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, VRChatMonitor.Theme.BORDER));
        logHeader.setPreferredSize(new Dimension(0, 24));
        logPanel.add(logHeader, BorderLayout.NORTH);

        logArea = new JTextArea(7, 50);
        logArea.setEditable(false);
        logArea.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        logArea.setBackground(VRChatMonitor.Theme.SURFACE);
        logArea.setForeground(VRChatMonitor.Theme.TEXT_DIM);
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JScrollPane ls = new JScrollPane(logArea);
        ls.setBorder(BorderFactory.createEmptyBorder());
        logPanel.add(ls, BorderLayout.CENTER);
        bottomPanel.add(logPanel, BorderLayout.CENTER);

        main.add(bottomPanel, BorderLayout.SOUTH);
        return main;
    }

    // ── Tab 2 ─────────────────────────────────────────────────────────────────

    private JPanel buildInstanceTrackerPanel() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        root.setBackground(VRChatMonitor.Theme.BG);

        JPanel controls = surfacePanel();
        controls.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 6));

        controls.add(dimLabel("online check (s)"));
        onlineIntervalSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_ONLINE_INTERVAL, 10, 3600, 10));
        styleSpinner(onlineIntervalSpinner);
        onlineIntervalSpinner.addChangeListener(e -> restartInstanceTrackerPolling());
        controls.add(onlineIntervalSpinner);

        controls.add(Box.createHorizontalStrut(16));
        instanceStatusLabel = new JLabel("● offline");
        instanceStatusLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        instanceStatusLabel.setForeground(VRChatMonitor.Theme.DOT_OFFLINE);
        controls.add(instanceStatusLabel);

        controls.add(Box.createHorizontalStrut(16));
        onlineCheckCountLabel = new JLabel("checks: 0");
        onlineCheckCountLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        onlineCheckCountLabel.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        controls.add(onlineCheckCountLabel);

        controls.add(Box.createHorizontalStrut(16));
        JButton clearBtn = styledButton("clear", VRChatMonitor.Theme.SURFACE2);
        clearBtn.setForeground(VRChatMonitor.Theme.ERROR);
        clearBtn.addActionListener(e -> clearInstanceLog());
        controls.add(clearBtn);

        root.add(controls, BorderLayout.NORTH);

        instanceLogPane = new JTextPane();
        instanceLogPane.setEditable(false);
        instanceLogPane.setContentType("text/html");
        instanceLogPane.setBackground(VRChatMonitor.Theme.SURFACE);
        instanceLogPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        instanceLogPane.setText(buildInstanceHtml());
        instanceLogPane.addHyperlinkListener(ev -> {
            if (ev.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                try { Desktop.getDesktop().browse(ev.getURL().toURI()); }
                catch (Exception ex) { log("Could not open link: " + ex.getMessage()); }
            }
        });

        JScrollPane logScroll = new JScrollPane(instanceLogPane);
        logScroll.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        logScroll.getViewport().setBackground(VRChatMonitor.Theme.SURFACE);
        root.add(logScroll, BorderLayout.CENTER);

        JLabel info = new JLabel("  polls /auth/user every N seconds · logs new instances while in-game · click world id to launch");
        info.setFont(VRChatMonitor.createFont(Font.PLAIN, 10));
        info.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        info.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        root.add(info, BorderLayout.SOUTH);

        return root;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Instance tracker logic
    // ─────────────────────────────────────────────────────────────────────────

    private void startInstanceTrackerPolling() {
        int onlineSecs = (Integer) onlineIntervalSpinner.getValue();
        onlineCheckFuture   = instanceScheduler.scheduleAtFixedRate(this::checkSelfOnline,    5, onlineSecs, TimeUnit.SECONDS);
        instanceCheckFuture = instanceScheduler.scheduleAtFixedRate(this::checkSelfInstance, 10, 20,         TimeUnit.SECONDS);
        log("Instance tracker started (online check every " + onlineSecs + "s, instance check every 20s)");
    }

    private void restartInstanceTrackerPolling() {
        if (onlineCheckFuture   != null) onlineCheckFuture.cancel(false);
        if (instanceCheckFuture != null) instanceCheckFuture.cancel(false);
        startInstanceTrackerPolling();
    }

    /**
     * Checks whether the logged-in user is online using GET /auth/user.
     * This is the ONLY correct endpoint for self-lookup; /users/me returns 404.
     */
    private void checkSelfOnline() {
        try {
            JsonObject me = apiClient.getSelf();
            if (me == null) return;

            onlineCheckCount++;
            SwingUtilities.invokeLater(() -> onlineCheckCountLabel.setText("checks: " + onlineCheckCount));

            // For the authenticated user, "state" reflects website presence only.
            // presence.world is the reliable signal for being in-game.
            boolean nowOnline = false;
            if (me.has("presence") && !me.get("presence").isJsonNull()) {
                JsonObject presence = me.getAsJsonObject("presence");
                String world = presence.has("world") ? presence.get("world").getAsString() : "";
                nowOnline = world.startsWith("wrld_");
            }

            if (nowOnline != isSelfOnline) {
                isSelfOnline = nowOnline;
                String txt = nowOnline ? "● online" : "● offline";
                Color  col = nowOnline ? VRChatMonitor.Theme.DOT_ONLINE : VRChatMonitor.Theme.DOT_OFFLINE;
                SwingUtilities.invokeLater(() -> {
                    instanceStatusLabel.setText(txt);
                    instanceStatusLabel.setForeground(col);
                });
                log("instance tracker: " + (nowOnline ? "online" : "offline"));
            }
        } catch (Exception e) {
            log("Instance tracker (online check) error: " + e.getMessage());
        }
    }

    /**
     * While online, fetches your current location from /auth/user and logs new instances.
     * The "location" field format is "wrld_XXXX:instanceId~region(us)".
     */
    private void checkSelfInstance() {
        if (!isSelfOnline) return;
        try {
            JsonObject me = apiClient.getSelf();
            if (me == null) return;

            String wId = null;
            String iId = null;

            if (me.has("presence") && !me.get("presence").isJsonNull()) {
                JsonObject presence = me.getAsJsonObject("presence");

                if (presence.has("world") && !presence.get("world").isJsonNull())
                    wId = presence.get("world").getAsString();

                if (presence.has("instance") && !presence.get("instance").isJsonNull())
                    iId = presence.get("instance").getAsString();
            }

            if (wId == null || wId.isEmpty() || !wId.startsWith("wrld_")) return;
            if (iId == null || iId.isEmpty()) return;

            String key = wId + "|" + iId;
            if (seenInstanceKeys.contains(key)) return;

            seenInstanceKeys.add(key);
            InstanceRecord rec = new InstanceRecord(wId, iId, false);
            synchronized (instanceHistory) { instanceHistory.add(0, rec); }

            log("New instance logged: " + wId + " / " + iId);
            saveSelfInstanceHistory();
            SwingUtilities.invokeLater(this::refreshInstanceLog);

        } catch (Exception e) {
            log("Instance tracker (instance check) error: " + e.getMessage());
        }
    }

    private void refreshInstanceLog() {
        instanceLogPane.setText(buildInstanceHtml());
        instanceLogPane.setCaretPosition(0);
    }

    private void clearInstanceLog() {
        synchronized (instanceHistory) { instanceHistory.clear(); }
        seenInstanceKeys.clear();
        saveSelfInstanceHistory();
        SwingUtilities.invokeLater(this::refreshInstanceLog);
        log("Instance log cleared.");
    }

    private String buildInstanceHtml() {
        String bg      = colorHex(VRChatMonitor.Theme.SURFACE);
        String fg      = colorHex(VRChatMonitor.Theme.TEXT);
        String fgSec   = colorHex(VRChatMonitor.Theme.TEXT_DIM);
        String linkCol = colorHex(VRChatMonitor.Theme.ACCENT);
        String headerBg = colorHex(VRChatMonitor.Theme.SURFACE2);
        String dotCol  = colorHex(VRChatMonitor.Theme.DOT_ONLINE);

        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:Consolas,monospace;font-size:13px;")
          .append("background-color:").append(bg).append(";color:").append(fg).append(";margin:10px;'>");

        List<InstanceRecord> snap;
        synchronized (instanceHistory) { snap = new ArrayList<>(instanceHistory); }

        if (snap.isEmpty()) {
            sb.append("<p style='color:").append(fgSec).append(";'>")
              .append("No instances logged yet. Go online in VRChat and the tracker will record your visits.")
              .append("</p>");
        } else {
            sb.append("<table cellspacing='0' cellpadding='6' width='100%'>")
              .append("<tr style='background-color:").append(headerBg).append(";'>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>#</th>")
              .append("<th align='left' style='width:16px;'></th>")
              .append("<th align='left'>World ID</th>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>Instance ID</th>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>Logged</th>")
              .append("</tr>");

            for (int i = 0; i < snap.size(); i++) {
                InstanceRecord r = snap.get(i);
                String rowBg     = (i % 2 == 0) ? bg : headerBg;
                String url       = r.launchUrl();
                String dot       = r.fromWebSocket ? "<span style='color:" + dotCol + ";'>&#9679;</span>" : "";
                sb.append("<tr style='background-color:").append(rowBg).append(";'>")
                  .append("<td style='color:").append(fgSec).append(";'>").append(i + 1).append("</td>")
                  .append("<td>").append(dot).append("</td>")
                  .append("<td style='font-size:11px;'><a href='").append(url).append("' style='color:").append(linkCol).append(";text-decoration:none;'>").append(r.worldId).append("</a></td>")
                  .append("<td style='color:").append(fgSec).append(";font-size:11px;'>").append(r.instanceId).append("</td>")
                  .append("<td style='color:").append(fgSec).append(";white-space:nowrap;'>")
                      .append(timeAgo(r.seenAt)).append("</td>")
                  .append("</tr>");
            }
            sb.append("</table>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private static String timeAgo(LocalDateTime then) {
        long secs = java.time.Duration.between(then, LocalDateTime.now()).getSeconds();
        if (secs < 5)    return "just now";
        if (secs < 60)   return secs + " seconds ago";
        if (secs < 3600) { long m = secs / 60; return m + " minute" + (m == 1 ? "" : "s") + " ago"; }
        long h = secs / 3600; return h + " hour" + (h == 1 ? "" : "s") + " ago";
    }

    private static String colorHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Shared UI helpers
    // ─────────────────────────────────────────────────────────────────────────

    private void styleTable(JTable t) {
        t.setBackground(VRChatMonitor.Theme.SURFACE);
        t.setForeground(VRChatMonitor.Theme.TEXT);
        t.setGridColor(VRChatMonitor.Theme.BORDER);
        t.setSelectionBackground(VRChatMonitor.Theme.ACCENT_DIM);
        t.setSelectionForeground(VRChatMonitor.Theme.TEXT);
        t.setShowVerticalLines(false);
        t.setShowHorizontalLines(true);
        t.getTableHeader().setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
        t.getTableHeader().setBackground(VRChatMonitor.Theme.SURFACE2);
        t.getTableHeader().setForeground(VRChatMonitor.Theme.TEXT_DIM);
        t.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, VRChatMonitor.Theme.BORDER));
        t.putClientProperty("JTable.striped", true);
    }

    private JPanel surfacePanel() {
        JPanel p = new JPanel();
        p.setBackground(VRChatMonitor.Theme.SURFACE);
        p.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        return p;
    }

    private JLabel dimLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
        l.setForeground(VRChatMonitor.Theme.TEXT_DIM);
        return l;
    }

    private JTextField styledTextField() {
        JTextField f = new JTextField(20);
        f.setFont(VRChatMonitor.uiFont(Font.PLAIN, 13));
        return f;
    }

    private JButton styledButton(String text, Color bg) {
        JButton b = new JButton(text);
        b.setFont(VRChatMonitor.uiFont(Font.PLAIN, 12));
        b.setBackground(bg);
        b.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void styleSpinner(JSpinner s) {
        s.setFont(VRChatMonitor.uiFont(Font.PLAIN, 12));
    }

    private void log(String message) {
        SwingUtilities.invokeLater(() -> {
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            logArea.append("[" + ts + "] " + message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // User monitor logic
    // ─────────────────────────────────────────────────────────────────────────

    private void showUserSearch() {
        JDialog dlg = new JDialog(this, "search users", true);
        dlg.setSize(480, 520);
        dlg.setLocationRelativeTo(this);
        dlg.getContentPane().setBackground(VRChatMonitor.Theme.BG);

        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        panel.setBackground(VRChatMonitor.Theme.BG);

        JPanel top = new JPanel(new BorderLayout(10, 6));
        top.setBackground(VRChatMonitor.Theme.BG);
        top.add(dimLabel("search by display name"), BorderLayout.NORTH);
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setBackground(VRChatMonitor.Theme.BG);
        JTextField sf = styledTextField();
        JButton sBtn = styledButton("search", VRChatMonitor.Theme.ACCENT);
        sBtn.setForeground(Color.WHITE);
        row.add(sf, BorderLayout.CENTER); row.add(sBtn, BorderLayout.EAST);
        top.add(row, BorderLayout.CENTER);
        panel.add(top, BorderLayout.NORTH);

        DefaultListModel<String> lm = new DefaultListModel<>();
        JList<String> list = new JList<>(lm);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFont(VRChatMonitor.createFont(Font.PLAIN, 12));
        list.setBackground(VRChatMonitor.Theme.SURFACE);
        list.setForeground(VRChatMonitor.Theme.TEXT);
        list.setSelectionBackground(VRChatMonitor.Theme.ACCENT_DIM);
        list.setSelectionForeground(VRChatMonitor.Theme.TEXT);
        list.setFixedCellHeight(26);
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        sp.getViewport().setBackground(VRChatMonitor.Theme.SURFACE);
        panel.add(sp, BorderLayout.CENTER);

        Map<String, String> userMap = new HashMap<>();
        sBtn.addActionListener(e -> {
            String q = sf.getText().trim(); if (q.isEmpty()) return;
            lm.clear(); lm.addElement("searching...");
            new Thread(() -> {
                try {
                    JsonArray results = apiClient.searchUsers(q);
                    SwingUtilities.invokeLater(() -> {
                        lm.clear(); userMap.clear();
                        if (results.size() == 0) { lm.addElement("no results"); return; }
                        for (int i = 0; i < results.size(); i++) {
                            JsonObject u = results.get(i).getAsJsonObject();
                            String id = u.get("id").getAsString();
                            String dn = u.get("displayName").getAsString();
                            String st = u.has("state") ? u.get("state").getAsString() : "unknown";
                            String d  = dn + "  (" + st + ")";
                            lm.addElement(d); userMap.put(d, id);
                        }
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> { lm.clear(); lm.addElement("search failed: " + ex.getMessage()); });
                }
            }).start();
        });

        JButton selBtn = styledButton("select", VRChatMonitor.Theme.ACCENT);
        selBtn.setForeground(Color.WHITE);
        selBtn.addActionListener(e -> {
            String sel = list.getSelectedValue();
            if (sel != null && userMap.containsKey(sel)) {
                userIdField.setText(userMap.get(sel));
                displayNameField.setText(sel.split("  \\(")[0]);
                dlg.dispose();
            }
        });
        panel.add(selBtn, BorderLayout.SOUTH);
        dlg.add(panel);
        sf.addActionListener(e -> sBtn.doClick());
        list.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) selBtn.doClick(); }
        });
        dlg.setVisible(true);
    }

    private void addUser() {
        String uid = userIdField.getText().trim();
        String dn  = displayNameField.getText().trim();
        if (uid.isEmpty() || dn.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter both User ID and Display Name", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        for (MonitoredUser u : monitoredUsers)
            if (u.userId.equals(uid)) { JOptionPane.showMessageDialog(this, "User already monitored", "Warning", JOptionPane.WARNING_MESSAGE); return; }
        monitoredUsers.add(new MonitoredUser(uid, dn));
        refreshUserList(); saveUsers();
        log("Added " + dn + " to monitoring list");
        userIdField.setText(""); displayNameField.setText("");
    }

    private void removeUser() {
        int row = userTable.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Select a user to remove", "Warning", JOptionPane.WARNING_MESSAGE); return; }
        monitoredUsers.remove(row);
        refreshUserList(); saveUsers();
        log("Removed user from monitoring list");
    }

    private void refreshUserList() {
        SwingUtilities.invokeLater(() -> {
            tableModel.setRowCount(0);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm:ss");
            for (MonitoredUser u : monitoredUsers) {
                UserInstanceTracker t = userTrackers.get(u.userId);
                boolean tracking = t != null && t.trackInstance;
                tableModel.addRow(new Object[]{
                    u.displayName, u.userId,
                    u.lastStatus != null ? u.lastStatus : "Unknown",
                    u.lastCheck  != null ? u.lastCheck.format(fmt) : "Never",
                    tracking,
                    "instances"
                });
            }
        });
    }

    void setUserInstanceTracking(String userId, boolean enabled) {
        UserInstanceTracker tracker = userTrackers.get(userId);
        if (tracker == null) {
            if (!enabled) return;
            String dn = userId;
            for (MonitoredUser u : monitoredUsers) if (u.userId.equals(userId)) { dn = u.displayName; break; }
            tracker = new UserInstanceTracker(userId, dn);
            tracker.load();
            userTrackers.put(userId, tracker);
        }
        tracker.trackInstance = enabled;
        if (enabled) {
            if (tracker.instanceFuture == null || tracker.instanceFuture.isCancelled()) {
                final UserInstanceTracker t = tracker;
                t.instanceFuture = userInstanceScheduler.scheduleAtFixedRate(
                    () -> pollUserInstance(t), 5, 20, TimeUnit.SECONDS);
                log("Instance tracking enabled for " + tracker.displayName);
            }
        } else {
            if (tracker.instanceFuture != null) {
                tracker.instanceFuture.cancel(false);
                tracker.instanceFuture = null;
            }
            log("Instance tracking disabled for " + tracker.displayName);
        }
    }

    // Opens (or focuses) the instance history popout for the given user
    void openUserInstanceWindow(String userId) {
        UserInstanceTracker tracker = userTrackers.get(userId);
        if (tracker == null) {
            String dn = userId;
            for (MonitoredUser u : monitoredUsers) if (u.userId.equals(userId)) { dn = u.displayName; break; }
            tracker = new UserInstanceTracker(userId, dn);
            tracker.load();
            userTrackers.put(userId, tracker);
        }
        // Auto-enable tracking when opening the window if not already on
        if (!tracker.trackInstance) {
            tracker.trackInstance = true;
            final UserInstanceTracker t = tracker;
            if (t.instanceFuture == null || t.instanceFuture.isCancelled())
                t.instanceFuture = userInstanceScheduler.scheduleAtFixedRate(
                    () -> pollUserInstance(t), 5, 20, TimeUnit.SECONDS);
            refreshUserList();
            log("Instance tracking auto-enabled for " + tracker.displayName);
        }
        if (tracker.openWindow != null && tracker.openWindow.isDisplayable()) {
            tracker.openWindow.toFront();
            tracker.openWindow.requestFocus();
        } else {
            tracker.openWindow = new UserInstanceWindow(tracker, apiClient, this);
            tracker.openWindow.setVisible(true);
        }
    }

    void pollUserInstance(UserInstanceTracker tracker) {
        if (!tracker.isOnline) return;
        try {
            JsonObject u = apiClient.getUser(tracker.userId);
            if (u == null) return;

            String location = "";
            if (u.has("location") && !u.get("location").isJsonNull())
                location = u.get("location").getAsString();

            boolean nowOnline = location.startsWith("wrld_");
            if (nowOnline != tracker.isOnline) {
                tracker.isOnline = nowOnline;
                log(tracker.displayName + " instance tracker: " + (nowOnline ? "online" : "offline"));
                if (tracker.openWindow != null && tracker.openWindow.isDisplayable())
                    SwingUtilities.invokeLater(() -> tracker.openWindow.updateStatus(nowOnline));
            }
            if (!nowOnline) return;

            // Route through the shared handler — dedup means WS events are a no-op here
            handleFriendLocationUpdate(tracker.userId, location);

        } catch (Exception e) {
            log("User instance poll error (" + tracker.displayName + "): " + e.getMessage());
        }
    }

    // Called from checkUsers so tracker is kept in sync with monitored status
    void notifyUserStatus(String userId, String status) {
        UserInstanceTracker tracker = userTrackers.get(userId);
        if (tracker == null) return;
        boolean nowOnline = "online".equals(status);
        if (nowOnline != tracker.isOnline) {
            tracker.isOnline = nowOnline;
            if (tracker.openWindow != null && tracker.openWindow.isDisplayable())
                SwingUtilities.invokeLater(() -> tracker.openWindow.updateStatus(nowOnline));
        }
    }

    // ── Button renderer / editor for the history column ───────────────────────

    class HistoryButtonRenderer extends DefaultTableCellRenderer {
        private final JButton btn = makeBtn();
        private JButton makeBtn() {
            JButton b = new JButton("instances");
            b.setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
            b.setBackground(VRChatMonitor.Theme.SURFACE2);
            b.setForeground(VRChatMonitor.Theme.ACCENT);
            b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
            b.setCursor(new Cursor(Cursor.HAND_CURSOR));
            b.setOpaque(true);
            return b;
        }
        @Override public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
            btn.setBackground(isSelected ? VRChatMonitor.Theme.ACCENT_DIM : VRChatMonitor.Theme.SURFACE2);
            return btn;
        }
    }

    class HistoryButtonEditor extends DefaultCellEditor {
        private final JButton btn;
        private String userId;
        HistoryButtonEditor(JCheckBox cb) {
            super(cb);
            btn = new JButton("instances");
            btn.setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
            btn.setBackground(VRChatMonitor.Theme.SURFACE2);
            btn.setForeground(VRChatMonitor.Theme.ACCENT);
            btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
            btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
            btn.setOpaque(true);
            btn.addActionListener(e -> {
                fireEditingStopped();
                openUserInstanceWindow(userId);
            });
        }
        @Override public Component getTableCellEditorComponent(
                JTable table, Object value, boolean isSelected, int row, int col) {
            if (row >= 0 && row < monitoredUsers.size())
                userId = monitoredUsers.get(row).userId;
            btn.setBackground(VRChatMonitor.Theme.ACCENT_DIM);
            return btn;
        }
        @Override public Object getCellEditorValue() { return "instances"; }
    }

    // ── WebSocket pipeline ──────────────────────────────────────────────────

    // Returns true if userId is in the monitored users list
    private boolean isMonitoredUser(String userId) {
        for (MonitoredUser u : monitoredUsers)
            if (u.userId.equals(userId)) return true;
        return false;
    }

    private void startPipeline() {
        pipeline = new VRChatPipeline(apiClient, new VRChatPipeline.PipelineListener() {
            @Override public void onConnected() {
                pipelineConnected = true;
                SwingUtilities.invokeLater(() -> {
                    pipelineStatusLabel.setText("● ws: live");
                    pipelineStatusLabel.setForeground(VRChatMonitor.Theme.DOT_ONLINE);
                });
            }
            @Override public void onDisconnected(String reason) {
                pipelineConnected = false;
                SwingUtilities.invokeLater(() -> {
                    pipelineStatusLabel.setText("● ws: reconnecting");
                    pipelineStatusLabel.setForeground(VRChatMonitor.Theme.WARNING);
                });
                // Reconnect after 10s on a background thread
                userInstanceScheduler.schedule(() -> {
                    if (!Thread.currentThread().isInterrupted())
                        pipeline.connect();
                }, 10, TimeUnit.SECONDS);
            }
            @Override public void onFriendLocation(String userId, String location) {
                if (!isMonitoredUser(userId)) return;
                log("[ws] friend-location: " + userId + " → " + location);
                handleFriendLocationUpdate(userId, location);
            }
            @Override public void onFriendOnline(String userId, String location) {
                if (!isMonitoredUser(userId)) return;
                log("[ws] friend-online: " + userId);
                // Update monitor status
                for (MonitoredUser u : monitoredUsers) {
                    if (u.userId.equals(userId)) {
                        u.lastStatus = "online";
                        u.lastCheck  = LocalDateTime.now();
                        notifyUserStatus(userId, "online");
                        refreshUserList();
                        break;
                    }
                }
                if (location != null && !location.isEmpty())
                    handleFriendLocationUpdate(userId, location);
            }
            @Override public void onFriendOffline(String userId) {
                if (!isMonitoredUser(userId)) return;
                log("[ws] friend-offline: " + userId);
                for (MonitoredUser u : monitoredUsers) {
                    if (u.userId.equals(userId)) {
                        u.lastStatus = "offline";
                        u.lastCheck  = LocalDateTime.now();
                        notifyUserStatus(userId, "offline");
                        refreshUserList();
                        break;
                    }
                }
            }
            @Override public void onLog(String message) { log(message); }
        });
        pipeline.connect();
    }

    /**
     * Shared entry point for both WebSocket push events and poll-based discovery.
     * Parses the VRChat location string and records a new InstanceRecord if unseen.
     * The seenKeys set ensures the poll fallback is a no-op when WS already caught it.
     */
    void handleFriendLocationUpdate(String userId, String location) {
        UserInstanceTracker tracker = userTrackers.get(userId);
        if (tracker == null || !tracker.trackInstance) return;
        if (location == null || !location.startsWith("wrld_")) return;

        String wId = null, iId = null;
        int colon = location.indexOf(':');
        if (colon > 0) {
            wId = location.substring(0, colon);
            String after = location.substring(colon + 1);
            int tilde = after.indexOf('~');
            iId = tilde > 0 ? after.substring(0, tilde) : after;
        } else {
            wId = location;
        }
        if (wId == null || wId.isEmpty()) return;
        if (iId == null || iId.isEmpty()) iId = "unknown";

        String key = wId + "|" + iId;
        if (tracker.seenKeys.contains(key)) return;

        tracker.seenKeys.add(key);
        tracker.isOnline = true;
        InstanceRecord rec = new InstanceRecord(wId, iId, pipelineConnected);
        synchronized (tracker.history) { tracker.history.add(0, rec); }

        log((pipelineConnected ? "[ws] " : "[poll] ") + "new instance for " + tracker.displayName + ": " + wId + " / " + iId);
        tracker.save();
        if (tracker.openWindow != null && tracker.openWindow.isDisplayable())
            SwingUtilities.invokeLater(() -> tracker.openWindow.refreshLog());
    }

    private void checkUsers() {
        for (int i = 0; i < monitoredUsers.size(); i++) {
            MonitoredUser user = monitoredUsers.get(i);
            try {
                JsonObject vrc      = apiClient.getUser(user.userId);
                String currentState = vrc.get("state").getAsString();
                user.vrchatUsername = vrc.get("displayName").getAsString();

                String prev = user.lastStatus;
                boolean wasOfflineOrUnknown = prev == null || prev.equals("offline");
                boolean wasActive           = "active".equals(prev);

                if (wasOfflineOrUnknown && "active".equals(currentState)) {
                    sendNotification(user.displayName + " is Active", user.displayName + " is now active on VRChat (website/app).");
                    log(user.displayName + " is now active (not yet in-game).");
                } else if (wasOfflineOrUnknown && "online".equals(currentState)) {
                    sendNotification(user.displayName + " is In-Game!", user.displayName + " just launched VRChat and is in-game.");
                    log(user.displayName + " came online in-game!");
                } else if (wasActive && "online".equals(currentState)) {
                    sendNotification(user.displayName + " Entered VRChat!", user.displayName + " went from active \u2192 in-game.");
                    log(user.displayName + " moved from active to in-game.");
                }

                user.lastStatus = currentState;
                user.lastCheck  = LocalDateTime.now();
                notifyUserStatus(user.userId, currentState);
                refreshUserList();
            } catch (Exception e) {
                log("Error checking " + user.displayName + ": " + e.getMessage());
            }
            if (i < monitoredUsers.size() - 1)
                try { Thread.sleep(userCheckDelay * 1000L); } catch (InterruptedException ex) { break; }
        }
    }

    private void manualCheck() { log("Manual check triggered..."); new Thread(this::checkUsers).start(); }

    private void startMonitoring() {
        if (!isMonitoring) {
            isMonitoring = true;
            int iv = (Integer) intervalSpinner.getValue();
            scheduler.scheduleAtFixedRate(this::checkUsers, 0, iv, TimeUnit.SECONDS);
            log("Monitoring started (every " + iv + "s)");
        }
    }

    private void restartMonitoring(int newInterval) {
        if (isMonitoring) {
            scheduler.shutdown();
            scheduler = Executors.newScheduledThreadPool(1);
            scheduler.scheduleAtFixedRate(this::checkUsers, 0, newInterval, TimeUnit.SECONDS);
            log("Check interval updated to " + newInterval + "s");
        }
    }

    // ── Notifications ─────────────────────────────────────────────────────────

    private void sendNotification(String title, String message) {
        try {
            String os = System.getProperty("os.name").toLowerCase();
            if      (os.contains("win")) sendWindowsToast(title, message);
            else if (os.contains("mac")) sendMacNotification(title, message);
            else                         sendLinuxNotification(title, message);
        } catch (Exception e) {
            if (SystemTray.isSupported() && trayIcon != null)
                trayIcon.displayMessage(title, message, TrayIcon.MessageType.INFO);
        }
    }

    private void sendWindowsToast(String title, String message) throws Exception {
        String st = title.replace("'", "''"), sm = message.replace("'", "''");
        String ps = String.join(" ; ",
            "[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType=WindowsRuntime] | Out-Null",
            "$template = [Windows.UI.Notifications.ToastNotificationManager]::GetTemplateContent([Windows.UI.Notifications.ToastTemplateType]::ToastText02)",
            "$xml = [xml]$template.GetXml()", "$nodes = $xml.GetElementsByTagName('text')",
            "$nodes[0].AppendChild($xml.CreateTextNode('" + st + "')) | Out-Null",
            "$nodes[1].AppendChild($xml.CreateTextNode('" + sm + "')) | Out-Null",
            "$xDoc = New-Object Windows.Data.Xml.Dom.XmlDocument", "$xDoc.LoadXml($xml.OuterXml)",
            "$toast = [Windows.UI.Notifications.ToastNotification]::new($xDoc)",
            "[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier('VRChat Monitor').Show($toast)");
        new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", ps)
            .redirectErrorStream(true).start().waitFor();
    }

    private void sendMacNotification(String title, String message) throws Exception {
        new ProcessBuilder("osascript", "-e",
            "display notification \"" + message.replace("\"","\\\"") + "\" with title \"" + title.replace("\"","\\\"") + "\"")
            .redirectErrorStream(true).start().waitFor();
    }

    private void sendLinuxNotification(String title, String message) throws Exception {
        new ProcessBuilder("notify-send", "--app-name=VRChat Monitor", "--icon=dialog-information", title, message)
            .redirectErrorStream(true).start().waitFor();
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    private void saveSelfInstanceHistory() {
        try {
            JsonArray arr = new JsonArray();
            synchronized (instanceHistory) {
                for (InstanceRecord r : instanceHistory) arr.add(r.toJson());
            }
            Files.writeString(selfInstanceFile,
                new GsonBuilder().setPrettyPrinting().create().toJson(arr));
        } catch (Exception e) { log("Failed to save self instance history: " + e.getMessage()); }
    }

    private void loadSelfInstanceHistory() {
        try {
            if (!Files.exists(selfInstanceFile)) return;
            JsonArray arr = new Gson().fromJson(Files.readString(selfInstanceFile), JsonArray.class);
            for (int i = 0; i < arr.size(); i++) {
                InstanceRecord r = InstanceRecord.fromJson(arr.get(i).getAsJsonObject());
                instanceHistory.add(r);
                seenInstanceKeys.add(r.worldId + "|" + r.instanceId);
            }
            log("Loaded " + instanceHistory.size() + " self instance records.");
            SwingUtilities.invokeLater(this::refreshInstanceLog);
        } catch (Exception e) { log("Failed to load self instance history: " + e.getMessage()); }
    }

    private void saveUsers() {
        try {
            JsonArray arr = new JsonArray();
            for (MonitoredUser u : monitoredUsers) {
                JsonObject o = new JsonObject();
                o.addProperty("user_id", u.userId); o.addProperty("display_name", u.displayName); arr.add(o);
            }
            Files.writeString(usersFile, new GsonBuilder().setPrettyPrinting().create().toJson(arr));
        } catch (Exception e) { log("Failed to save users: " + e.getMessage()); }
    }

    private void loadUsers() {
        try {
            if (!Files.exists(usersFile)) return;
            JsonArray arr = new Gson().fromJson(Files.readString(usersFile), JsonArray.class);
            for (int i = 0; i < arr.size(); i++) {
                JsonObject o = arr.get(i).getAsJsonObject();
                monitoredUsers.add(new MonitoredUser(o.get("user_id").getAsString(), o.get("display_name").getAsString()));
            }
            refreshUserList();
            log("Loaded " + monitoredUsers.size() + " users from file");
        } catch (Exception e) { log("Failed to load users: " + e.getMessage()); }
    }

    // ── System tray ───────────────────────────────────────────────────────────

    private void setupSystemTray() {
        if (!SystemTray.isSupported()) { log("system tray not supported"); return; }
        try {
            int sz = 16;
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(sz, sz, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(VRChatMonitor.Theme.ACCENT);
            g.fillOval(2, 2, sz - 4, sz - 4);
            g.dispose();

            PopupMenu popup = new PopupMenu();
            MenuItem show = new MenuItem("show window");
            show.addActionListener(e -> { setVisible(true); setState(Frame.NORMAL); });
            popup.add(show);
            MenuItem exit = new MenuItem("exit");
            exit.addActionListener(e -> { isMonitoring = false; scheduler.shutdown(); instanceScheduler.shutdown(); userInstanceScheduler.shutdown(); if (pipeline != null) pipeline.disconnect(); System.exit(0); });
            popup.add(exit);

            trayIcon = new TrayIcon(img, "vrchat-monitor", popup);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> { setVisible(true); setState(Frame.NORMAL); toFront(); });
            trayIcon.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) { setVisible(true); setState(Frame.NORMAL); toFront(); }
                }
            });
            SystemTray.getSystemTray().add(trayIcon);
            log("system tray icon ready");
        } catch (Exception e) { log("failed to setup system tray: " + e.getMessage()); }
    }

    private void minimizeToTray() {
        if (trayIcon != null) { setVisible(false); log("minimized to tray"); }
        else setState(Frame.ICONIFIED);
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Per-user instance popout window
// ─────────────────────────────────────────────────────────────────────────────

class UserInstanceWindow extends JFrame {
    private final UserInstanceTracker tracker;
    private final VRChatAPIClient     apiClient;
    private final MainWindow          parent;

    private JTextPane instanceLogPane;
    private JLabel    statusLabel;
    private JLabel    checkCountLabel;
    private int       checkCount = 0;

    UserInstanceWindow(UserInstanceTracker tracker, VRChatAPIClient apiClient, MainWindow parent) {
        this.tracker   = tracker;
        this.apiClient = apiClient;
        this.parent    = parent;
        setupUI();
    }

    private void setupUI() {
        setTitle("instances  ·  " + tracker.displayName);
        setSize(700, 520);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setLocationRelativeTo(parent);
        getContentPane().setBackground(VRChatMonitor.Theme.BG);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        root.setBackground(VRChatMonitor.Theme.BG);

        // Controls bar
        JPanel controls = new JPanel();
        controls.setBackground(VRChatMonitor.Theme.SURFACE);
        controls.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true),
            BorderFactory.createEmptyBorder(6, 12, 6, 12)));
        controls.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 0));

        JLabel userLbl = new JLabel(tracker.displayName);
        userLbl.setFont(VRChatMonitor.uiFont(Font.BOLD, 13));
        userLbl.setForeground(VRChatMonitor.Theme.ACCENT);
        controls.add(userLbl);

        controls.add(Box.createHorizontalStrut(16));

        statusLabel = new JLabel(tracker.isOnline ? "● online" : "● offline");
        statusLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        statusLabel.setForeground(tracker.isOnline ? VRChatMonitor.Theme.DOT_ONLINE : VRChatMonitor.Theme.DOT_OFFLINE);
        controls.add(statusLabel);

        controls.add(Box.createHorizontalStrut(16));

        checkCountLabel = new JLabel("checks: 0");
        checkCountLabel.setFont(VRChatMonitor.createFont(Font.PLAIN, 11));
        checkCountLabel.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        controls.add(checkCountLabel);

        controls.add(Box.createHorizontalStrut(16));

        JButton clearBtn = new JButton("clear");
        clearBtn.setFont(VRChatMonitor.uiFont(Font.PLAIN, 11));
        clearBtn.setBackground(VRChatMonitor.Theme.SURFACE2);
        clearBtn.setForeground(VRChatMonitor.Theme.ERROR);
        clearBtn.addActionListener(e -> clearLog());
        controls.add(clearBtn);

        root.add(controls, BorderLayout.NORTH);

        instanceLogPane = new JTextPane();
        instanceLogPane.setEditable(false);
        instanceLogPane.setContentType("text/html");
        instanceLogPane.setBackground(VRChatMonitor.Theme.SURFACE);
        instanceLogPane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        instanceLogPane.setText(buildHtml());
        instanceLogPane.addHyperlinkListener(ev -> {
            if (ev.getEventType() == javax.swing.event.HyperlinkEvent.EventType.ACTIVATED) {
                try { Desktop.getDesktop().browse(ev.getURL().toURI()); }
                catch (Exception ex) { /* ignore */ }
            }
        });

        JScrollPane scroll = new JScrollPane(instanceLogPane);
        scroll.setBorder(BorderFactory.createLineBorder(VRChatMonitor.Theme.BORDER, 1, true));
        scroll.getViewport().setBackground(VRChatMonitor.Theme.SURFACE);
        root.add(scroll, BorderLayout.CENTER);

        JLabel info = new JLabel("  polls /users/" + tracker.userId + " every 20s while online · click world id to launch");
        info.setFont(VRChatMonitor.createFont(Font.PLAIN, 10));
        info.setForeground(VRChatMonitor.Theme.TEXT_FAINT);
        info.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        root.add(info, BorderLayout.SOUTH);

        add(root);
    }

    void updateStatus(boolean online) {
        statusLabel.setText(online ? "● online" : "● offline");
        statusLabel.setForeground(online ? VRChatMonitor.Theme.DOT_ONLINE : VRChatMonitor.Theme.DOT_OFFLINE);
    }

    void refreshLog() {
        checkCount++;
        checkCountLabel.setText("checks: " + checkCount);
        instanceLogPane.setText(buildHtml());
        instanceLogPane.setCaretPosition(0);
    }

    private void clearLog() {
        synchronized (tracker.history) { tracker.history.clear(); }
        tracker.seenKeys.clear();
        tracker.save();
        instanceLogPane.setText(buildHtml());
        instanceLogPane.setCaretPosition(0);
    }

    private String buildHtml() {
        String bg      = hex(VRChatMonitor.Theme.SURFACE);
        String fgSec   = hex(VRChatMonitor.Theme.TEXT_DIM);
        String linkCol = hex(VRChatMonitor.Theme.ACCENT);
        String headerBg= hex(VRChatMonitor.Theme.SURFACE2);
        String fg      = hex(VRChatMonitor.Theme.TEXT);
        String dotCol  = hex(VRChatMonitor.Theme.DOT_ONLINE);

        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:Consolas,monospace;font-size:13px;")
          .append("background-color:").append(bg).append(";color:").append(fg).append(";margin:10px;'>");

        List<InstanceRecord> snap;
        synchronized (tracker.history) { snap = new ArrayList<>(tracker.history); }

        if (snap.isEmpty()) {
            sb.append("<p style='color:").append(fgSec).append(";'>")
              .append("No instances logged yet. Instances are recorded every 20 seconds while ")
              .append(tracker.displayName).append(" is online in VRChat.")
              .append("</p>");
        } else {
            sb.append("<table cellspacing='0' cellpadding='6' width='100%'>")
              .append("<tr style='background-color:").append(headerBg).append(";'>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>#</th>")
              .append("<th align='left' style='width:16px;'></th>")
              .append("<th align='left'>World ID</th>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>Instance ID</th>")
              .append("<th align='left' style='color:").append(fgSec).append(";'>Logged</th>")
              .append("</tr>");
            for (int i = 0; i < snap.size(); i++) {
                InstanceRecord r = snap.get(i);
                String rowBg  = (i % 2 == 0) ? bg : headerBg;
                String url    = r.launchUrl();
                String dot    = r.fromWebSocket ? "<span style='color:" + dotCol + ";'>&#9679;</span>" : "";
                sb.append("<tr style='background-color:").append(rowBg).append(";'>")
                  .append("<td style='color:").append(fgSec).append(";'>").append(i + 1).append("</td>")
                  .append("<td>").append(dot).append("</td>")
                  .append("<td style='font-size:11px;'><a href='").append(url).append("' style='color:").append(linkCol).append(";text-decoration:none;'>").append(r.worldId).append("</a></td>")
                  .append("<td style='color:").append(fgSec).append(";font-size:11px;'>").append(r.instanceId).append("</td>")
                  .append("<td style='color:").append(fgSec).append(";white-space:nowrap;'>").append(timeAgo(r.seenAt)).append("</td>")
                  .append("</tr>");
            }
            sb.append("</table>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private static String timeAgo(LocalDateTime then) {
        long secs = java.time.Duration.between(then, LocalDateTime.now()).getSeconds();
        if (secs < 5)    return "just now";
        if (secs < 60)   return secs + " seconds ago";
        if (secs < 3600) { long m = secs / 60; return m + " minute" + (m == 1 ? "" : "s") + " ago"; }
        long h = secs / 3600; return h + " hour" + (h == 1 ? "" : "s") + " ago";
    }
}

interface LoginSuccessCallback {
    void onLoginSuccess(VRChatAPIClient apiClient, String authCookie);
}
