
package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;

/**
 * Receives verified HTTPS App Links and preserves the requested destination
 * until the authentication and destination-routing flow consumes it.
 */
public final class DeepLinkActivity extends Activity {

    public static final String PREFS_NAME = "zajel_deep_links";
    public static final String KEY_PENDING_URL = "pending_deep_link";

    private static final String ALLOWED_HOST = "zagle.pages.dev";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();

        if (!isValidDeepLink(uri)) {
            finish();
            return;
        }

        savePendingDeepLink(uri);

        Intent destination;

        if (((ZajelApplication) getApplication())
                .container()
                .auth
                .current() == null) {

            destination = new Intent(this, AuthActivity.class);

        } else {

            destination = new Intent(this, MainActivity.class);
        }

        destination.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        startActivity(destination);
        finish();
    }

    private boolean isValidDeepLink(Uri uri) {
        if (uri == null) {
            return false;
        }

        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return false;
        }

        if (!ALLOWED_HOST.equalsIgnoreCase(uri.getHost())) {
            return false;
        }

        if (uri.getUserInfo() != null || uri.getPort() != -1) {
            return false;
        }

        String path = uri.getPath();

        return path != null
                && !path.isEmpty()
                && !"/".equals(path);
    }

    private void savePendingDeepLink(Uri uri) {
        SharedPreferences preferences =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        preferences.edit()
                .putString(KEY_PENDING_URL, uri.toString())
                .apply();
    }

    /**
     * Reads the pending destination.
     * The destination-routing layer should call this after authentication.
     */
    public static String getPendingDeepLink(Activity activity) {
        SharedPreferences preferences =
                activity.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        return preferences.getString(KEY_PENDING_URL, null);
    }

    /**
     * Clears the destination after it has been successfully opened.
     */
    public static void clearPendingDeepLink(Activity activity) {
        SharedPreferences preferences =
                activity.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        preferences.edit()
                .remove(KEY_PENDING_URL)
                .apply();
    }
}
