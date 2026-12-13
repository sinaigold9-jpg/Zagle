package com.zajel.app.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Google Drive appDataFolder backup service.
 *
 * The caller must provide:
 * 1. A valid OAuth access token with drive.appdata permission.
 * 2. A securely stored AES key that is also available during restore.
 *
 * Never store the access token or encryption key in source code.
 */
public final class DriveAppDataRepository {

    private static final String DRIVE_API =
            "https://www.googleapis.com/drive/v3/files";

    private static final String UPLOAD_API =
            "https://www.googleapis.com/upload/drive/v3/files";

    private static final String BACKUP_NAME = "zajel-backup-";

    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int MAX_RESPONSE_BYTES = 100 * 1024 * 1024;

    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Encrypts the provided backup bytes, then uploads them to appDataFolder.
     *
     * @return Google Drive file ID.
     */
    public String uploadEncryptedBackup(
            byte[] plaintext,
            String accessToken,
            SecretKey encryptionKey
    ) throws Exception {

        requireToken(accessToken);

        if (plaintext == null) {
            throw new IllegalArgumentException("Backup data is missing");
        }

        if (encryptionKey == null) {
            throw new IllegalArgumentException("Encryption key is missing");
        }

        byte[] encrypted = encrypt(plaintext, encryptionKey);

        String timestamp = new SimpleDateFormat(
                "yyyyMMdd-HHmmss", Locale.US
        ).format(new Date());

        String fileName = BACKUP_NAME + timestamp + ".enc";
        String boundary = "ZajelBoundary" + System.nanoTime();

        JSONObject metadata = new JSONObject()
                .put("name", fileName)
                .put("parents", new JSONArray().put("appDataFolder"))
                .put("mimeType", "application/octet-stream");

        HttpURLConnection connection = null;

        try {
            URL url = new URL(
                    UPLOAD_API
                            + "?uploadType=multipart"
                            + "&fields=id,name,mimeType,createdTime"
            );

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty(
                    "Authorization", "Bearer " + accessToken
            );
            connection.setRequestProperty(
                    "Content-Type", "multipart/related; boundary=" + boundary
            );

            try (OutputStream out = connection.getOutputStream()) {
                writeText(out, "--" + boundary + "\r\n");
                writeText(out,
                        "Content-Type: application/json; charset=UTF-8\r\n\r\n");
                writeText(out, metadata.toString());
                writeText(out, "\r\n--" + boundary + "\r\n");
                writeText(out,
                        "Content-Type: application/octet-stream\r\n\r\n");

                out.write(encrypted);

                writeText(out, "\r\n--" + boundary + "--\r\n");
                out.flush();
            }

            String response = readResponse(connection);

            if (connection.getResponseCode() < 200
                    || connection.getResponseCode() >= 300) {
                throw new IllegalStateException(
                        "Google Drive upload failed (HTTP "
                                + connection.getResponseCode() + "): "
                                + response
                );
            }

            JSONObject result = new JSONObject(response);
            String id = result.optString("id", "");

            if (id.isEmpty()) {
                throw new IllegalStateException(
                        "Google Drive did not return a file ID"
                );
            }

            return id;

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Lists backup files belonging to this app in appDataFolder.
     */
    public JSONArray listBackups(String accessToken) throws Exception {
        requireToken(accessToken);

        HttpURLConnection connection = null;

        try {
            String query = "spaces=appDataFolder"
                    + "&pageSize=100"
                    + "&orderBy=createdTime%20desc"
                    + "&fields=files(id,name,mimeType,size,createdTime)";

            URL url = new URL(DRIVE_API + "?" + query);

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty(
                    "Authorization", "Bearer " + accessToken
            );

            String response = readResponse(connection);

            if (connection.getResponseCode() < 200
                    || connection.getResponseCode() >= 300) {
                throw new IllegalStateException(
                        "Google Drive list failed (HTTP "
                                + connection.getResponseCode() + "): "
                                + response
                );
            }

            JSONArray files = new JSONObject(response)
                    .optJSONArray("files");

            return files == null ? new JSONArray() : files;

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
                }
    
    /**
     * Downloads a backup and decrypts it.
     *
     * The returned bytes are the original plaintext supplied to uploadEncryptedBackup.
     */
    public byte[] downloadAndDecryptBackup(
            String fileId,
            String accessToken,
            SecretKey encryptionKey
    ) throws Exception {

        requireToken(accessToken);

        if (fileId == null || fileId.trim().isEmpty()) {
            throw new IllegalArgumentException("Backup file ID is missing");
        }

        if (encryptionKey == null) {
            throw new IllegalArgumentException("Encryption key is missing");
        }

        String encodedId = URLEncoder.encode(
                fileId, StandardCharsets.UTF_8.name()
        );

        HttpURLConnection connection = null;

        try {
            URL url = new URL(
                    DRIVE_API + "/" + encodedId + "?alt=media"
            );

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty(
                    "Authorization", "Bearer " + accessToken
            );

            if (connection.getResponseCode() < 200
                    || connection.getResponseCode() >= 300) {
                String error = readResponse(connection);
                throw new IllegalStateException(
                        "Google Drive download failed (HTTP "
                                + connection.getResponseCode() + "): "
                                + error
                );
            }

            byte[] encrypted;

            try (InputStream in = connection.getInputStream()) {
                encrypted = readAllLimited(in);
            }

            return decrypt(encrypted, encryptionKey);

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Deletes one backup file from the user's appDataFolder.
     */
    public void deleteBackup(
            String fileId,
            String accessToken
    ) throws Exception {

        requireToken(accessToken);

        if (fileId == null || fileId.trim().isEmpty()) {
            throw new IllegalArgumentException("Backup file ID is missing");
        }

        HttpURLConnection connection = null;

        try {
            String encodedId = URLEncoder.encode(
                    fileId.trim(), StandardCharsets.UTF_8.name()
            );

            URL url = new URL(DRIVE_API + "/" + encodedId);

            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("DELETE");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty(
                    "Authorization", "Bearer " + accessToken
            );

            int code = connection.getResponseCode();

            // Drive returns 204 No Content on success.
            if (code < 200 || code >= 300) {
                throw new IllegalStateException(
                        "Google Drive delete failed (HTTP "
                                + code + "): "
                                + readResponse(connection)
                );
            }

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Returns the total size in bytes of all backups
     * stored by this app in the user's appDataFolder.
     */
    public long totalBackupBytes(String accessToken) throws Exception {
        JSONArray files = listBackups(accessToken);
        long total = 0L;

        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);

            if (file == null) {
                continue;
            }

            // Drive returns "size" as a string.
            total += file.optLong("size", 0L);
        }

        return total;
    }

    /**
     * AES-GCM format:
     * first 12 bytes = random IV
     * remaining bytes = ciphertext plus authentication tag
     */
    private byte[] encrypt(
            byte[] plaintext,
            SecretKey key
    ) throws Exception {

        byte[] iv = new byte[GCM_IV_BYTES];
        secureRandom.nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                new GCMParameterSpec(GCM_TAG_BITS, iv)
        );

        byte[] ciphertext = cipher.doFinal(plaintext);
        byte[] result = new byte[iv.length + ciphertext.length];

        System.arraycopy(iv, 0, result, 0, iv.length);
        System.arraycopy(
                ciphertext, 0, result, iv.length, ciphertext.length
        );

        return result;
    }

    private byte[] decrypt(
            byte[] encrypted,
            SecretKey key
    ) throws Exception {

        if (encrypted == null
                || encrypted.length < GCM_IV_BYTES + 16) {
            throw new IllegalArgumentException(
                    "Backup is too short or is not an encrypted Zajel backup"
            );
        }

        byte[] iv = new byte[GCM_IV_BYTES];
        System.arraycopy(encrypted, 0, iv, 0, iv.length);

        byte[] ciphertext = new byte[encrypted.length - iv.length];
        System.arraycopy(
                encrypted, iv.length,
                ciphertext, 0, ciphertext.length
        );

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                new GCMParameterSpec(GCM_TAG_BITS, iv)
        );

        // Authentication failure throws an exception; do not ignore it.
        return cipher.doFinal(ciphertext);
    }

    private static void requireToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Google OAuth access token is required"
            );
        }
    }

    private static void writeText(
            OutputStream out,
            String text
    ) throws Exception {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String readResponse(
            HttpURLConnection connection
    ) throws Exception {

        InputStream stream = connection.getResponseCode() >= 400
                ? connection.getErrorStream()
                : connection.getInputStream();

        if (stream == null) {
            return "";
        }

        try (InputStream in = stream) {
            return new String(
                    readAllLimited(in), StandardCharsets.UTF_8
            );
        }
    }

    private static byte[] readAllLimited(
            InputStream in
    ) throws Exception {

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        int total = 0;

        while ((count = in.read(buffer)) != -1) {
            total += count;

            if (total > MAX_RESPONSE_BYTES) {
                throw new IllegalStateException(
                        "Backup or response exceeds the 100 MB safety limit"
                );
            }

            out.write(buffer, 0, count);
        }

        return out.toByteArray();
    }
    }
