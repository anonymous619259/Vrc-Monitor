package vrcmonitor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sign-in screen. Resumes a saved session if one is still valid, otherwise asks
 * for username + password (and a 2FA code when VRChat requires one).
 */
final class LoginWindow extends JFrame {

    interface Listener {
        /** Called on the Swing thread once a working session exists. */
        void onLoginSuccess(VRChatApiClient api);
    }

    private final VRChatApiClient api = new VRChatApiClient();
    private final Listener listener;
    private final AtomicBoolean finished = new AtomicBoolean(false);

    private JTextField usernameField;
    private JPasswordField passwordField;
    private JButton loginButton;
    private JLabel statusLabel;
    private JTextArea logArea;

    LoginWindow(Listener listener) {
        this.listener = listener;
        buildUI();
        loadUsername();

        Thread t = new Thread(this::trySavedSession, "saved-session");
        t.setDaemon(true);
        t.start();
    }

    // ── UI ───────────────────────────────────────────────────────────────────

    private void buildUI() {
        setTitle("vrchat-monitor");
        setSize(400, 580);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);
        setLocationRelativeTo(null);
        getContentPane().setBackground(Theme.BG);

        Glass.Backdrop main = new Glass.Backdrop(this);
        main.setLayout(new BoxLayout(main, BoxLayout.Y_AXIS));
        main.setBorder(BorderFactory.createEmptyBorder(36, 36, 24, 36));
        main.setBackground(Theme.BG);

        JLabel title = new JLabel("vrchat-monitor");
        title.setFont(Theme.mono(Font.BOLD, 22));
        title.setForeground(Theme.ACCENT);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(title);

        JLabel sub = new JLabel("status tracker  v" + VRChatMonitor.version());
        sub.setFont(Theme.mono(Font.PLAIN, 11));
        sub.setForeground(Theme.TEXT_DIM);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(sub);
        main.add(Box.createVerticalStrut(32));

        usernameField = new JTextField();
        passwordField = new JPasswordField();
        main.add(fieldPanel("username", usernameField));
        main.add(Box.createVerticalStrut(12));
        main.add(fieldPanel("password", passwordField));
        main.add(Box.createVerticalStrut(20));

        loginButton = Ui.primary("sign in");
        loginButton.setFont(Theme.ui(Font.PLAIN, 13));
        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        loginButton.addActionListener(e -> performLogin());
        main.add(loginButton);
        main.add(Box.createVerticalStrut(10));

        statusLabel = new JLabel("ready");
        statusLabel.setFont(Theme.mono(Font.PLAIN, 11));
        statusLabel.setForeground(Theme.TEXT_FAINT);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(statusLabel);
        main.add(Box.createVerticalStrut(20));

        logArea = new JTextArea(10, 30);
        logArea.setEditable(false);
        logArea.setFont(Theme.mono(Font.PLAIN, 11));
        logArea.setOpaque(false);
        logArea.setForeground(Theme.TEXT_DIM);
        logArea.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        logArea.setLineWrap(true);
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setOpaque(false);
        Ui.RoundedPanel logCard = new Ui.RoundedPanel(12);
        logCard.setLayout(new java.awt.BorderLayout());
        logCard.add(scroll, java.awt.BorderLayout.CENTER);
        logCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        main.add(logCard);

