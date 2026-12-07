package vrcmonitor;

import com.google.gson.JsonArray;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A newest-first list of {@link InstanceRecord}s that ignores duplicates and
 * persists itself to a JSON file. Thread-safe.
 */
final class InstanceHistory {
    private final Path file;
    private final List<InstanceRecord> records = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();

    InstanceHistory(Path file) { this.file = file; }

    /** Adds the record (as the newest) unless that world/instance pair was already seen. */
    synchronized boolean add(InstanceRecord r) {
        if (!seen.add(r.key())) return false;
        records.add(0, r);
        save();
        return true;
    }

    synchronized List<InstanceRecord> snapshot() { return new ArrayList<>(records); }

    /** The most recently added record, or null when empty. */
    synchronized InstanceRecord latest() { return records.isEmpty() ? null : records.get(0); }

    synchronized int size() { return records.size(); }

    synchronized void clear() {
        records.clear();
        seen.clear();
        save();
    }

    /** Loads the saved file, if any. Returns the number of records loaded. */
    synchronized int load() {
        try {
            if (!Files.exists(file)) return 0;
            JsonArray arr = Json.GSON.fromJson(Files.readString(file), JsonArray.class);
            if (arr == null) return 0;
            for (int i = 0; i < arr.size(); i++) {
                InstanceRecord r = InstanceRecord.fromJson(arr.get(i).getAsJsonObject());
                records.add(r);
                seen.add(r.key());
            }
        } catch (Exception e) {
            System.err.println("Could not load " + file + ": " + e);
        }
        return records.size();
    }

    private void save() {
        try {
            JsonArray arr = new JsonArray();
            for (InstanceRecord r : records) arr.add(r.toJson());
            AppPaths.write(file, Json.PRETTY.toJson(arr));
        } catch (Exception e) {
            System.err.println("Could not save " + file + ": " + e);
        }
    }
}
