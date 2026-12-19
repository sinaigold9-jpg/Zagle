package com.zajel.app;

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
import com.zajel.app.core.ThemeManager;

/**
 * إعدادات الملف الشخصي: المظهر، الحساب، الخصوصية والأمان، تسجيل الخروج.
 */
public final class ProfileSettingsActivity extends BaseActivity {

    private AppContainer container;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int card;
    private int input;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        input = getColor(R.color.zajel_input);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();

        if (container.auth.current() == null) {
            openLogin();
            return;
        }

        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        // الشريط العلوي
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(4), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = text("الإعدادات", 19, ink, true);
        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(20), dp(16), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // قسم المظهر
        content.addView(sectionTitle("المظهر"));

        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        themeCard.setBackground(round(card, dp(16), true));
        themeCard.addView(buildThemeSelector());

        content.addView(themeCard, new LinearLayout.LayoutParams(-1, -2));

        // قسم الحساب (جديد)
        content.addView(sectionTitle("الحساب"));

        content.addView(
                navigationRow(
                        "الحساب",
                        "الاسم واسم المستخدم والبريد ورقم الهاتف",
                        AccountActivity.class),
                new LinearLayout.LayoutParams(-1, -2));

        // قسم الخصوصية والأمان
        content.addView(sectionTitle("الخصوصية والأمان"));

        content.addView(
                navigationRow(
                        "الخصوصية والأمان",
                        "تحكم في من يراك وكيف يتواصل معك الآخرون",
                        PrivacySecurityActivity.class),
                new LinearLayout.LayoutParams(-1, -2));

        content.addView(
                navigationRow(
                        "الإشعارات",
                        "الرسائل والمجموعات والغرف والتنبيهات العامة",
                        NotificationSettingsActivity.class),
                new LinearLayout.LayoutParams(-1, -2));

        // تسجيل الخروج
        content.addView(sectionTitle("الجلسة"));

        TextView logout = text("تسجيل الخروج", 17, accentText, true);
        logout.setGravity(Gravity.CENTER);
        logout.setPadding(dp(16), dp(15), dp(16), dp(15));
        logout.setBackground(round(accent, dp(16), false));
        logout.setClickable(true);
        logout.setFocusable(true);
        logout.setOnClickListener(v -> confirmLogout());

        content.addView(logout, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    /** صف يفتح شاشة أخرى: عنوان ووصف وسهم. */
    private View navigationRow(
            String title,
            String hint,
            Class<? extends android.app.Activity> destination) {

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(round(card, dp(16), true));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        texts.addView(text(title, 16, ink, true));

        TextView hintView = text(hint, 13, muted, false);
        hintView.setPadding(0, dp(4), 0, 0);
        texts.addView(hintView);

        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(text("‹", 26, muted, false));

        row.setOnClickListener(v ->
                startActivity(new Intent(this, destination)));

        return row;
    }

    /** اختيار المظهر: حسب النظام / فاتح / داكن. */
    private View buildThemeSelector() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final int current = ThemeManager.getMode(this);

        int[] modes = {
                ThemeManager.MODE_SYSTEM,
                ThemeManager.MODE_LIGHT,
                ThemeManager.MODE_DARK
        };

        for (int i = 0; i < modes.length; i++) {
            final int mode = modes[i];
            boolean selected = mode == current;

            TextView chip = text(
                    ThemeManager.label(mode),
                    14,
                    selected ? accentText : ink,
                    true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(6), dp(11), dp(6), dp(11));
            chip.setBackground(
                    round(selected ? accent : input, dp(12), false));

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(0, -2, 1);
            params.setMargins(dp(3), 0, dp(3), 0);
            row.addView(chip, params);

            chip.setOnClickListener(v -> {
                if (mode == ThemeManager.getMode(this)) {
                    return;
                }

                ThemeManager.setMode(this, mode);
                recreate();
            });
        }

        return row;
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("تسجيل الخروج")
                .setMessage(
                        "هل تريد تسجيل الخروج من هذا الحساب "
                                + "والعودة إلى شاشة الدخول؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton(
                        "تسجيل الخروج", (dialog, which) -> {
                            try {
                                container.auth.signOut();
                                openLogin();
                            } catch (Exception error) {
                                new AlertDialog.Builder(this)
                                        .setTitle("تعذر تسجيل الخروج")
                                        .setMessage(
                                                "لم يتمكن التطبيق من مسح "
                                                        + "جلسة الحساب. "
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

    private TextView sectionTitle(String value) {
        TextView view = text(value, 14, muted, true);
        view.setPadding(dp(4), dp(22), dp(4), dp(8));
        return view;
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

    private GradientDrawable round(
            int color, int radius, boolean stroke) {

        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);

        if (stroke) {
            drawable.setStroke(dp(1), divider);
        }

        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
    }
