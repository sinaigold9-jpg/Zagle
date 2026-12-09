package com.zajel.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import com.zajel.app.domain.UserSession;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SecureSessionStore {

    private static final String ALIAS = "zajel_session_key";
    private static final String PREFS = "zajel_session";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SharedPreferences preferences;

    public SecureSessionStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized void save(UserSession session) {
        if (session == null) {
            clear();
            return;
        }

        if (session.accessToken == null
                || session.accessToken.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Cannot save a session with an empty access token"
            );
        }

        try {
            String encryptedAccess = seal(session.accessToken);
            String encryptedRefresh = session.refreshToken.isEmpty()
                    ? ""
                    : seal(session.refreshToken);

            SharedPreferences.Editor editor = preferences.edit()
                    .putString("token", encryptedAccess)
                    .putString("id", session.userId)
                    .putString("email", session.email);

            if (encryptedRefresh.isEmpty()) {
                editor.remove("refresh_token");
            } else {
                editor.putString("refresh_token", encryptedRefresh);
            }

            if (!editor.commit()) {
                throw new IOException(
                        "SharedPreferences commit returned false"
                );
            }

            // Verify that the saved values are readable.
            String savedToken = preferences.getString("token", "");
            if (!encryptedAccess.equals(savedToken)) {
                throw new IOException(
                        "Saved session token could not be verified"
                );
            }

        } catch (Exception error) {
            String reason = error.getClass().getSimpleName()
                    + ": " + String.valueOf(error.getMessage());

            throw new IllegalStateException(
                    "Unable to encrypt and save the session: " + reason,
                    error
            );
        }
    }

    public synchronized UserSession read() {
        try {
            String token = preferences.getString("token", "");

            if (token.isEmpty()) {
                return null;
            }

            String encryptedRefresh =
                    preferences.getString("refresh_token", "");

            String refreshToken = encryptedRefresh.isEmpty()
                    ? ""
                    : open(encryptedRefresh);

            return new UserSession(
                    open(token),
                    refreshToken,
                    preferences.getString("id", ""),
                    preferences.getString("email", "")
            );

        } catch (Exception error) {
            clear();
            return null;
        }
    }

    public synchronized void clear() {
        preferences.edit().clear().commit();

        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);

            if (keyStore.containsAlias(ALIAS)) {
                keyStore.deleteEntry(ALIAS);
            }
        } catch (Exception ignored) {
            // Keep logout and local cleanup available.
        }
    }

    private String seal(String value) throws Exception {
        byte[] iv = new byte[IV_LENGTH];

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.ENCRYPT_MODE,
                key(),
                new GCMParameterSpec(TAG_LENGTH_BITS, iv)
        );

        // Android Keystore generates a fresh IV for GCM encryption.
        byte[] actualIv = cipher.getIV();

        if (actualIv == null || actualIv.length != IV_LENGTH) {
            throw new IllegalStateException(
                    "Android Keystore returned an invalid AES-GCM IV"
            );
        }

        byte[] plain = (value == null ? "" : value)
                .getBytes(StandardCharsets.UTF_8);

        byte[] encrypted = cipher.doFinal(plain);
        byte[] combined = new byte[actualIv.length + encrypted.length];

        System.arraycopy(actualIv, 0, combined, 0, actualIv.length);
        System.arraycopy(
                encrypted, 0, combined, actualIv.length, encrypted.length
        );

        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    private String open(String value) throws Exception {
        byte[] combined = Base64.decode(value, Base64.NO_WRAP);

        if (combined.length <= IV_LENGTH) {
            throw new IllegalArgumentException(
                    "Invalid encrypted session value"
            );
        }

        byte[] iv = new byte[IV_LENGTH];
        System.arraycopy(combined, 0, iv, 0, IV_LENGTH);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                new GCMParameterSpec(TAG_LENGTH_BITS, iv)
        );

        byte[] decrypted = cipher.doFinal(
                combined, IV_LENGTH, combined.length - IV_LENGTH
        );

        return new String(decrypted, StandardCharsets.UTF_8);
    }

    private synchronized SecretKey key() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);

        if (keyStore.containsAlias(ALIAS)) {
            try {
                KeyStore.Entry entry = keyStore.getEntry(ALIAS, null);

                if (entry instanceof KeyStore.SecretKeyEntry) {
                    SecretKey existing =
                            ((KeyStore.SecretKeyEntry) entry).getSecretKey();

                    if (existing != null) {
                        return existing;
                    }
                }
            } catch (Exception error) {
                // Remove an unusable key and attempt to generate a new one.
            }

            keyStore.deleteEntry(ALIAS);
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
        );

        generator.init(
                new KeyGenParameterSpec.Builder(
                        ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT
                                | KeyProperties.PURPOSE_DECRYPT
                )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(
                                KeyProperties.ENCRYPTION_PADDING_NONE
                        )
                        .setRandomizedEncryptionRequired(true)
                        .build()
        );

        SecretKey generated = generator.generateKey();

        if (generated == null) {
            throw new IllegalStateException(
                    "Android Keystore failed to generate the session key"
            );
        }

        return generated;
    }
                                          }
            
