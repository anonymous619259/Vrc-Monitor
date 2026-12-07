package vrcmonitor;

import java.nio.file.Files;

/** User-adjustable options, saved to {@code ~/VRChatMonitor/settings.json}. */
final class Settings {
    /** Seconds between sweeps of the friend list. */
    volatile int userInterval = 60;
    /** Seconds to wait between two friends inside one sweep. */
    volatile int userGap = 1;
    /** Seconds between checks of your own presence / instance. */
    volatile int selfInterval = 20;
    /** Whether to show desktop notifications when a friend comes online. */
    volatile boolean notifications = true;

    static Settings load() {
        Settings s = null;
        try {
            if (Files.exists(AppPaths.SETTINGS))
                s = Json.GSON.fromJson(Files.readString(AppPaths.SETTINGS), Settings.class);
        } catch (Exception e) {
            System.err.println("Could not read settings: " + e);
        }
        if (s == null) s = new Settings();
        s.userInterval = clamp(s.userInterval, 30, 3600);
        s.userGap      = clamp(s.userGap, 0, 30);
        s.selfInterval = clamp(s.selfInterval, 10, 3600);
        return s;
    }

    void save() {
        try {
            AppPaths.write(AppPaths.SETTINGS, Json.PRETTY.toJson(this));
        } catch (Exception e) {
            System.err.println("Could not save settings: " + e);
        }
    }

    private static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}
