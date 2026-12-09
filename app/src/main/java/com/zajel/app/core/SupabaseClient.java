package com.zajel.app.core;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import org.json.JSONObject;

/**
 * HTTP client for Supabase.
 * Retries temporary network failures but preserves HTTP error responses.
 */
public final class SupabaseClient {

    private static final int MAX_ATTEMPTS = 3;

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
                // HTTP responses such as 400, 401 and 422
                // are server responses, not connectivity failures.
                throw error;

            } catch (IOException error) {
                last = error;

                if (attempt < MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(attempt * 1000L);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw interrupted;
                    }
                }
            }
        }

        throw new IOException(
                "تعذر الاتصال بالخادم بعد عدة محاولات. تحقق من الإنترنت وحاول مرة أخرى.",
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
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);

            connection.setRequestProperty(
                    "apikey",
                    SupabaseConfig.key()
            );

            connection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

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
                        "application/json"
                );

                connection.setRequestProperty(
                        "Prefer",
                        "return=representation"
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

    /**
     * Upload a file to Supabase Storage.
     */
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

            try {
                HttpURLConnection connection =
                        (HttpURLConnection) new URL(
                                SupabaseConfig.url() + path
                        ).openConnection();

                try {
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);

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

                } finally {
                    connection.disconnect();
                }

            } catch (HttpResponseException error) {
                throw error;

            } catch (IOException error) {
                last = error;

                if (attempt < MAX_ATTEMPTS) {
                    try {
                        Thread.sleep(attempt * 1000L);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw interrupted;
                    }
                }
            }
        }

        throw new IOException(
                "تعذر رفع الملف بعد عدة محاولات. تحقق من الإنترنت وحاول مرة أخرى.",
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

        if (responseText.isEmpty()) {
            return new JSONObject();
        }

        if (responseText.startsWith("[")) {
            return new JSONObject(
                    "{\"rows\":" + responseText + "}"
            );
        }

        return new JSONObject(responseText);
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

    /**
     * Separates HTTP error responses from network failures.
     */
    private static final class HttpResponseException
            extends Exception {

        private static final long serialVersionUID = 1L;

        HttpResponseException(String message) {
            super(message);
        }
    }
                    }
