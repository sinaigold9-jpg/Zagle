package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Home screen and pending deep-link receiver.
 * Keeps incoming links until the destination is handled.
 */
public final class MainActivity extends Activity {

    private LinearLayout root;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        if (!isAuthenticated()) {
            openLogin();
            return;
        }

        showHome();
        handlePendingDeepLink();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (isAuthenticated()) {
            handlePendingDeepLink();
        } else {
            openLogin();
        }
    }

    private boolean isAuthenticated() {
        return ((ZajelApplication) getApplication())
                .container()
                .auth
                .current() != null;
    }

    private void openLogin() {
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );
        startActivity(intent);
        finish();
    }

    private void showHome() {
        ScrollView scroll = new ScrollView(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 60, 40, 30);
        root.setBackgroundColor(Color.WHITE);

        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("Zajel\nHome");
        title.setTextSize(26);
        title.setTextColor(Color.rgb(24, 45, 61));
        title.setPadding(0, 0, 0, 24);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(Color.rgb(55, 70, 85));
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(0, 8, 0, 16);
        root.addView(status);

        addNavigation("Explore", ExploreActivity.class);
        addNavigation("Contacts", ContactsActivity.class);
        addNavigation("Notifications", NotificationsActivity.class);
        addNavigation("Channels", ChannelsActivity.class);
        addNavigation("Communities", CommunitiesActivity.class);
        addNavigation("Privacy & Security", PrivacySecurityActivity.class);
        addNavigation("Backup", BackupActivity.class);
        addNavigation("File manager", FileManagerActivity.class);
    }

    private void handlePendingDeepLink() {
        String pendingUrl =
                DeepLinkActivity.getPendingDeepLink(this);

        if (pendingUrl == null || pendingUrl.trim().isEmpty()) {
            return;
        }

        status.setText(" جارٍ التحقق من الرابط.");

        showPendingLinkDialog(pendingUrl);
    }

    private void showPendingLinkDialog(String pendingUrl) {
        new AlertDialog.Builder(this)
                .setTitle("رابط مشاركة")
                .setMessage(
                        "استلم التطبيق الرابط التالي:\n\n"
                                + pendingUrl
                                + "\n\nتم الاحتفاظ بالرابط حتى لا تضيع وجهته."
                )
                .setPositiveButton("حسنًا", (dialog, which) -> {
                    status.setText(
                            "الرابط محفوظ. لم يتم فتح المحتوى بعد."
                    );
                })
                .setNegativeButton("إغلاق", null)
                .setOnCancelListener(dialog -> {
                    status.setText("الرابط محفوظ.");
                })
                .show();
    }

    private void addNavigation(
            String label,
            Class<? extends Activity> destination
    ) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> {
            startActivity(
                    new Intent(MainActivity.this, destination)
            );
        });

        root.addView(
                button,
                new LinearLayout.LayoutParams(
                        -1,
                        -2
                )
        );
    }
}
