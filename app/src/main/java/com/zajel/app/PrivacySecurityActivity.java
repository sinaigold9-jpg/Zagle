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
import com.zajel.app.domain.SessionDevice;

import java.util.List;

/** Native Privacy Center and Security Center (theme aware: light / dark). */
public final class PrivacySecurityActivity extends BaseActivity {

    private AppContainer container;

    private LinearLayout sessionsBox;
    private Switch profileVisible;
    private Switch lastSeenVisible;
    private Switch readReceipts;
    private Switch contactsInvites;
    private Switch allowGroupInvites;

    private TextView privacyStatus;
    private TextView sessionsStatus;
    private Button saveButton;
    private Button retryButton;

    private boolean privacyLoaded;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int card;
    private int divider;
    private int input;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();

        container = ((ZajelApplication) getApplication()).container();

        render();
        loadPrivacy();
        loadSessions();
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);
        input = getColor(R.color.zajel_input);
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
        title.setPadding(0, dp(4), 0, dp(4));
        root.addView(title);

        TextView subtitle = text(
                "تحكم في من يراك وكيف يتواصل معك الآخرون",
                14, muted, false);
        subtitle.setPadding(0, 0, 0, dp(16));
        root.addView(subtitle);

        // بطاقة إعدادات الخصوصية
        LinearLayout privacyCard = new LinearLayout(this);
        privacyCard.setOrientation(LinearLayout.VERTICAL);
        privacyCard.setPadding(dp(16), dp(8), dp(16), dp(8));
        privacyCard.setBackground(rounded(card, dp(16), true));

        profileVisible = toggle("ظهور ملفي الشخصي في الاستكشاف");
        lastSeenVisible = toggle("إظهار آخر ظهور");
        readReceipts = toggle("إشعارات القراءة");
        contactsInvites = toggle("السماح بدعوات جهات الاتصال");
        allowGroupInvites = toggle("السماح بدعوات المجموعات");

        privacyCard.addView(profileVisible);
        privacyCard.addView(line());
        privacyCard.addView(lastSeenVisible);
        privacyCard.addView(line());
        privacyCard.addView(readReceipts);
        privacyCard.addView(line());
        privacyCard.addView(contactsInvites);
        privacyCard.addView(line());
        privacyCard.addView(allowGroupInvites);

        root.addView(privacyCard, new LinearLayout.LayoutParams(-1, -2));

        saveButton = button("حفظ إعدادات الخصوصية");
        saveButton.setEnabled(false);
        saveButton.setAlpha(0.5f);
        saveButton.setOnClickListener(v -> savePrivacy());

        LinearLayout.LayoutParams saveParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        saveParams.topMargin = dp(14);
        root.addView(saveButton, saveParams);

        retryButton = button("إعادة المحاولة");
        retryButton.setVisibility(View.GONE);
        retryButton.setOnClickListener(v -> {
            retryButton.setVisibility(View.GONE);
            loadPrivacy();
            loadSessions();
        });

        LinearLayout.LayoutParams retryParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        retryParams.topMargin = dp(8);
        root.addView(retryButton, retryParams);

        privacyStatus = text("جارٍ تحميل الإعدادات...", 13, muted, false);
        privacyStatus.setPadding(0, dp(10), 0, dp(4));
        root.addView(privacyStatus);

        // الأجهزة المتصلة
        TextView sessionsTitle = text("الأجهزة المتصلة", 19, ink, true);
        sessionsTitle.setPadding(0, dp(24), 0, dp(8));
        root.addView(sessionsTitle);

        sessionsStatus = text("جارٍ تحميل الأجهزة...", 13, muted, false);
        sessionsStatus.setPadding(0, 0, 0, dp(8));
        root.addView(sessionsStatus);

        sessionsBox = new LinearLayout(this);
        sessionsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(sessionsBox, new LinearLayout.LayoutParams(-1, -2));
    }

    private void loadPrivacy() {
        privacyStatus.setText("جارٍ تحميل الإعدادات...");

        container.security.privacySettings(
                new SecurityRepository.Callback<PrivacySettings>() {
                    @Override
                    public void success(PrivacySettings value) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            profileVisible.setChecked(value.profileVisible);
                            lastSeenVisible.setChecked(value.lastSeenVisible);
                            readReceipts.setChecked(value.readReceipts);
                            contactsInvites.setChecked(value.contactsInvites);
                            allowGroupInvites.setChecked(value.allowGroupInvites);

                            privacyLoaded = true;
                            setControlsEnabled(true);
                            privacyStatus.setText("تم تحميل الإعدادات");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            privacyLoaded = false;
                            setControlsEnabled(false);
                            privacyStatus.setText(
                                    "تعذر تحميل إعدادات الخصوصية. "
                                            + "تحقق من الاتصال ومن تنفيذ SQL الخاص "
                                            + "بالخصوصية في Supabase.");
                            retryButton.setVisibility(View.VISIBLE);
                        });
                    }
                });
    }

    private void savePrivacy() {
        if (!privacyLoaded) {
            privacyStatus.setText("لم تُحمَّل الإعدادات بعد.");
            return;
        }

        privacyStatus.setText("جارٍ حفظ الإعدادات...");
        saveButton.setEnabled(false);
        saveButton.setAlpha(0.5f);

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
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            saveButton.setEnabled(true);
                            saveButton.setAlpha(1f);
                            privacyStatus.setText("تم حفظ إعدادات الخصوصية");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            saveButton.setEnabled(true);
                            saveButton.setAlpha(1f);
                            privacyStatus.setText(
                                    "تعذر حفظ إعدادات الخصوصية. "
                                            + "تحقق من الاتصال ثم حاول مجددًا.");
                        });
                    }
                });
    }

    private void loadSessions() {
        sessionsStatus.setText("جارٍ تحميل الأجهزة...");
        sessionsBox.removeAllViews();

        container.security.sessions(
                new SecurityRepository.Callback<List<SessionDevice>>() {
                    @Override
                    public void success(List<SessionDevice> values) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            sessionsBox.removeAllViews();

                            if (values == null || values.isEmpty()) {
                                sessionsStatus.setText(
                                        "لا توجد جلسات نشطة مسجلة");
                                return;
                            }

                            sessionsStatus.setText(
                                    "عدد الأجهزة: " + values.size());

                            for (SessionDevice value : values) {
                                if (value != null) {
                                    addSession(value);
                                }
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            sessionsBox.removeAllViews();
                            sessionsStatus.setText(
                                    "تعذر تحميل الأجهزة المتصلة.");
                            retryButton.setVisibility(View.VISIBLE);
                        });
                    }
                });
    }

    private void addSession(SessionDevice value) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        item.setBackground(rounded(card, dp(14), true));

        String name = value.deviceName == null || value.deviceName.isEmpty()
                ? "جهاز" : value.deviceName;

        TextView title = text(
                (value.current ? "هذا الجهاز • " : "")
                        + name + " • " + value.platform,
                15, ink, true);
        item.addView(title);

        String state = value.revoked ? "  (ملغاة)" : "";

        TextView meta = text(
                "آخر ظهور: " + value.lastSeenAt + state,
                12, muted, false);
        meta.setPadding(0, dp(4), 0, 0);
        item.addView(meta);

        if (!value.current && !value.revoked) {
            Button revoke = button("إلغاء الجلسة");

            LinearLayout.LayoutParams revokeParams =
                    new LinearLayout.LayoutParams(-1, dp(44));
            revokeParams.topMargin = dp(10);
            item.addView(revoke, revokeParams);

            revoke.setOnClickListener(v -> {
                revoke.setEnabled(false);
                revoke(value.id);
            });
        }

        LinearLayout.LayoutParams itemParams =
                new LinearLayout.LayoutParams(-1, -2);
        itemParams.bottomMargin = dp(10);
        sessionsBox.addView(item, itemParams);
    }

    private void revoke(String sessionId) {
        sessionsStatus.setText("جارٍ إلغاء الجلسة...");

        container.security.revokeSession(
                sessionId,
                new SecurityRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            loadSessions();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            sessionsStatus.setText("تعذر إلغاء الجلسة.");
                            loadSessions();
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

    private Switch toggle(String label) {
        Switch value = new Switch(this);
        value.setText(label);
        value.setTextSize(16);
        value.setTextColor(ink);
        value.setPadding(dp(4), dp(14), dp(4), dp(14));
        value.setEnabled(false);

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

    private GradientDrawable rounded(int color, int radius, boolean stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);

        if (stroke) {
            drawable.setStroke(dp(1), divider);
        }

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
