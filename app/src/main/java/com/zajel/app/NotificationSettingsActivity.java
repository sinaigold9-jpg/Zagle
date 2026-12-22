package com.zajel.app;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.domain.NotificationPreferences;

public final class NotificationSettingsActivity extends BaseActivity {

    private AppContainer container;
    private Switch enabled;
    private Switch messages;
    private Switch groups;
    private TextView status;
    private Button save;
    private NotificationPreferences loadedPreferences =
            new NotificationPreferences(true, true, true, true, true);

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();
        render();
        load();
    }

    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(16), dp(10));
        header.setBackgroundColor(surface);

        header.addView(createBackButton(accent));
        TextView title = text("الإشعارات", 15, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title,
                new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(header);

        View dividerLine = new View(this);
        dividerLine.setBackgroundColor(divider);
        root.addView(dividerLine,
                new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView description = text(
                "اختر أنواع الإشعارات التي تريد استلامها",
                14, muted, false);
        description.setPadding(dp(2), 0, dp(2), dp(14));
        content.addView(description);

        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(14), dp(6), dp(14), dp(6));
        options.setBackgroundColor(surface);

        enabled = toggle("تفعيل الإشعارات");
        messages = toggle("الرسائل");
        groups = toggle("المجموعات");
        options.addView(enabled);
        addDivider(options);
        options.addView(messages);
        addDivider(options);
        options.addView(groups);
        content.addView(options);

        status = text("", 13, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(14), 0, dp(8));
        content.addView(status);

        save = new Button(this);
        save.setText("حفظ");
        save.setAllCaps(false);
        save.setTextColor(getColor(R.color.zajel_accent_text));
        save.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent));
        save.setEnabled(false);
        save.setOnClickListener(v -> save());
        content.addView(save,
                new LinearLayout.LayoutParams(-1, dp(48)));

        setContentView(root);
    }

    private void addDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(divider);
        parent.addView(line,
                new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private Switch toggle(String label) {
        Switch result = new Switch(this);
        result.setText(label);
        result.setTextSize(15);
        result.setTextColor(ink);
        result.setPadding(0, dp(12), 0, dp(12));
        result.setButtonTintList(
                android.content.res.ColorStateList.valueOf(accent));
        return result;
    }

    private void load() {
        container.notifications.preferences(
                new com.zajel.app.data.NotificationRepository.Callback<
                        NotificationPreferences>() {
                    @Override
                    public void success(NotificationPreferences preferences) {
                        runOnUiThread(() -> {
                            loadedPreferences = preferences;
                            enabled.setChecked(preferences.enabled);
                            messages.setChecked(preferences.messages);
                            groups.setChecked(preferences.groups);
                            save.setEnabled(true);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> status.setText(
                                "تعذر تحميل الإعدادات. تحقق من اتصالك وحاول مجددًا."));
                    }
                });
    }

    private void save() {
        save.setEnabled(false);
        status.setText("جارٍ حفظ الإعدادات...");
        NotificationPreferences preferences = new NotificationPreferences(
                enabled.isChecked(),
                messages.isChecked(),
                groups.isChecked(),
                loadedPreferences.rooms,
                loadedPreferences.announcements);

        container.notifications.updatePreferences(
                preferences,
                new com.zajel.app.data.NotificationRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            loadedPreferences = preferences;
                            save.setEnabled(true);
                            status.setText("تم حفظ الإعدادات");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            save.setEnabled(true);
                            status.setText(
                                    "تعذر حفظ الإعدادات. تحقق من اتصالك وحاول مجددًا.");
                        });
                    }
                });
    }

    private TextView text(
            String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(view.getTypeface(),
                    android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
