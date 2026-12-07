package vrcmonitor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Live friend events from {@code wss://pipeline.vrchat.cloud}. Reconnects by
 * itself after a drop, unless the server rejects our auth token.
 */
final class VRChatPipeline {
    private static final String WS_URL = "wss://pipeline.vrchat.cloud/?authToken=";
    private static final int RECONNECT_DELAY_SECONDS = 10;

    interface Listener {
        void onConnected();
        /** The socket dropped; a reconnect has already been scheduled. */
        void onDisconnected(String reason);
        /** The server rejected our token (HTTP 401); no reconnect will be attempted. */
        void onAuthFailed();
        void onFriendLocation(String userId, String location);
        void onFriendOnline(String userId, String location);
        void onFriendActive(String userId);
        void onFriendOffline(String userId);
        void onLog(String message);
    }

    private final VRChatApiClient api;
    private final Listener listener;
    private final OkHttpClient client;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pipeline-reconnect");
        t.setDaemon(true);
        return t;
    });

    private volatile WebSocket socket;
    private volatile boolean closed = true;
    private int generation = 0; // guards against callbacks from sockets we already replaced

    VRChatPipeline(VRChatApiClient api, Listener listener) {
        this.api      = api;
        this.listener = listener;
        // Same cookie jar / connection pool, plus pings so dead connections are noticed.
        this.client   = api.http().newBuilder().pingInterval(30, TimeUnit.SECONDS).build();
    }

    synchronized void connect() {
        closed = false;
        open();
    }

    synchronized void disconnect() {
        closed = true;
        generation++;
        if (socket != null) socket.close(1000, "shutdown");
        timer.shutdownNow();
    }

    private synchronized void open() {
        if (closed) return;
        String token = api.getAuthToken();
        if (token == null) { listener.onAuthFailed(); return; }

        final int gen = ++generation;
        Request request = new Request.Builder()
            .url(WS_URL + URLEncoder.encode(token, StandardCharsets.UTF_8))
            .header("User-Agent", "VRChatMonitorJava/1.0")
            .build();

        socket = client.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket s, Response r) {
                if (!isCurrent(gen)) return;
                listener.onLog("pipeline connected");
                listener.onConnected();
            }
            @Override public void onMessage(WebSocket s, String text) {
                if (isCurrent(gen)) handleMessage(text);
            }
            @Override public void onClosing(WebSocket s, int code, String reason) {
                s.close(code, reason);
            }
            @Override public void onClosed(WebSocket s, int code, String reason) {
                if (isCurrent(gen)) dropped("closed: " + reason, false);
            }
            @Override public void onFailure(WebSocket s, Throwable t, Response r) {
                if (!isCurrent(gen)) return;
                boolean unauthorized = r != null && r.code() == 401;
                dropped("error: " + t.getMessage(), unauthorized);
            }
        });
    }

    private synchronized boolean isCurrent(int gen) { return !closed && gen == generation; }

    private synchronized void dropped(String reason, boolean unauthorized) {
        generation++; // ignore any further callbacks from the dead socket
        listener.onLog("pipeline " + reason);
        if (unauthorized) { listener.onAuthFailed(); return; }
        listener.onDisconnected(reason);
        try {
            timer.schedule(this::open, RECONNECT_DELAY_SECONDS, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ignored) { /* disconnect() was called */ }
    }

    private void handleMessage(String raw) {
        try {
            JsonObject msg = JsonParser.parseString(raw).getAsJsonObject();
            String type = Json.str(msg, "type");
            JsonObject content = parseContent(msg.get("content"));
            if (type == null || content == null) return;

            String userId   = Json.str(content, "userId");
            String location = Json.str(content, "location");
            if (userId == null) return;

            switch (type) {
                case "friend-location": if (location != null) listener.onFriendLocation(userId, location); break;
                case "friend-online":   listener.onFriendOnline(userId, location != null ? location : ""); break;
                case "friend-active":   listener.onFriendActive(userId); break;
                case "friend-offline":  listener.onFriendOffline(userId); break;
                default: break; // friend-update, notification, ... are not needed
            }
        } catch (Exception e) {
            listener.onLog("pipeline parse error: " + e.getMessage());
        }
    }

    /** The "content" field is either a JSON object or a string holding one. */
    private static JsonObject parseContent(JsonElement content) {
        if (content == null || content.isJsonNull()) return null;
        if (content.isJsonObject()) return content.getAsJsonObject();
        try {
            JsonElement parsed = JsonParser.parseString(content.getAsString());
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception e) {
            return null; // plain-text content, e.g. a notification
        }
    }
}
