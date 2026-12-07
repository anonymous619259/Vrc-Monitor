package vrcmonitor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Thin wrapper around the unofficial VRChat HTTP API.
 *
 * <p>Authentication lives in exactly one place: the cookie jar. Every response's
 * cookies are <em>merged</em> into it, and every request gets the jar's cookies
 * attached automatically. (The old code replaced the whole jar on each response,
 * which dropped the {@code auth} cookie after 2FA and caused 401s until restart.)
 */
final class VRChatApiClient {
    private static final String BASE_URL   = "https://api.vrchat.cloud/api/1";
    private static final String API_HOST   = "api.vrchat.cloud";
    private static final String USER_AGENT = "VRChatMonitorJava/1.0";
    private static final MediaType JSON    = MediaType.parse("application/json");

    private final CookieStore cookies = new CookieStore();
    private final OkHttpClient http = new OkHttpClient.Builder()
        .cookieJar(cookies)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build();

    OkHttpClient http() { return http; }

    // ── Session ──────────────────────────────────────────────────────────────

    /** Installs a previously saved auth token (used to resume a session). */
    void setAuthToken(String token) {
        cookies.put(new Cookie.Builder()
            .name("auth").value(token).domain(API_HOST).path("/").secure().httpOnly().build());
    }

    /** The current auth token, or null when not logged in. */
    String getAuthToken() {
        Cookie c = cookies.get("auth");
        return c != null ? c.value() : null;
    }

    // ── Login ────────────────────────────────────────────────────────────────

    /**
     * Starts a fresh session. Returns the user JSON, which contains
     * {@code requiresTwoFactorAuth} (an array of method names) when 2FA is still needed.
     */
    JsonObject login(String username, String password) throws IOException {
        cookies.clear();
        String credentials = urlEncode(username) + ":" + urlEncode(password);
        Request request = newRequest(BASE_URL + "/auth/user")
            .header("Authorization", "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
            .get().build();
        JsonObject body = call(request).getAsJsonObject();
        if (getAuthToken() == null) throw new IOException("VRChat did not return an auth cookie");
        return body;
    }

    /** Completes 2FA. {@code type} is one of the names from {@code requiresTwoFactorAuth}. */
    void verify2FA(String code, String type) throws IOException {
        String endpoint;
        switch (type) {
            case "totp":     endpoint = "/auth/twofactorauth/totp/verify";     break;
            case "emailOtp": endpoint = "/auth/twofactorauth/emailotp/verify"; break;
            default:         endpoint = "/auth/twofactorauth/otp/verify";      break; // recovery code
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("code", code);
        Request request = newRequest(BASE_URL + endpoint)
            .post(RequestBody.create(Json.GSON.toJson(payload), JSON)).build();
        JsonObject body = call(request).getAsJsonObject();
        if (body.has("verified") && !body.get("verified").getAsBoolean())
            throw new IOException("That code was not accepted");
    }

    // ── Endpoints ────────────────────────────────────────────────────────────

    /** GET /auth/user: the logged-in user's own profile (including presence). */
    JsonObject getSelf() throws IOException {
        JsonObject me = call(newRequest(BASE_URL + "/auth/user").get().build()).getAsJsonObject();
        // A session that still needs 2FA answers 200 with no profile; treat it as unauthenticated.
        if (!me.has("id") && me.has("requiresTwoFactorAuth"))
            throw new ApiException(401, "Two-factor authentication required");
        return me;
    }

    /** GET /users/{id}: another user's profile. */
    JsonObject getUser(String userId) throws IOException {
        HttpUrl url = HttpUrl.parse(BASE_URL + "/users").newBuilder().addPathSegment(userId).build();
        return call(newRequest(url).get().build()).getAsJsonObject();
    }

    /** GET /users?search=...: up to 10 users matching a display name. */
    JsonArray searchUsers(String query) throws IOException {
        HttpUrl url = HttpUrl.parse(BASE_URL + "/users").newBuilder()
            .addQueryParameter("search", query)
            .addQueryParameter("n", "10")
            .build();
        return call(newRequest(url).get().build()).getAsJsonArray();
    }

    // ── Internals ────────────────────────────────────────────────────────────

    private static Request.Builder newRequest(String url) {
        return new Request.Builder().url(url).header("User-Agent", USER_AGENT);
    }

    private static Request.Builder newRequest(HttpUrl url) {
        return new Request.Builder().url(url).header("User-Agent", USER_AGENT);
    }

    /** Runs the request; returns the parsed JSON body or throws {@link ApiException} on HTTP errors. */
    private JsonElement call(Request request) throws IOException {
        try (Response response = http.newCall(request).execute()) {
            String body = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful())
                throw new ApiException(response.code(), errorMessage(body, response.code()));
            return JsonParser.parseString(body);
        }
    }

    private static String errorMessage(String body, int code) {
        try {
            JsonObject err = Json.obj(JsonParser.parseString(body).getAsJsonObject(), "error");
            String msg = Json.str(err, "message");
            if (msg != null && !msg.isEmpty()) return msg + " (HTTP " + code + ")";
        } catch (Exception ignored) { /* body was not the usual error JSON */ }
        return "HTTP " + code;
    }

    /** VRChat expects the Basic-auth username and password to be URL-encoded first. */
    private static String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** A cookie jar that merges new cookies by name instead of replacing everything. */
    private static final class CookieStore implements CookieJar {
        private final Map<String, Cookie> store = new ConcurrentHashMap<>();

        private static String key(Cookie c) { return c.domain() + "|" + c.path() + "|" + c.name(); }

        void put(Cookie c) { store.put(key(c), c); }

        Cookie get(String name) {
            long now = System.currentTimeMillis();
            for (Cookie c : store.values())
                if (c.name().equals(name) && c.expiresAt() > now) return c;
            return null;
        }

        void clear() { store.clear(); }

        @Override public void saveFromResponse(HttpUrl url, List<Cookie> received) {
            long now = System.currentTimeMillis();
            for (Cookie c : received) {
                if (c.expiresAt() <= now) store.remove(key(c)); // server is deleting it
                else                      put(c);
            }
        }

        @Override public List<Cookie> loadForRequest(HttpUrl url) {
            long now = System.currentTimeMillis();
            List<Cookie> matching = new ArrayList<>();
            for (Cookie c : store.values())
                if (c.expiresAt() > now && c.matches(url)) matching.add(c);
            return matching;
        }
    }
}
