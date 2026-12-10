package com.zajel.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

public final class ProfileActivity extends Activity {

    private AppContainer container;
    private LinearLayout content;
    private TextView profileName;
    private TextView username;
    private TextView email;
    private TextView userId;
    private TextView profileStatus;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int input;
    private int accentText;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        input = getColor(R.color.zajel_input);
        accentText = getColor(R.color.zajel_accent_text);

        container = ((ZajelApplication) getApplication()).container();

        UserSession session = container.auth.current();

        if (session == null) {
            openLogin();
            return;
        }

        buildScreen(session);
        loadProfile();
    }

    private void buildScreen(UserSession session) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(28));
        content.setBackgroundColor(background);

        scroll.addView(content);
        setContentView(scroll);

        TextView back = text("‹  رجوع", 17, accent, true);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(0, dp(8), 0, dp(16));
        content.addView(back);
        back.setOnClickListener(v -> finish());

        TextView heading = text("الملف الشخصي", 26, ink, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(12), 0, dp(20));
        content.addView(heading);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(20), dp(18), dp(20));
        card.setBackground(round(surface, dp(20)));

        content.addView(card, new LinearLayout.LayoutParams(
                -1, -2));

        TextView avatar = text("ز", 38, accent, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(input, dp(50)));

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(88), dp(88));
        avatarParams.gravity = Gravity.CENTER;
        avatarParams.bottomMargin = dp(12);
        card.addView(avatar, avatarParams);

        profileName = text("جارٍ تحميل الاسم...", 21, ink, true);
        profileName.setGravity(Gravity.CENTER);
        card.addView(profileName);

        username = text("", 15, muted, false);
        username.setGravity(Gravity.CENTER);
        username.setPadding(0, dp(4), 0, dp(18));
        card.addView(username);

        addDivider(card);

        addLabel(card, "البريد الإلكتروني أو رقم الهاتف");
        email = text(displayValue(session.email), 15, ink, false);
        card.addView(email);

        addDivider(card);

        addLabel(card, "معرّف المستخدم");
        userId = text(displayValue(session.userId), 13, muted, false);
        userId.setTextIsSelectable(true);
        card.addView(userId);

        profileStatus = text(
                "جارٍ تحميل بيانات الملف الشخصي...",
                13, muted, false);
        profileStatus.setPadding(0, dp(12), 0, dp(4));
        card.addView(profileStatus);

        TextView logout = text(
                "تسجيل الخروج", 17, accentText, true);
        logout.setGravity(Gravity.CENTER);
        logout.setPadding(dp(16), dp(15), dp(16), dp(15));
        logout.setBackground(round(accent, dp(16)));

        LinearLayout.LayoutParams logoutParams =
                new LinearLayout.LayoutParams(-1, -2);
        logoutParams.topMargin = dp(22);
        content.addView(logout, logoutParams);

        logout.setOnClickListener(v -> confirmLogout());

        TextView note = text(
                "يمكنك تسجيل الدخول بحساب آخر بعد تسجيل الخروج.",
                13, muted, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(8), dp(12), dp(8), 0);
        content.addView(note);
    }

    private void loadProfile() {
        container.profiles.get(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (profile == null) {
                                showProfileFallback(
                                        "لم تُرجع الخدمة بيانات الملف الشخصي.");
                                return;
                            }

                            String name = nonEmpty(
                                    profile.displayName, "مستخدم زاجل");

                            profileName.setText(name);

                            username.setText(
                                    profile.username == null
                                            || profile.username.trim().isEmpty()
                                            ? "لم يتم تعيين اسم مستخدم"
                                            : "@" + profile.username.trim());

                            profileStatus.setText(
                                    "تم تحميل بيانات الملف الشخصي.");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            showProfileFallback(
                                    "تعذر تحميل بيانات الملف الشخصي. "
                                            + "بيانات الحساب الأساسية ظاهرة أدناه.");
                        });
                    }
                });
    }

    private void showProfileFallback(String message) {
        profileName.setText("مستخدم زاجل");
        username.setText("بيانات الاسم غير متاحة");
        profileStatus.setText(message);
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("تسجيل الخروج")
                .setMessage(
                        "هل تريد تسجيل الخروج من هذا الحساب "
                                + "والعودة إلى شاشة الدخول؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تسجيل الخروج", (dialog, which) -> {
                    try {
                        container.auth.signOut();
                        openLogin();
                    } catch (Exception error) {
                        new AlertDialog.Builder(this)
                                .setTitle("تعذر تسجيل الخروج")
                                .setMessage(
                                        "لم يتمكن التطبيق من مسح جلسة الحساب. "
                                                + "حاول مرة أخرى.")
                                .setPositiveButton("حسنًا", null)
                                .show();
                    }
                })
                .show();
    }

    private void openLogin() {
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    private void addLabel(LinearLayout parent, String value) {
        TextView label = text(value, 13, muted, false);
        label.setPadding(0, dp(12), 0, dp(5));
        parent.addView(label);
    }

    private void addDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(getColor(R.color.zajel_divider));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, dp(1));
        params.topMargin = dp(12);
        parent.addView(line, params);
    }

    private String displayValue(String value) {
        return value == null || value.trim().isEmpty()
                ? "غير متاح"
                : value.trim();
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback
                : value.trim();
    }

    private TextView text(
            String value, float size, int color, boolean bold) {

        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }
}
