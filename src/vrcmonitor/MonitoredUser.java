package vrcmonitor;

import java.time.LocalDateTime;

/** A friend the user asked us to watch, plus the last status we saw for them. */
final class MonitoredUser {
    final String userId;
    final String displayName;
    /** "online" (in-game), "active" (website/app only), "offline", or null if not checked yet. */
    volatile String lastStatus;
    volatile LocalDateTime lastCheck;

    MonitoredUser(String userId, String displayName) {
        this.userId      = userId;
        this.displayName = displayName;
    }
}
