package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;

/**
 * Uploads media to Backblaze B2 using a short-lived signed URL
 * issued by the Cloudflare Worker.
 *
 * The Backblaze credentials remain on the server.
 */
public final class B2MediaStorageRepository
        implements MediaStorageRepository {

    private static final String API_BASE =
            "https://zagle.sinaigold9.workers.dev";

    private final SupabaseClient api;

    public B2MediaStorageRepository(SupabaseClient api) {
        this.api = api;
    }

    @Override
    public StoredMedia upload(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception {

        if (file == null || !file.isFile() || !file.canRead()) {
            throw new IllegalArgumentException("invalid_media_file");
        }

        long fileSize = file.length();

        if (fileSize <= 0 || fileSize > 25L * 1024L * 1024L) {
            throw new IllegalArgumentException("invalid_media_size");
        }

        String safeName = path;

        if (safeName == null || safeName.trim().isEmpty()) {
            safeName = UUID.randomUUID().toString();
        }

        JSONObject requestBody = new JSONObject();
        requestBody.put("fileName", new File(safeName).getName());
        requestBody.put(
                "mimeType",
                mimeType == null || mimeType.trim().isEmpty()
                        ? "application/octet-stream"
                        : mimeType
        );
        requestBody.put("sizeBytes", fileSize);

        URL apiUrl = new URL(API_BASE + "/v1/media/upload-url");
        HttpURLConnection apiConnection =
                (HttpURLConnection) apiUrl.openConnection();

        try {
            apiConnection.setRequestMethod("POST");
            apiConnection.setConnectTimeout(15000);
            apiConnection.setReadTimeout(20000);
            apiConnection.setDoOutput(true);
            apiConnection.setRequestProperty(
                    "Authorization",
                    "Bearer " + bearerToken
            );
            apiConnection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
            );

            byte[] bodyBytes = requestBody.toString().getBytes("UTF-8");
            apiConnection.setFixedLengthStreamingMode(bodyBytes.length);

            try (OutputStream out = apiConnection.getOutputStream()) {
                out.write(bodyBytes);
            }

            int responseCode = apiConnection.getResponseCode();

            if (responseCode < 200 || responseCode >= 300) {
                throw new IllegalStateException(
                        "media_upload_url_request_failed_" + responseCode
                );
            }

            String responseText;

            try (java.io.InputStream in = apiConnection.getInputStream();
                 java.io.ByteArrayOutputStream buffer =
                         new java.io.ByteArrayOutputStream()) {

                byte[] chunk = new byte[4096];
                int count;

                while ((count = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, count);
                }

                responseText = buffer.toString("UTF-8");
            }

            JSONObject response = new JSONObject(responseText);
            String uploadUrl = response.getString("uploadUrl");
            String storagePath = response.getString("storagePath");

            HttpURLConnection uploadConnection =
                    (HttpURLConnection) new URL(uploadUrl).openConnection();

            try {
                uploadConnection.setRequestMethod("PUT");
                uploadConnection.setConnectTimeout(20000);
                uploadConnection.setReadTimeout(60000);
                uploadConnection.setDoOutput(true);
                uploadConnection.setFixedLengthStreamingMode(fileSize);
                uploadConnection.setRequestProperty(
                        "Content-Type",
                        mimeType == null || mimeType.trim().isEmpty()
                                ? "application/octet-stream"
                                : mimeType
                );

                try (FileInputStream in = new FileInputStream(file);
                     OutputStream out = uploadConnection.getOutputStream()) {

                    byte[] chunk = new byte[64 * 1024];
                    int count;

                    while ((count = in.read(chunk)) != -1) {
                        out.write(chunk, 0, count);
                    }

                    out.flush();
                }

                int uploadCode = uploadConnection.getResponseCode();

                if (uploadCode < 200 || uploadCode >= 300) {
                    throw new IllegalStateException(
                            "backblaze_upload_failed_" + uploadCode
                    );
                }
            } finally {
                uploadConnection.disconnect();
            }

            return new StoredMedia(storagePath, fileSize);

        } finally {
            apiConnection.disconnect();
        }
    }
            }
                       
