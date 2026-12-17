package com.zajel.app.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

public final class BiometricHelper {

    public interface Callback {
        void onSuccess();

        void onFailure();
    }

    private static final String PREFS_NAME = "zajel_security";
    private static final String KEY_ENABLED = "biometric_lock";

    private BiometricHelper() {
    }

    @SuppressWarnings("deprecation")
    public static boolean isSupported(Context context) {
        if (Build.VERSION.SDK_INT < 29) {
            return false;
        }

        BiometricManager manager =
                context.getSystemService(BiometricManager.class);

        if (manager == null) {
            return false;
        }

        int result;

        if (Build.VERSION.SDK_INT >= 30) {
            result = manager.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG);
        } else {
            result = manager.canAuthenticate();
        }

        return result == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    public static void authenticate(
            Activity activity,
            String title,
            Callback callback) {

        if (callback == null) {
            return;
        }

        if (Build.VERSION.SDK_INT < 29 || !isSupported(activity)) {
            callback.onFailure();
            return;
        }

        try {
            BiometricPrompt.Builder builder =
                    new BiometricPrompt.Builder(activity)
                            .setTitle(title)
                            .setNegativeButton(
                                    "إلغاء",
                                    activity.getMainExecutor(),
                                    (dialog, which) -> callback.onFailure());

            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG);
            }

            builder.build().authenticate(
                    new CancellationSignal(),
                    activity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            callback.onSuccess();
                        }

                        @Override
                        public void onAuthenticationError(
                                int errorCode,
                                CharSequence errString) {
                            callback.onFailure();
                        }
                    });

        } catch (Exception error) {
            callback.onFailure();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE);
    }
}
