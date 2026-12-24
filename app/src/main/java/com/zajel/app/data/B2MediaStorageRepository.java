package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.UUID;

/**
 * Uploads and downloads media through the Cloudflare Worker.
 *
 * Backblaze B2 credentials stay on the server.
 * Downloads use short-lived signed URLs issued only after
 * the Worker authorizes the authenticated user.
 */
public final class B2MediaStorageRepository
        implements MediaStorageRepository {

    private static final String API_BASE =
            "https://zagle.sinaigold9.workers.dev";

    private static final String PURPOSE_CHAT = "chat";
    private static final String PURPOSE_AVATAR = "avatar";
    private static final String PURPOSE_CHANNEL_AVATAR = "channel-avatar";
    
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int API_READ_TIMEOUT_MS = 20000;
    private static final int DOWNLOAD_READ_TIMEOUT_MS = 60000;
    private static final long MAX_FILE_BYTES =
            25L * 1024L * 1024L;
    private static final long MAX_AVATAR_BYTES =
            5L * 1024L * 1024L;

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
        return uploadInternal(
                bearerToken,
                file,
                path,
                mimeType,
                PURPOSE_CHAT,
                MAX_FILE_BYTES
        );
    }

    public StoredMedia uploadChannel(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception {
        return uploadInternal(
                bearerToken,
                file,
                path,
                mimeType,
                "channel",
                MAX_FILE_BYTES
        );
    }
    /**
     * Uploads a channel avatar as permanent image media.
     *
     * @return the media ID in {@link StoredMedia#path}
     */
    public StoredMedia uploadChannelAvatar(
            String bearerToken,
            File file,
            String path,
            String mimeType
    ) throws Exception {
        return uploadInternal(
                bearerToken,
                file,
                path,
                mimeType,
                PURPOSE_CHANNEL_AVATAR,
                MAX_AVATAR_BYTES
        );
    }
    /**
     * Uploads a profile picture. The Worker stores it without the
     * 30-day expiry that applies to chat media.
     *
     * @return the media ID in {@link StoredMedia#path}
     */
    public StoredMedia uploadAvatar(
            String bearerToken,
            File file,
            String mimeType
    ) throws Exception {
        return uploadInternal(
                bearerToken,
                file,
                "avatar.jpg",
                mimeType,
                PURPOSE_AVATAR,
                MAX_AVATAR_BYTES
        );
    }

    private StoredMedia uploadInternal(
            String bearerToken,
            File file,
            String path,
            String mimeType,
            String purpose,
            long maxBytes
    ) throws Exception {

        requireToken(bearerToken);

        if (file == null || !file.isFile() || !file.canRead()) {
            throw new IllegalArgumentException("invalid_media_file");
        }

        long fileSize = file.length();

        if (fileSize <= 0 || fileSize > maxBytes) {
            throw new IllegalArgumentException("invalid_media_size");
        }

        String safeName = path;

        if (safeName == null || safeName.trim().isEmpty()) {
            safeName = UUID.randomUUID().toString();
        }

        String contentType = normalizeMimeType(mimeType);

        JSONObject requestBody = new JSONObject();
        requestBody.put("fileName", new File(safeName).getName());
        requestBody.put("mimeType", contentType);
        requestBody.put("sizeBytes", fileSize);
        requestBody.put("purpose", purpose);

        URL apiUrl = new URL(API_BASE + "/v1/media/upload-url");
        HttpURLConnection apiConnection =
                (HttpURLConnection) apiUrl.openConnection();

        try {
            apiConnection.setRequestMethod("POST");
            apiConnection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            apiConnection.setReadTimeout(API_READ_TIMEOUT_MS);
            apiConnection.setDoOutput(true);
            apiConnection.setRequestProperty(
                    "Authorization",
                    "Bearer " + bearerToken.trim()
            );
            apiConnection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
            );

            byte[] bodyBytes =
                    requestBody.toString().getBytes("UTF-8");

            apiConnection.setFixedLengthStreamingMode(bodyBytes.length);

            try (OutputStream out = apiConnection.getOutputStream()) {
                out.write(bodyBytes);
            }

            int responseCode = apiConnection.getResponseCode();

            if (responseCode < 200 || responseCode >= 300) {
                throw new IllegalStateException(
                        "media_upload_url_request_failed_"
                                + responseCode
                                + errorSuffix(apiConnection)
                );
            }

            JSONObject response =
                    new JSONObject(readResponse(apiConnection));

            String uploadUrl = response.getString("uploadUrl");
            String storagePath = response.getString("storagePath");

            if (storagePath.trim().isEmpty()) {
                throw new IllegalStateException(
                        "invalid_media_storage_path"
                );
            }

            HttpURLConnection uploadConnection =
                    (HttpURLConnection) new URL(uploadUrl).openConnection();

            try {
                uploadConnection.setRequestMethod("PUT");
                uploadConnection.setConnectTimeout(20000);
                uploadConnection.setReadTimeout(DOWNLOAD_READ_TIMEOUT_MS);
                uploadConnection.setDoOutput(true);
                uploadConnection.setFixedLengthStreamingMode(fileSize);
                uploadConnection.setRequestProperty(
                        "Content-Type",
                        contentType
                );

                try (FileInputStream in = new FileInputStream(file);
                     OutputStream out =
                             uploadConnection.getOutputStream()) {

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
                            "backblaze_upload_failed_"
                                    + uploadCode
                                    + errorSuffix(uploadConnection)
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

    /**
     * Obtains an authorized, short-lived download URL from
     * the Worker, then streams the media to a local file.
     *
     * storagePath is the media ID returned by the upload endpoint.
     */
    @Override
    public void download(
            String bearerToken,
            String storagePath,
            File destination
    ) throws Exception {

        requireToken(bearerToken);

        if (storagePath == null || storagePath.trim().isEmpty()) {
            throw new IllegalArgumentException("invalid_media_storage_path");
        }

        if (destination == null) {
            throw new IllegalArgumentException("invalid_download_destination");
        }

        String mediaId = storagePath.trim();

        // The Worker route accepts a single media ID, not a path.
        if (mediaId.contains("/") ||
                mediaId.contains("\\") ||
                mediaId.contains("?") ||
                mediaId.contains("#")) {
            throw new IllegalArgumentException("invalid_media_id");
        }

        String encodedMediaId =
                URLEncoder.encode(mediaId, "UTF-8")
                        .replace("+", "%20");

        URL apiUrl = new URL(
                API_BASE + "/v1/media/" + encodedMediaId + "/download-url"
        );

        HttpURLConnection apiConnection =
                (HttpURLConnection) apiUrl.openConnection();

        File parent = destination.getAbsoluteFile().getParentFile();

        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException(
                    "download_directory_creation_failed"
            );
        }

        File temporaryFile = new File(
                destination.getAbsolutePath() + ".part"
        );

        if (temporaryFile.exists() && !temporaryFile.delete()) {
            throw new IllegalStateException(
                    "cannot_clear_temporary_download"
            );
        }

        boolean downloadComplete = false;

        try {
            apiConnection.setRequestMethod("GET");
            apiConnection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            apiConnection.setReadTimeout(API_READ_TIMEOUT_MS);
            apiConnection.setRequestProperty(
                    "Authorization",
                    "Bearer " + bearerToken.trim()
            );
            apiConnection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

            int responseCode = apiConnection.getResponseCode();

            if (responseCode < 200 || responseCode >= 300) {
                throw new IllegalStateException(
                        "media_download_url_request_failed_"
                                + responseCode
                                + errorSuffix(apiConnection)
                );
            }

            JSONObject response =
                    new JSONObject(readResponse(apiConnection));

            String downloadUrl = response.getString("downloadUrl");

            if (downloadUrl == null || downloadUrl.trim().isEmpty()) {
                throw new IllegalStateException(
                        "invalid_media_download_url"
                );
            }

            URL signedUrl = new URL(downloadUrl);

            // Only follow the HTTPS Backblaze host returned by the Worker.
            if (!"https".equalsIgnoreCase(signedUrl.getProtocol()) ||
                    signedUrl.getHost() == null ||
                    !signedUrl.getHost().toLowerCase()
                            .endsWith(".backblazeb2.com") ||
                    signedUrl.getUserInfo() != null) {
                throw new IllegalStateException(
                        "untrusted_media_download_url"
                );
            }

            HttpURLConnection downloadConnection =
                    (HttpURLConnection) signedUrl.openConnection();

            try {
                downloadConnection.setRequestMethod("GET");
                downloadConnection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                downloadConnection.setReadTimeout(DOWNLOAD_READ_TIMEOUT_MS);

                // Do not send the user's bearer token to Backblaze.
                int downloadCode = downloadConnection.getResponseCode();

                if (downloadCode < 200 || downloadCode >= 300) {
                    throw new IllegalStateException(
                            "media_download_failed_"
                                    + downloadCode
                                    + errorSuffix(downloadConnection)
                    );
                }

                long expectedSize = response.optLong("sizeBytes", -1L);
                long contentLength = downloadConnection.getContentLengthLong();

                if (expectedSize > MAX_FILE_BYTES ||
                        contentLength > MAX_FILE_BYTES) {
                    throw new IllegalStateException(
                            "media_download_too_large"
                    );
                }

                long bytesWritten = 0L;

                try (InputStream in = downloadConnection.getInputStream();
                     FileOutputStream out =
                             new FileOutputStream(temporaryFile)) {

                    byte[] chunk = new byte[64 * 1024];
                    int count;

                    while ((count = in.read(chunk)) != -1) {
                        bytesWritten += count;

                        if (bytesWritten > MAX_FILE_BYTES) {
                            throw new IllegalStateException(
                                    "media_download_too_large"
                            );
                        }

                        out.write(chunk, 0, count);
                    }

                    out.flush();
                    out.getFD().sync();
                }

                if (bytesWritten <= 0) {
                    throw new IllegalStateException(
                            "empty_media_download"
                    );
                }

                if (expectedSize >= 0 && bytesWritten != expectedSize) {
                    throw new IllegalStateException(
                            "media_download_size_mismatch"
                    );
                }

                downloadComplete = true;

            } finally {
                downloadConnection.disconnect();
            }

        } finally {
            apiConnection.disconnect();

            if (!downloadComplete && temporaryFile.exists()) {
                // A failed or interrupted download must not look complete.
                temporaryFile.delete();
            }
        }

        // Publish the file only after the download has completed.
        if (destination.exists() && !destination.delete()) {
            temporaryFile.delete();
            throw new IllegalStateException(
                    "cannot_replace_download_destination"
            );
        }

        if (!temporaryFile.renameTo(destination)) {
            temporaryFile.delete();
            throw new IllegalStateException(
                    "cannot_finalize_media_download"
            );
        }
    }

    private static void requireToken(String bearerToken) {
        if (bearerToken == null || bearerToken.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "missing_authenticated_user_token"
            );
        }
    }

    private static String normalizeMimeType(String mimeType) {
        return mimeType == null || mimeType.trim().isEmpty()
                ? "application/octet-stream"
                : mimeType.trim();
    }

    private static String readResponse(
            HttpURLConnection connection
    ) throws Exception {

        try (InputStream in = connection.getInputStream();
             ByteArrayOutputStream buffer =
                     new ByteArrayOutputStream()) {

            byte[] chunk = new byte[4096];
            int count;

            while ((count = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
            }

            return buffer.toString("UTF-8");
        }
    }

    /**
     * Returns ":error_code" taken from a failed response, or "".
     *
     * Understands the Worker's JSON ({"error":"..."}) and the S3/Backblaze
     * XML (<Code>...</Code>). Only the short error code is kept, never the
     * full body, so no tokens or private data can leak into the message.
     */
    private static String errorSuffix(HttpURLConnection connection) {
        try (InputStream in = connection.getErrorStream()) {
            if (in == null) {
                return "";
            }

            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[1024];
            int count;
            int total = 0;

            while (total < 4096 && (count = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
                total += count;
            }

            String text = buffer.toString("UTF-8");

            try {
                String code = new JSONObject(text).optString("error", "");

                if (!code.isEmpty() && code.length() <= 80) {
                    return ":" + code;
                }
            } catch (Exception ignored) {
                // Not JSON; try the S3 XML format below.
            }

            int start = text.indexOf("<Code>");
            int end = text.indexOf("</Code>");

            if (start >= 0 && end > start + 6 && end - start < 90) {
                return ":" + text.substring(start + 6, end);
            }

            return "";
        } catch (Exception ignored) {
            return "";
        }
    }
    }
