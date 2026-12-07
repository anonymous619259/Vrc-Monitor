package vrcmonitor;

import javax.swing.SwingUtilities;

/** Entry point: shows the login window, which hands over to the main window on success. */
public final class VRChatMonitor {
    private VRChatMonitor() {}

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            showLogin();
        });
    }

    /** Opens the login window. Also used to sign in again after a session expires. */
    static void showLogin() {
        new LoginWindow(api -> new MainWindow(api, VRChatMonitor::showLogin).setVisible(true)).setVisible(true);
    }

    /** The build version (from the jar manifest), or "dev" when running from classes. */
    static String version() {
        String v = VRChatMonitor.class.getPackage().getImplementationVersion();
        return v != null ? v : "dev";
    }
}
