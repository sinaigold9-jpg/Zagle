package com.zajel.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.zajel.app.domain.UserSession;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SecureSessionStore {

    private static final String PREFS_NAME = "zajel_secure_session";
    private static final String KEY_ALIAS = "zajel_session_key";

    private static final String ACCESS_TOKEN = "access_token";
    private static final String REFRESH_TOKEN = "refresh_token";
    private static final String USER_ID = "user_id";
    private static final String EMAIL = "email";

    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SharedPreferences preferences;

    public SecureSessionStore(Context context) {
        Context appContext = context.getApplicationContext();

        preferences = appContext.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
        );
    }

    public synchronized void save(UserSession session) {
        if (session == null) {
            throw new IllegalArgumentException(
                    "Session cannot be null"
            );
        }

        try {
            String encryptedAccessToken = seal(session.accessToken);
            String encryptedRefreshToken = seal(session.refreshToken);
            String encryptedUserId = seal(session.userId);
            String encryptedEmail = seal(session.email);

            boolean saved = preferences.edit()
                    .putString(ACCESS_TOKEN, encryptedAccessToken)
                    .putString(REFRESH_TOKEN, encryptedRefreshToken)
                    .putString(USER_ID, encryptedUserId)
                    .putString(EMAIL, encryptedEmail)
                    .commit();

            if (!saved) {
                throw new IllegalStateException(
                        "Unable to write the session to storage"
                );
            }
        } catch (Exception error) {
            throw new IllegalStateException(
                    "Unable to encrypt and save the session",
                    error
            );
        }
    }

    /**
     * Reads the saved session.
     * Kept for compatibility with existing repositories.
     */
    public synchronized UserSession read() {
        return load();
    }

    /**
     * Loads and decrypts the saved session.
     */
    public synchronized UserSession load() {
        String encryptedAccessToken =
                preferences.getString(ACCESS_TOKEN, null);

        if (encryptedAccessToken == null) {
            return null;
        }

        try {
            String accessToken = unseal(encryptedAccessToken);

            String refreshToken = unseal(
                    preferences.getString(REFRESH_TOKEN, null)
            );

            String userId = unseal(
                    preferences.getString(USER_ID, null)
            );

            String email = unseal(
                    preferences.getString(EMAIL, null)
            );

            return new UserSession(
                    accessToken,
                    refreshToken,
                    userId,
                    email
            );
        } catch (Exception error) {
            clear();

            throw new IllegalStateException(
                    "Unable to decrypt the saved session",
                    error
            );
        }
    }

    public synchronized void clear() {
        boolean cleared = preferences.edit()
                .clear()
                .commit();

        if (!cleared) {
            throw new IllegalStateException(
                    "Unable to clear the saved session"
            );
        }
    }

    private String seal(String value) throws Exception {
        Cipher cipher = Cipher.getInstance(
                "AES/GCM/NoPadding"
        );

        // Android Keystore generates a fresh random IV.
        cipher.init(
                Cipher.ENCRYPT_MODE,
                key()
        );

        byte[] iv = cipher.getIV();

        if (iv == null || iv.length != IV_LENGTH) {
            throw new IllegalStateException(
                    "Android Keystore returned an invalid AES-GCM IV"
            );
        }

        byte[] plain = (value == null ? "" : value)
                .getBytes(StandardCharsets.UTF_8);

        byte[] encrypted = cipher.doFinal(plain);

        byte[] combined = new byte[
                iv.length + encrypted.length
        ];

        System.arraycopy(
                iv, 0,
                combined, 0,
                iv.length
        );

        System.arraycopy(
                encrypted, 0,
                combined, iv.length,
                encrypted.length
        );

        return Base64.encodeToString(
                combined,
                Base64.NO_WRAP
        );
    }

    private String unseal(String encoded) throws Exception {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }

        byte[] combined = Base64.decode(
                encoded,
                Base64.NO_WRAP
        );

        if (combined.length <= IV_LENGTH) {
            throw new IllegalStateException(
                    "Invalid encrypted session data"
            );
        }

        byte[] iv = new byte[IV_LENGTH];

        byte[] encrypted = new byte[
                combined.length - IV_LENGTH
        ];

        System.arraycopy(
                combined, 0,
                iv, 0,
                IV_LENGTH
        );

        System.arraycopy(
                combined, IV_LENGTH,
                encrypted, 0,
                encrypted.length
        );

        Cipher cipher = Cipher.getInstance(
                "AES/GCM/NoPadding"
        );

        cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                new GCMParameterSpec(
                        TAG_LENGTH_BITS,
                        iv
                )
        );

        byte[] plain = cipher.doFinal(encrypted);

        return new String(
                plain,
                StandardCharsets.UTF_8
        );
    }

    private SecretKey key() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(
                "AndroidKeyStore"
        );

        keyStore.load(null);

        if (keyStore.containsAlias(KEY_ALIAS)) {
            java.security.Key existingKey =
                    keyStore.getKey(KEY_ALIAS, null);

            if (existingKey instanceof SecretKey) {
                return (SecretKey) existingKey;
            }

            keyStore.deleteEntry(KEY_ALIAS);
        }

        KeyGenerator keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
        );

        KeyGenParameterSpec specification =
                new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT
                                | KeyProperties.PURPOSE_DECRYPT
                )
                        .setBlockModes(
                                KeyProperties.BLOCK_MODE_GCM
                        )
                        .setEncryptionPaddings(
                                KeyProperties.ENCRYPTION_PADDING_NONE
                        )
                        .setRandomizedEncryptionRequired(true)
                        .setKeySize(256)
                        .build();

        keyGenerator.init(specification);

        return keyGenerator.generateKey();
    }
        }
            
