package vrcmonitor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;

/** Where the app keeps its files: {@code ~/VRChatMonitor/}. */
final class AppPaths {
    private AppPaths() {}

    static final Path DIR            = Paths.get(System.getProperty("user.home"), "VRChatMonitor");
    static final Path CREDENTIALS    = DIR.resolve("vrchat_credentials.json");
    static final Path AUTH           = DIR.resolve("vrchat_auth.json");
    static final Path USERS          = DIR.resolve("monitored_users.json");
    static final Path SELF_INSTANCES = DIR.resolve("self_instances.json");
    static final Path SETTINGS       = DIR.resolve("settings.json");

    static Path userInstances(String userId) {
        return DIR.resolve("user_instances_" + userId.replaceAll("[^a-zA-Z0-9_-]", "") + ".json");
    }

    static void write(Path file, String content) throws IOException {
        Files.createDirectories(DIR);
        Files.writeString(file, content);
    }

    /** Like {@link #write} but restricts the file to the current user where the OS supports it. */
    static void writePrivate(Path file, String content) throws IOException {
        write(file, content);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows: no POSIX permissions, the user profile ACLs already apply
        }
    }
}
