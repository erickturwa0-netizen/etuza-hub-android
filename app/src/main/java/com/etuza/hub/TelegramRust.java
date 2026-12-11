package com.etuza.hub;

import org.json.JSONObject;

/**
 * Small JNI bridge to the ETUZA HUB Rust engine.
 *
 * The Rust parser does not contain Telegram credentials or session data.
 */
public final class TelegramRust {
    static {
        System.loadLibrary("etuza_hub_engine");
    }

    private TelegramRust() {}

    private static native String parsePublicPostUrl(String url);

    public static JSONObject parse(String url) {
        try {
            return new JSONObject(parsePublicPostUrl(url));
        } catch (Exception e) {
            JSONObject error = new JSONObject();
            try {
                error.put("ok", false);
                error.put("error", "native_engine_unavailable");
            } catch (Exception ignored) {}
            return error;
        }
    }
}
