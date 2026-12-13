package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.ThemeManager;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

public final class ProfileActivity extends BaseActivity {

    private AppContainer container;
    private TextView profileName;
    private TextView username;
    private TextView profileStatus;
    private TextView editUsernameButton;
    private Profile currentProfile;
    private boolean profileLoaded;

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

        LinearLayout content = new LinearLayout(this);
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
        content.addView(card,
                new LinearLayout.LayoutParams(-1, -2));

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

        username = text("جارٍ تحميل اسم المستخدم...", 15, muted, false);
        username.setGravity(Gravity.CENTER);
        username.setPadding(0, dp(4), 0, dp(10));
        card.addView(username);

        editUsernameButton =
                text("تعيين اسم مستخدم اختياري", 15, accent, true);
        editUsernameButton.setGravity(Gravity.CENTER);
        editUsernameButton.setPadding(
                dp(12), dp(11), dp(12), dp(11));
        editUsernameButton.setBackground(round(input, dp(14)));
        card.addView(editUsernameButton);
        editUsernameButton.setOnClickListener(
                v -> showUsernameEditor());

        addDivider(card);

        addLabel(card, "البريد الإلكتروني أو رقم الهاتف");
        TextView email = text(
                displayValue(session.email), 15, ink, false);
        card.addView(email);

        addDivider(card);

        addLabel(card, "المظهر");
        card.addView(buildThemeSelector());

        // المعرّف الداخلي محفوظ في النظام ولا يظهر للمستخدم.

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
                "اسم المستخدم اختياري ويمكن تركه فارغًا. "
                        + "يمكنك تسجيل الدخول بحساب آخر بعد تسجيل الخروج.",
                13, muted, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(8), dp(12), dp(8), 0);
        content.addView(note);
    }

    /**
     * اختيار المظهر: حسب النظام / فاتح / داكن.
     * الأزرار تحتفظ بألوان التطبيق في كل الأوضاع.
     */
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
                    round(selected ? accent : input, dp(12)));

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

                            currentProfile = profile;
                            profileLoaded = true;

                            profileName.setText(nonEmpty(
                                    profile.displayName, "مستخدم زاجل"));

                            renderUsername();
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
                                            + "حاول تحديث الصفحة لاحقًا.");
                        });
                    }
                });
    }

    private void renderUsername() {
        String value = currentProfile == null
                ? null : currentProfile.username;

        if (value == null || value.trim().isEmpty()) {
            username.setText("لم يتم تعيين اسم مستخدم");
            editUsernameButton.setText(
                    "تعيين اسم مستخدم اختياري");
        } else {
            username.setText(
                    "@" + value.trim().replaceFirst("^@", ""));
            editUsernameButton.setText("تعديل اسم المستخدم");
        }
    }

    private void showUsernameEditor() {
        if (!profileLoaded || currentProfile == null) {
            new AlertDialog.Builder(this)
                    .setMessage(
                            "انتظر حتى يتم تحميل بيانات الملف الشخصي.")
                    .setPositiveButton("حسنًا", null)
                    .show();
            return;
        }

        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint("مثال: mohamed_123");

        String oldValue = currentProfile.username == null
                ? ""
                : currentProfile.username.replaceFirst("^@", "");

        field.setText(oldValue);
        field.setSelection(field.getText().length());

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(field,
                new LinearLayout.LayoutParams(-1, -2));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("اسم المستخدم")
                .setMessage(
                        "اختياري: من 3 إلى 24 حرفًا. "
                                + "استخدم الحروف الإنجليزية والأرقام "
                                + "والشرطة السفلية فقط. "
                                + "يمكنك تركه فارغًا لإزالته.")
                .setView(wrapper)
                .setNegativeButton("إلغاء", null)
                .setNeutralButton("إزالة الاسم", null)
                .setPositiveButton("حفظ", null)
                .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                    .setOnClickListener(v -> {
                        dialog.dismiss();
                        saveUsername("");
                    });

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String value = field.getText()
                                .toString().trim()
                                .replaceFirst("^@", "");

                        if (!value.isEmpty()
                                && !value.matches(
                                        "[A-Za-z0-9_]{3,24}")) {
                            field.setError(
                                    "استخدم 3–24 حرفًا إنجليزيًا "
                                            + "أو رقمًا أو _");
                            return;
                        }

                        dialog.dismiss();
                        saveUsername(value);
                    });
        });

        dialog.show();
    }

    private void saveUsername(String value) {
        if (currentProfile == null) {
            return;
        }

        profileStatus.setText("جارٍ حفظ اسم المستخدم...");
        editUsernameButton.setEnabled(false);

        String displayName = currentProfile.displayName;
        String avatarUrl = currentProfile.avatarUrl;

        container.profiles.update(
                value,
                displayName,
                avatarUrl,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (profile != null) {
                                currentProfile = profile;
                            } else {
                                currentProfile = new Profile(
                                        currentProfile.id,
                                        value,
                                        displayName,
                                        avatarUrl);
                            }

                            renderUsername();
                            profileStatus.setText(
                                    "تم حفظ اسم المستخدم.");
                            editUsernameButton.setEnabled(true);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            profileStatus.setText(
                                    "تعذر حفظ اسم المستخدم. "
                                            + "قد يكون الاسم مستخدمًا "
                                            + "أو أن هناك مشكلة في الاتصال.");
                            editUsernameButton.setEnabled(true);
                        });
                    }
                });
    }

    private void showProfileFallback(String message) {
        profileName.setText("مستخدم زاجل");
        username.setText("تعذر تحميل اسم المستخدم");
        editUsernameButton.setEnabled(false);
        editUsernameButton.setAlpha(0.5f);
        profileStatus.setText(message);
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

    private void addLabel(LinearLayout parent, String value) {
        TextView label = text(value, 13, muted, false);
        label.setPadding(0, dp(12), 0, dp(5));
        parent.addView(label);
    }

    private void addDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(
                getColor(R.color.zajel_divider));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, dp(1));
        params.topMargin = dp(12);
        parent.addView(line, params);
    }

    private String displayValue(String value) {
        return value == null || value.trim().isEmpty()
                ? "غير متاح" : value.trim();
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback : value.trim();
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
