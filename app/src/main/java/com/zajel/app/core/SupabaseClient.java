package com.zajel.app.core;

import android.content.Context;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import org.json.JSONObject;

public final class SupabaseClient {

    private static final int MAX_ATTEMPTS = 2;
    private static final int CONNECT_TIMEOUT_MS = 7000;
    private static final int READ_TIMEOUT_MS = 10000;

    private final Context context;

    public SupabaseClient(Context context) {
        this.context = context.getApplicationContext();
    }

    public JSONObject request(
            String method,
            String path,
            String bearer,
            JSONObject body
    ) throws Exception {

        if (!SupabaseConfig.isConfigured()) {
            throw new IOException(
                    "Supabase is not configured for this build."
            );
        }

        Exception last = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {

            if (!NetworkStatus.isOnline(context)) {
                throw new IOException(
                        "لا يوجد اتصال بالإنترنت. تحقق من الشبكة ثم حاول مرة أخرى."
                );
            }

            try {
                return execute(method, path, bearer, body);

            } catch (HttpResponseException error) {
                // Preserve actual Supabase HTTP errors.
                if (error.getMessage() != null
                        && error.getMessage().contains("HTTP 401")
                        && bearer != null
                        && !bearer.isEmpty()) {
                    String refreshed = refreshSession();

                    if (!refreshed.isEmpty()) {
                        return execute(method, path, refreshed, body);
                    }
                }

                throw error;

            } catch (IOException error) {
                last = error;

                if (attempt < MAX_ATTEMPTS) {
                    waitBeforeRetry(attempt);
                }
            }
        }

        throw new IOException(
                "تعذر الاتصال بالخادم بعد محاولتين. تحقق من الإنترنت وحاول مرة أخرى.",
                last
        );
    }

    private JSONObject execute(
            String method,
            String path,
            String bearer,
            JSONObject body
    ) throws Exception {

        URL url = new URL(SupabaseConfig.url() + path);

        HttpURLConnection connection =
                (HttpURLConnection) url.openConnection();

        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);

            connection.setRequestProperty(
                    "apikey",
                    SupabaseConfig.key()
            );

            connection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

            // Ask Supabase REST to return inserted rows.
            // RPC calls keep their existing response behavior.
            if ("POST".equalsIgnoreCase(method)
                    && path.startsWith("/rest/v1/")
                    && !path.contains("/rpc/")) {

                // PostgREST ignores on_conflict unless a resolution is
                // requested; without it the second save fails with a
                // duplicate-key error. This makes upserts work.
                boolean upsert = path.contains("on_conflict=");

                connection.setRequestProperty(
                        "Prefer",
                        upsert
                                ? "resolution=merge-duplicates,"
                                        + "return=representation"
                                : "return=representation"
                );
            }

            if (bearer != null && !bearer.isEmpty()) {
                connection.setRequestProperty(
                        "Authorization",
                        "Bearer " + bearer
                );
            }

            if (body != null) {
                connection.setDoOutput(true);

                connection.setRequestProperty(
                        "Content-Type",
                        "application/json; charset=UTF-8"
                );

                try (OutputStream output =
                             connection.getOutputStream()) {
                    output.write(
                            body.toString().getBytes("UTF-8")
                    );
                }
            }

            return finish(connection);

        } finally {
            connection.disconnect();
        }
    }

    public void upload(
            String path,
            String bearer,
            java.io.File file,
            String mime
    ) throws Exception {

        if (!NetworkStatus.isOnline(context)) {
            throw new IOException(
                    "لا يوجد اتصال بالإنترنت. تحقق من الشبكة ثم حاول مرة أخرى."
            );
        }

        Exception last = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {

            HttpURLConnection connection = null;

            try {
                connection = (HttpURLConnection) new URL(
                        SupabaseConfig.url() + path
                ).openConnection();

                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);

                connection.setRequestProperty(
                        "apikey",
                        SupabaseConfig.key()
                );

                if (bearer != null && !bearer.isEmpty()) {
                    connection.setRequestProperty(
                            "Authorization",
                            "Bearer " + bearer
                    );
                }

                connection.setRequestProperty(
                        "Content-Type",
                        mime == null
                                ? "application/octet-stream"
                                : mime
                );

                try (
                        InputStream input =
                                new java.io.FileInputStream(file);
                        OutputStream output =
                                connection.getOutputStream()
                ) {
                    byte[] buffer = new byte[8192];
                    int count;

                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                    }
                }

                finish(connection);
                return;

            } catch (HttpResponseException error) {
                throw error;

            } catch (IOException error) {
                last = error;

                if (attempt < MAX_ATTEMPTS) {
                    waitBeforeRetry(attempt);
                }

            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }

        throw new IOException(
                "تعذر رفع الملف بعد محاولتين. تحقق من الإنترنت وحاول مرة أخرى.",
                last
        );
    }

    private JSONObject finish(
            HttpURLConnection connection
    ) throws Exception {

        int code = connection.getResponseCode();

        InputStream input = code >= 400
                ? connection.getErrorStream()
                : connection.getInputStream();

        String responseText = read(input);

        if (code >= 400) {
            String message = responseText.isEmpty()
                    ? "HTTP " + code
                    : "HTTP " + code + ": " + responseText;

            throw new HttpResponseException(message);
        }

        if (responseText.trim().isEmpty()) {
            return new JSONObject();
        }

        String json = responseText.trim();

        // Preserve the existing representation of array responses.
        if (json.startsWith("[")) {
            return new JSONObject(
                    "{\"rows\":" + json + "}"
            );
        }

        // Preserve ordinary JSON object responses unchanged.
        if (json.startsWith("{")) {
            return new JSONObject(json);
        }

        // Wrap scalar JSON responses, such as a timestamp returned
        // by the mark_conversation_read RPC, in a JSON object.
        // This also supports JSON strings, numbers, booleans and null.
        return new JSONObject(
                "{\"value\":" + json + "}"
        );
    }

    private String read(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }

        StringBuilder result = new StringBuilder();

        try (
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(input, "UTF-8")
                )
        ) {
            String line;

            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private String refreshSession() {
        try {
            SecureSessionStore store = new SecureSessionStore(context);
            UserSession session = store.load();

            if (session == null
                    || session.refreshToken == null
                    || session.refreshToken.trim().isEmpty()) {
                return "";
            }

            JSONObject body = new JSONObject()
                    .put("refresh_token", session.refreshToken.trim());

            JSONObject response = execute(
                    "POST",
                    "/auth/v1/token?grant_type=refresh_token",
                    null,
                    body);

            String accessToken =
                    response.optString("access_token", "").trim();

            if (accessToken.isEmpty()) {
                return "";
            }

            String refreshToken =
                    response.optString(
                            "refresh_token",
                            session.refreshToken).trim();

            JSONObject user = response.optJSONObject("user");
            String userId = user == null
                    ? session.userId
                    : user.optString("id", session.userId);
            String email = user == null
                    ? session.email
                    : user.optString(
                            "email",
                            user.optString("phone", session.email));

            store.save(new UserSession(
                    accessToken,
                    refreshToken,
                    userId,
                    email));

            return accessToken;
        } catch (Exception error) {
            return "";
        }
    }

    private void waitBeforeRetry(int attempt) throws IOException {
        try {
            Thread.sleep(attempt * 500L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(
                    "تم إيقاف محاولة الاتصال.",
                    interrupted
            );
        }
    }

    private static final class HttpResponseException
            extends Exception {

        private static final long serialVersionUID = 1L;

        HttpResponseException(String message) {
            super(message);
        }
    }
    }
