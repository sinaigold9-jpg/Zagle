package com.zajel.app.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks directly to the bot owner's server. Zajel's backend is not involved:
 * the app posts the customer's message and shows the server's reply.
 */
public final class BotWebhookClient {
    private static final int TIMEOUT_MS = 15000;
    private static final int MAX_BYTES = 64 * 1024;

    private BotWebhookClient() { }

    public static boolean isValidUrl(String url) {
        return url != null && url.matches("(?i)https://[^\\s]{4,490}");
    }

    public static List<String> send(String url, JSONObject payload)
            throws Exception {
        if (!isValidUrl(url)) {
            throw new IOException("invalid webhook");
        }

        HttpURLConnection connection =
                (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setInstanceFollowRedirects(false);
            connection.setDoOutput(true);
            connection.setRequestProperty(
                    "Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json, text/plain");

            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload.toString().getBytes("UTF-8"));
            }

            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("webhook status " + code);
            }
            return parse(read(connection.getInputStream()));
        } finally {
            connection.disconnect();
        }
    }

    static List<String> parse(String body) {
        List<String> replies = new ArrayList<>();
        String text = body == null ? "" : body.trim();
        if (text.isEmpty()) {
            return replies;
        }
        try {
            if (text.startsWith("{")) {
                collect(new JSONObject(text), replies);
                return replies;
            }
            if (text.startsWith("[")) {
                JSONArray array = new JSONArray(text);
                for (int i = 0; i < array.length(); i++) {
                    collectAny(array.opt(i), replies);
                }
                return replies;
            }
        } catch (Exception ignored) {
            // Not JSON; treat the body as a plain-text reply.
        }
        replies.add(text);
        return replies;
    }

    private static void collect(JSONObject object, List<String> replies) {
        JSONArray messages = object.optJSONArray("messages");
        if (messages != null) {
            for (int i = 0; i < messages.length(); i++) {
                collectAny(messages.opt(i), replies);
            }
            return;
        }
        for (String key : new String[] {"text", "reply", "message"}) {
            String value = object.optString(key, "").trim();
            if (!value.isEmpty()) {
                replies.add(value);
                return;
            }
        }
    }

    private static void collectAny(Object item, List<String> replies) {
        if (item instanceof JSONObject) {
            collect((JSONObject) item, replies);
        } else if (item instanceof String && !((String) item).trim().isEmpty()) {
            replies.add(((String) item).trim());
        }
    }

    private static String read(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        try (InputStream in = input) {
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > MAX_BYTES) {
                    break;
                }
                out.write(buffer, 0, count);
            }
        }
        return out.toString("UTF-8");
    }
}
