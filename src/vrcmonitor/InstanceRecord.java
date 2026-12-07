package vrcmonitor;

import com.google.gson.JsonObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** One world instance that someone was seen in. */
final class InstanceRecord {
    final String worldId;
    final String instanceId;
    final LocalDateTime seenAt;
    /** True when discovered through the live WebSocket feed rather than by polling. */
    final boolean fromWebSocket;

    InstanceRecord(String worldId, String instanceId, boolean fromWebSocket) {
        this(worldId, instanceId, LocalDateTime.now(), fromWebSocket);
    }

    InstanceRecord(String worldId, String instanceId, LocalDateTime seenAt, boolean fromWebSocket) {
        this.worldId       = worldId;
        this.instanceId    = instanceId;
        this.seenAt        = seenAt;
        this.fromWebSocket = fromWebSocket;
    }

    /** Identity used for de-duplication. */
    String key() { return worldId + "|" + instanceId; }

    /** Link that opens the instance in the VRChat launcher page. */
    String launchUrl() {
        return "https://vrchat.com/home/launch?worldId=" + enc(worldId) + "&instanceId=" + enc(instanceId);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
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
        LocalDateTime t = LocalDateTime.parse(o.get("seenAt").getAsString(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        boolean ws = o.has("fromWebSocket") && o.get("fromWebSocket").getAsBoolean();
        return new InstanceRecord(o.get("worldId").getAsString(), o.get("instanceId").getAsString(), t, ws);
    }
}
