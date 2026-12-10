package com.zajel.app.data;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.auth.api.identity.AuthorizationClient;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;

import java.util.Collections;

/**
 * Requests the minimum Google Drive permission required by Zajel backups.
 *
 * The Activity using this class must forward its onActivityResult callback
 * to handleActivityResult().
 */
public final class GoogleDriveAuth {

    public static final int REQUEST_DRIVE_AUTH = 7301;

    private static final String DRIVE_APPDATA_SCOPE =
            "https://www.googleapis.com/auth/drive.appdata";

    public interface Callback {
        void onAuthorized(String accessToken);

        void onError(String message);
    }

    private final Activity activity;
    private final AuthorizationClient authorizationClient;

    public GoogleDriveAuth(Activity activity) {
        if (activity == null) {
            throw new IllegalArgumentException("Activity is required");
        }

        this.activity = activity;
        this.authorizationClient =
                Identity.getAuthorizationClient(activity);
    }

    /**
     * Starts Google's authorization flow.
     * Call this from the UI thread.
     */
    public void authorize(Callback callback) {
        if (callback == null) {
            throw new IllegalArgumentException("Callback is required");
        }

        AuthorizationRequest request =
                AuthorizationRequest.builder()
                        .setRequestedScopes(
                                Collections.singletonList(
                                        new Scope(DRIVE_APPDATA_SCOPE)
                                )
                        )
                        .build();

        authorizationClient.authorize(request)
                .addOnSuccessListener(result -> {
                    if (result == null) {
                        callback.onError(
                                "Google لم يُرجع نتيجة التفويض"
                        );
                        return;
                    }

                    if (result.hasResolution()) {
                        try {
                            IntentSender sender =
                                    result.getPendingIntent()
                                            .getIntentSender();

                            activity.startIntentSenderForResult(
                                    sender,
                                    REQUEST_DRIVE_AUTH,
                                    null,
                                    0,
                                    0,
                                    0
                            );

                        } catch (IntentSender.SendIntentException e) {
                            callback.onError(
                                    "تعذر فتح شاشة إذن Google: "
                                            + safeMessage(e)
                            );
                        }

                        return;
                    }

                    deliverToken(result, callback);
                })
                .addOnFailureListener(error ->
                        callback.onError(
                                "فشل طلب إذن Google: "
                                        + safeMessage(error)
                        )
                );
    }

    /**
     * Forward the Activity's onActivityResult here.
     */
    public void handleActivityResult(
            int requestCode,
            int resultCode,
            Intent data,
            Callback callback
    ) {
        if (requestCode != REQUEST_DRIVE_AUTH) {
            return;
        }

        if (callback == null) {
            return;
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            callback.onError(
                    "لم يتم منح إذن الوصول إلى Google Drive"
            );
            return;
        }

        try {
            AuthorizationResult result =
                    authorizationClient.getAuthorizationResultFromIntent(
                            data
                    );

            deliverToken(result, callback);

        } catch (ApiException e) {
            callback.onError(
                    "تعذر استلام إذن Google: " + safeMessage(e)
            );
        } catch (Exception e) {
            callback.onError(
                    "حدث خطأ أثناء إكمال تفويض Google: "
                            + safeMessage(e)
            );
        }
    }

    private void deliverToken(
            AuthorizationResult result,
            Callback callback
    ) {
        String token = result == null
                ? null
                : result.getAccessToken();

        if (token == null || token.trim().isEmpty()) {
            callback.onError(
                    "لم يُرجع Google رمز وصول صالحًا"
            );
            return;
        }

        callback.onAuthorized(token);
    }

    private static String safeMessage(Throwable error) {
        if (error == null
                || error.getMessage() == null
                || error.getMessage().trim().isEmpty()) {
            return "خطأ غير معروف";
        }

        return error.getMessage();
    }
}