        setContentPane(main);
        passwordField.addActionListener(e -> performLogin());
        usernameField.addActionListener(e -> passwordField.requestFocus());
    }

    private JPanel fieldPanel(String labelText, JTextField field) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(labelText);
        label.setFont(Theme.mono(Font.PLAIN, 11));
        label.setForeground(Theme.TEXT_DIM);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label);
        p.add(Box.createVerticalStrut(4));

        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        field.setFont(Theme.ui(Font.PLAIN, 13));
        field.setOpaque(false);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(field);
        return p;
    }

    private void log(String msg) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(msg + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void setStatus(String text) {
        SwingUtilities.invokeLater(() -> statusLabel.setText(text));
    }

    // ── Saved data ───────────────────────────────────────────────────────────

    /** Pre-fills the username. Only the username is stored; the password is never written to disk. */
    private void loadUsername() {
        try {
            if (!Files.exists(AppPaths.CREDENTIALS)) return;
            JsonObject saved = Json.GSON.fromJson(Files.readString(AppPaths.CREDENTIALS), JsonObject.class);
            String username = Json.str(saved, "username");
            if (username != null) usernameField.setText(username);
            if (saved.has("password")) saveUsername(username != null ? username : ""); // scrub the old plaintext password
        } catch (Exception e) {
            log("Could not read saved username: " + e.getMessage());
        }
    }

    private void saveUsername(String username) {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("username", username);
            AppPaths.writePrivate(AppPaths.CREDENTIALS, Json.PRETTY.toJson(o));
        } catch (Exception e) {
            log("Could not save username: " + e.getMessage());
        }
    }

    private void saveAuthToken() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("auth", api.getAuthToken());
            AppPaths.writePrivate(AppPaths.AUTH, Json.PRETTY.toJson(o));
        } catch (Exception e) {
            log("Could not save session: " + e.getMessage());
        }
    }

    private String loadAuthToken() {
        try {
            if (!Files.exists(AppPaths.AUTH)) return null;
            return Json.str(Json.GSON.fromJson(Files.readString(AppPaths.AUTH), JsonObject.class), "auth");
        } catch (Exception e) {
            return null;
        }
    }

    // ── Sign-in flow ─────────────────────────────────────────────────────────

    private void trySavedSession() {
        String token = loadAuthToken();
        if (token == null || token.isEmpty()) return;
        setStatus("trying saved session...");
        try {
            api.setAuthToken(token);
            JsonObject me = api.getSelf();
            log("Resumed saved session as " + Json.str(me, "displayName", "?"));
            finishLogin();
        } catch (ApiException e) {
            log(e.isAuthError() ? "Saved session expired, please sign in" : "Saved session check failed: " + e.getMessage());
            setStatus("ready");
        } catch (Exception e) {
            log("Could not check saved session: " + e.getMessage());
            setStatus("ready");
        }
    }

    private void performLogin() {
        String user = usernameField.getText().trim();
        String pass = new String(passwordField.getPassword());
        if (user.isEmpty() || pass.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter username and password", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        loginButton.setEnabled(false);
        statusLabel.setText("signing in...");

        Thread t = new Thread(() -> {
            try {
                log("Signing in...");
                JsonObject resp = api.login(user, pass);
                if (resp.has("requiresTwoFactorAuth")) {
                    JsonArray methods = resp.getAsJsonArray("requiresTwoFactorAuth");
                    SwingUtilities.invokeLater(() -> { statusLabel.setText("2FA required"); ask2FA(methods); });
                } else {
                    finishLogin();
                }
            } catch (Exception e) {
                fail("Login failed: " + e.getMessage());
            }
        }, "login");
        t.setDaemon(true);
        t.start();
    }

    private void ask2FA(JsonArray methods) {
        String[] types  = new String[methods.size()];
        String[] labels = new String[methods.size()];
        for (int i = 0; i < types.length; i++) {
            types[i]  = methods.get(i).getAsString();
            labels[i] = label2FA(types[i]);
        }

        int choice = JOptionPane.showOptionDialog(this, "Select 2FA method:", "Two-Factor Authentication",
            JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, labels, labels[0]);
        if (choice < 0) { loginButton.setEnabled(true); statusLabel.setText("ready"); return; }

        String code = JOptionPane.showInputDialog(this, "Enter " + labels[choice].toLowerCase() + ":");
        if (code == null || code.trim().isEmpty()) { loginButton.setEnabled(true); statusLabel.setText("ready"); return; }

        String type = types[choice];
        Thread t = new Thread(() -> {
            try {
                log("Verifying code...");
                api.verify2FA(code.trim(), type);
                finishLogin();
            } catch (Exception e) {
                fail("2FA failed: " + e.getMessage());
            }
        }, "verify-2fa");
        t.setDaemon(true);
        t.start();
    }

    private static String label2FA(String type) {
        switch (type) {
            case "totp":     return "Authenticator app";
            case "emailOtp": return "Email code";
            case "otp":      return "Recovery code";
            default:         return type;
        }
    }

    private void fail(String message) {
        log(message);
        SwingUtilities.invokeLater(() -> {
            statusLabel.setText("sign-in failed");
            loginButton.setEnabled(true);
            JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
        });
    }

    /** Persists the session and hands over to the main window. Safe to call more than once. */
    private void finishLogin() {
        if (!finished.compareAndSet(false, true)) return;
        log("Signed in");
        saveAuthToken();
        SwingUtilities.invokeLater(() -> {
            String username = usernameField.getText().trim();
            if (!username.isEmpty()) saveUsername(username);
            setVisible(false); // keep this window out of the main window's glass snapshot (it stays displayable until dispose)
            try { Thread.sleep(150); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            listener.onLoginSuccess(api); // creates the main window first, so the app never has zero windows
            dispose();
        });
    }
}
