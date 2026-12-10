package com.zajel.app;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.domain.AppNotification;

import java.util.List;

public final class NotificationsActivity extends Activity {

    private AppContainer container;

    private LinearLayout root;
    private LinearLayout notificationsList;
    private TextView status;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int cardColor;
    private int divider;
    private int accentText;

    private boolean loading;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private int color(int resourceId) {
        return getResources().getColor(resourceId);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();

        container = ((ZajelApplication) getApplication())
                .container();

        createChannel();
        render();
        load();
    }

    private void loadColors() {
        ink = color(R.color.zajel_ink);
        muted = color(R.color.zajel_muted);
        accent = color(R.color.zajel_accent);
        background = color(R.color.zajel_background);
        cardColor = color(R.color.zajel_card);
        divider = color(R.color.zajel_divider);
        accentText = color(R.color.zajel_accent_text);
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(background);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        root.setBackgroundColor(background);

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        setContentView(scroll);

        TextView title = text("الإشعارات", 27, ink, true);
        title.setPadding(0, dp(8), 0, dp(8));
        root.addView(title);

        TextView subtitle = text(
                "تابع آخر الإشعارات والتحديثات",
                14,
                muted,
                false
        );
        root.addView(subtitle);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(12), 0, dp(12));

        Button refreshButton = button("تحديث");
        actions.addView(
                refreshButton,
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                )
        );

        refreshButton.setOnClickListener(v -> load());

        Button settingsButton = button("الإعدادات");
        LinearLayout.LayoutParams settingsParams =
                new LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1
                );
        settingsParams.setMargins(dp(8), 0, 0, 0);

        actions.addView(settingsButton, settingsParams);

        settingsButton.setOnClickListener(v ->
                startActivity(new Intent(
                        this,
                        NotificationSettingsActivity.class
                ))
        );

        root.addView(actions);

        View separator = new View(this);
        separator.setBackgroundColor(divider);

        root.addView(separator, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
        ));

        status = text("جارٍ تحميل الإشعارات...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(22), dp(8), dp(22));
        root.addView(status);

        notificationsList = new LinearLayout(this);
        notificationsList.setOrientation(LinearLayout.VERTICAL);

        root.addView(notificationsList);
    }

    private void load() {
        if (loading) {
            return;
        }

        loading = true;

        notificationsList.removeAllViews();
        status.setVisibility(View.VISIBLE);
        status.setText("جارٍ تحميل الإشعارات...");

        container.notifications.list(
                new com.zajel.app.data.NotificationRepository.Callback<
                        List<AppNotification>>() {

                    @Override
                    public void success(List<AppNotification> rows) {
                        runOnUiThread(() -> {
                            loading = false;
                            notificationsList.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText(
                                        "لا توجد إشعارات لعرضها حاليًا"
                                );
                                status.setVisibility(View.VISIBLE);
                                return;
                            }

                            status.setVisibility(View.GONE);

                            for (AppNotification notification : rows) {
                                if (notification != null) {
                                    addNotification(notification);
                                }
                            }

                            if (notificationsList.getChildCount() == 0) {
                                status.setText(
                                        "لا توجد إشعارات لعرضها حاليًا"
                                );
                                status.setVisibility(View.VISIBLE);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            notificationsList.removeAllViews();

                            status.setVisibility(View.VISIBLE);
                            status.setText(
                                    "تعذر تحميل الإشعارات. تحقق من الاتصال ثم حاول مجددًا."
                            );
                        });
                    }
                }
        );
    }

    private void addNotification(AppNotification notification) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(16), dp(12), dp(16), dp(12));
        item.setBackground(rounded(cardColor, dp(14)));

        LinearLayout.LayoutParams itemParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                );

        itemParams.bottomMargin = dp(10);

        TextView title = text(
                safe(notification.title, "إشعار"),
                16,
                ink,
                true
        );

        item.addView(title);

        String bodyValue = safe(notification.body, "");

        if (!bodyValue.isEmpty()) {
            TextView body = text(
                    bodyValue,
                    14,
                    muted,
                    false
            );

            body.setPadding(0, dp(5), 0, 0);
            item.addView(body);
        }

        notificationsList.addView(item, itemParams);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager =
                    getSystemService(NotificationManager.class);

            if (manager == null) {
                return;
            }

            NotificationChannel channel =
                    new NotificationChannel(
                            "zajel_general",
                            "إشعارات زاجل",
                            NotificationManager.IMPORTANCE_DEFAULT
                    );

            channel.setDescription(
                    "الإشعارات العامة الخاصة بتطبيق زاجل"
            );

            manager.createNotificationChannel(channel);
        }
    }

    private TextView text(
            String value,
            int size,
            int textColor,
            boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(textColor);
        view.setGravity(Gravity.RIGHT);

        if (bold) {
            view.setTypeface(
                    android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD
            );
        }

        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);

        view.setText(label);
        view.setTextSize(14);
        view.setAllCaps(false);
        view.setSingleLine(false);
        view.setMinHeight(dp(48));
        view.setPadding(dp(8), dp(6), dp(8), dp(6));
        view.setTextColor(accentText);
        view.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent)
        );

        return view;
    }

    private GradientDrawable rounded(int fillColor, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), divider);
        return drawable;
    }

    private String safe(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }

        return value.trim();
    }
    }
            
