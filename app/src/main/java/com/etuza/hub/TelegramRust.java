package com.etuza.hub;

import org.json.JSONObject;

/**
 * Small JNI bridge to the ETUZA HUB Rust engine.
 *
 * The Rust parser does not contain Telegram credentials or session data.
 */
public final class TelegramRust {
    private static final boolean NATIVE_LOADED;

    static {
        boolean loaded;
        try {
            System.loadLibrary("etuza_hub_engine");
            loaded = true;
        } catch (UnsatisfiedLinkError error) {
            loaded = false;
        }
        NATIVE_LOADED = loaded;
    }

    private TelegramRust() {}

    private static native String parsePublicPostUrl(String url);

    public static JSONObject parse(String url) {
        if (!NATIVE_LOADED) return error("native_engine_unavailable");
        try {
            return new JSONObject(parsePublicPostUrl(url));
        } catch (Exception e) {
            return error("invalid_telegram_link");
        }
    }

    private static JSONObject error(String code) {
        JSONObject result = new JSONObject();
        try {
            result.put("ok", false);
            result.put("error", code);
        } catch (Exception ignored) {}
        return result;
    }
}
