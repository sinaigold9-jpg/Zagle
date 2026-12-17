package com.zajel.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.SecurityRepository;
import com.zajel.app.domain.PrivacySettings;

/** الخصوصية والأمان: مفاتيح فقط، والإعدادات تُفرض في قاعدة البيانات. */
public final class PrivacySecurityActivity extends BaseActivity {

    private AppContainer container;

    private Switch profileVisible;
    private Switch lastSeenVisible;
    private Switch readReceipts;
    private Switch contactsInvites;
    private Switch allowGroupInvites;

    private TextView status;
    private Button saveButton;
    private Button retryButton;

    private boolean loaded;
    private boolean saving;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int card;
    private int divider;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();

        render();
        load();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(18), dp(20), dp(28));
        root.setBackgroundColor(background);

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);

        TextView back = text("‹  رجوع", 17, accent, true);
        back.setPadding(0, dp(8), 0, dp(12));
        back.setOnClickListener(v -> finish());
        root.addView(back);

        TextView title = text("الخصوصية والأمان", 26, ink, true);
        title.setPadding(0, dp(4), 0, dp(16));
        root.addView(title);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.setBackground(rounded(card, dp(16)));

        profileVisible = toggle("ظهور ملفي الشخصي في الاستكشاف");
        lastSeenVisible = toggle("إظهار آخر ظهور");
        readReceipts = toggle("إشعارات القراءة");
        contactsInvites = toggle("السماح بدعوات جهات الاتصال");
        allowGroupInvites = toggle("السماح بدعوات المجموعات");

        box.addView(profileVisible);
        box.addView(line());
        box.addView(lastSeenVisible);
        box.addView(line());
        box.addView(readReceipts);
        box.addView(line());
        box.addView(contactsInvites);
        box.addView(line());
        box.addView(allowGroupInvites);

        root.addView(box, new LinearLayout.LayoutParams(-1, -2));

        saveButton = button("حفظ");
        saveButton.setOnClickListener(v -> save());

        LinearLayout.LayoutParams saveParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        saveParams.topMargin = dp(14);
        root.addView(saveButton, saveParams);

        retryButton = button("إعادة المحاولة");
        retryButton.setVisibility(View.GONE);
        retryButton.setOnClickListener(v -> {
            retryButton.setVisibility(View.GONE);
            load();
        });

        LinearLayout.LayoutParams retryParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        retryParams.topMargin = dp(8);
        root.addView(retryButton, retryParams);

        status = text("", 13, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(12), 0, 0);
        status.setVisibility(View.GONE);
        root.addView(status);

        setControlsEnabled(false);
    }

    private void load() {
        showStatus("جارٍ التحميل...");

        container.security.privacySettings(
                new SecurityRepository.Callback<PrivacySettings>() {
                    @Override
                    public void success(PrivacySettings value) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            profileVisible.setChecked(
                                    value.profileVisible);
                            lastSeenVisible.setChecked(
                                    value.lastSeenVisible);
                            readReceipts.setChecked(value.readReceipts);
                            contactsInvites.setChecked(
                                    value.contactsInvites);
                            allowGroupInvites.setChecked(
                                    value.allowGroupInvites);

                            loaded = true;
                            setControlsEnabled(true);
                            showStatus("");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            loaded = false;
                            setControlsEnabled(false);
                            showStatus("تعذر تحميل الإعدادات.");
                            retryButton.setVisibility(View.VISIBLE);
                        });
                    }
                });
    }

    private void save() {
        if (!loaded || saving) {
            return;
        }

        saving = true;
        setControlsEnabled(false);
        showStatus("جارٍ الحفظ...");

        PrivacySettings value = new PrivacySettings(
                profileVisible.isChecked(),
                lastSeenVisible.isChecked(),
                readReceipts.isChecked(),
                contactsInvites.isChecked(),
                allowGroupInvites.isChecked());

        container.security.updatePrivacySettings(
                value,
                new SecurityRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            saving = false;
                            setControlsEnabled(true);
                            showStatus("تم الحفظ");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            saving = false;
                            setControlsEnabled(true);
                            showStatus("تعذر الحفظ. لم تتغير الإعدادات.");
                        });
                    }
                });
    }

    private void setControlsEnabled(boolean enabled) {
        profileVisible.setEnabled(enabled);
        lastSeenVisible.setEnabled(enabled);
        readReceipts.setEnabled(enabled);
        contactsInvites.setEnabled(enabled);
        allowGroupInvites.setEnabled(enabled);

        saveButton.setEnabled(enabled);
        saveButton.setAlpha(enabled ? 1f : 0.5f);
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(
                message == null || message.isEmpty()
                        ? View.GONE : View.VISIBLE);
    }

    private boolean alive() {
        return !isFinishing() && !isDestroyed();
    }

    private Switch toggle(String label) {
        Switch value = new Switch(this);
        value.setText(label);
        value.setTextSize(16);
        value.setTextColor(ink);
        value.setPadding(dp(4), dp(14), dp(4), dp(14));

        int[][] states = new int[][] {
                new int[] { android.R.attr.state_checked },
                new int[] { }
        };

        value.setThumbTintList(new ColorStateList(
                states, new int[] { accent, muted }));

        value.setTrackTintList(new ColorStateList(
                states, new int[] {
                        withAlpha(accent, 0x66),
                        withAlpha(muted, 0x55)
                }));

        return value;
    }

    private View line() {
        View view = new View(this);
        view.setBackgroundColor(divider);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(1)));
        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(15);
        view.setTextColor(accentText);
        view.setBackgroundTintList(ColorStateList.valueOf(accent));
        return view;
    }

    private TextView text(
            String value, float size, int color, boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), divider);
        return drawable;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
    }
