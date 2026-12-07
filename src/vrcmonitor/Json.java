package vrcmonitor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Small null-safe helpers around Gson. */
final class Json {
    private Json() {}

    static final Gson GSON   = new Gson();
    static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().create();

    /** Returns the string value of {@code key}, or {@code null} if missing / null / not a primitive. */
    static String str(JsonObject o, String key) {
        if (o == null || !o.has(key)) return null;
        JsonElement e = o.get(key);
        return e.isJsonPrimitive() ? e.getAsString() : null;
    }

    static String str(JsonObject o, String key, String fallback) {
        String s = str(o, key);
        return s != null ? s : fallback;
    }

    /** Returns the nested object at {@code key}, or {@code null} if missing / null / not an object. */
    static JsonObject obj(JsonObject o, String key) {
        if (o == null || !o.has(key)) return null;
        JsonElement e = o.get(key);
        return e.isJsonObject() ? e.getAsJsonObject() : null;
    }
}
