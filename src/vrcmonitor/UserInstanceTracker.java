package vrcmonitor;

import java.util.concurrent.ScheduledFuture;

/** Everything we track for one friend's instance history: the log, polling task and popout window. */
final class UserInstanceTracker {
    final String userId;
    final String displayName;
    final InstanceHistory history;

    /** Whether this friend is currently in-game (driven by status updates). */
    volatile boolean online;
    /** Whether the user ticked "track" for this friend. */
    volatile boolean tracking;
    /** The periodic fallback poll while tracking; null when not tracking. */
    ScheduledFuture<?> pollTask;
    /** The popout window, if one is open. Only touched on the Swing thread. */
    UserInstanceWindow window;

    UserInstanceTracker(String userId, String displayName) {
        this.userId      = userId;
        this.displayName = displayName;
        this.history     = new InstanceHistory(AppPaths.userInstances(userId));
    }
}
