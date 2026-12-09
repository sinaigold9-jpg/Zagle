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
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SecureSessionStore {

    private static final String ALIAS = "zajel_session_key";
    private static final String PREFS = "zajel_session";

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
                        "Android failed to persist the session preferences"
                );
            }

        } catch (Exception error) {
            throw new IllegalStateException(
                    "Unable to encrypt and save the session",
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
            // Clearing local preferences must remain possible.
        }
    }

    private String seal(String value) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.ENCRYPT_MODE,
                key(),
                new GCMParameterSpec(128, iv)
        );

        byte[] plain = (value == null ? "" : value)
                .getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = cipher.doFinal(plain);

        byte[] combined = new byte[iv.length + encrypted.length];

        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(
                encrypted, 0, combined, iv.length, encrypted.length
        );

        return Base64.encodeToString(combined, Base64.NO_WRAP);
    }

    private String open(String value) throws Exception {
        byte[] combined = Base64.decode(value, Base64.NO_WRAP);

        if (combined.length < 13) {
            throw new IllegalArgumentException(
                    "Invalid encrypted session value"
            );
        }

        byte[] iv = new byte[12];
        System.arraycopy(combined, 0, iv, 0, iv.length);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                new GCMParameterSpec(128, iv)
        );

        byte[] decrypted = cipher.doFinal(
                combined, 12, combined.length - 12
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
                    return ((KeyStore.SecretKeyEntry) entry)
                            .getSecretKey();
                }
            } catch (Exception ignored) {
                // Attempt to recreate an unusable local key below.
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
                    "Android Keystore did not generate a session key"
            );
        }

        return generated;
    }
                         }
    
