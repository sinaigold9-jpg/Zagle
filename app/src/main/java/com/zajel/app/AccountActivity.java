package com.zajel.app;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.AccountRepository;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.data.TwoFactorRepository;
import com.zajel.app.domain.Profile;
import com.zajel.app.ui.BiometricHelper;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * صفحة الحساب: الاسم، اسم المستخدم، البريد والهاتف، تاريخ الميلاد،
 * والأمان (المصادقة الثنائية والبصمة). تغيير الاسم أو اسم المستخدم
 * يتطلب رمز تطبيق المصادقة، وقاعدة البيانات تفرض ذلك أيضًا.
 */
public final class AccountActivity extends BaseActivity {

    private static final int NAME_LOCK_DAYS = 45;
    private static final int USERNAME_LOCK_DAYS = 14;

    private static final String GENERIC =
            "تعذر إكمال العملية. حاول مرة أخرى.";

    private AppContainer container;

    private LinearLayout content;
    private TextView status;

    private EditText nameField;
    private Button saveNameButton;

    private EditText usernameField;
    private Button saveUsernameButton;

    private TextView emailValue;
    private TextView emailPending;
    private Button emailButton;

    private TextView phoneValue;
    private TextView phonePending;
    private Button phoneButton;

    private TextView birthDateValue;
    private Button saveBirthDateButton;
    private String birthDate = "";
    private TextView genderValue;
    private String gender = "";
    
    private TextView twoFactorValue;
    private Switch biometricSwitch;
    private boolean updatingSwitch;

    private Profile profile;
    private AccountRepository.AccountInfo info;
    private boolean busy;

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
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        buildScreen();

        Profile saved = container.profiles.cached();

        if (saved != null) {
            applyProfile(saved);
        }

        loadAll();
    }

    @Override
    protected void onResume() {
        super.onResume();

        // عند العودة من شاشة المصادقة الثنائية نحدّث حالتها.
        if (twoFactorValue != null) {
            loadTwoFactor();
        }
    }

    // ───────────── بناء الواجهة ─────────────

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);

        ImageButton back = createBackButton(accent);
        header.addView(back);

        header.addView(
                text("الحساب", 15, ink, true),
                new LinearLayout.LayoutParams(0, -2, 1f));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        status = text("", 13, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(12), dp(8), dp(4));
        status.setVisibility(View.GONE);
        content.addView(status);

        buildNameCard();
        buildUsernameCard();
        buildPrimaryCard();
        buildBirthDateCard();
        buildGenderCard();
        buildSecurityCard();

        setContentView(root);
    }

    private void buildNameCard() {
        LinearLayout box = section("الاسم");

        nameField = field("الاسم الظاهر");
        nameField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(nameField, new LinearLayout.LayoutParams(-1, -2));

        saveNameButton = button("حفظ الاسم");
        saveNameButton.setOnClickListener(v -> saveName());

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, dp(46));
        params.topMargin = dp(12);
        box.addView(saveNameButton, params);
    }

    private void buildUsernameCard() {
        LinearLayout box = section("اسم المستخدم");

        usernameField = field("مثال: mohamed_123");
        usernameField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(usernameField, new LinearLayout.LayoutParams(-1, -2));

        saveUsernameButton = button("حفظ اسم المستخدم");
        saveUsernameButton.setOnClickListener(v -> saveUsername());

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, dp(46));
        params.topMargin = dp(12);
        box.addView(saveUsernameButton, params);
    }

    private void buildPrimaryCard() {
        LinearLayout box = section("بيانات تسجيل الدخول");

        box.addView(text("البريد الإلكتروني", 13, muted, false));

        emailValue = text("", 15, ink, true);
        emailValue.setPadding(0, dp(4), 0, dp(4));
        box.addView(emailValue);

        emailPending = text("", 12, accent, true);
        emailPending.setPadding(0, 0, 0, dp(8));
        emailPending.setVisibility(View.GONE);
        emailPending.setOnClickListener(v -> {
            if (info != null && !info.pendingEmail.isEmpty()) {
                askCode(true, info.pendingEmail);
            }
        });
        box.addView(emailPending);

        emailButton = button("إضافة بريد إلكتروني");
        emailButton.setOnClickListener(v -> changePrimary(true));
        box.addView(emailButton,
                new LinearLayout.LayoutParams(-1, dp(46)));

        View line = new View(this);
        line.setBackgroundColor(divider);
        LinearLayout.LayoutParams lineParams =
                new LinearLayout.LayoutParams(-1, dp(1));
        lineParams.topMargin = dp(16);
        lineParams.bottomMargin = dp(14);
        box.addView(line, lineParams);

        box.addView(text("رقم الهاتف", 13, muted, false));

        phoneValue = text("", 15, ink, true);
        phoneValue.setPadding(0, dp(4), 0, dp(4));
        box.addView(phoneValue);

        phonePending = text("", 12, accent, true);
        phonePending.setPadding(0, 0, 0, dp(8));
        phonePending.setVisibility(View.GONE);
        phonePending.setOnClickListener(v -> {
            if (info != null && !info.pendingPhone.isEmpty()) {
                askCode(false, info.pendingPhone);
            }
        });
        box.addView(phonePending);

        phoneButton = button("إضافة رقم هاتف");
        phoneButton.setOnClickListener(v -> changePrimary(false));
        box.addView(phoneButton,
                new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private void buildBirthDateCard() {
        LinearLayout box = section("تاريخ الميلاد");
        TextView birthdayLabel = text("تاريخ الميلاد", 13, muted, false);
        birthdayLabel.setPadding(0, dp(4), 0, dp(6));
        box.addView(birthdayLabel);

        birthDateValue = text("لم يتم تحديد تاريخ الميلاد", 15, ink, false);
        birthDateValue.setPadding(0, 0, 0, dp(8));
        box.addView(birthDateValue);

        Button chooseBirthDate = button("اختيار تاريخ الميلاد");
        chooseBirthDate.setOnClickListener(v -> chooseBirthDate());
        box.addView(chooseBirthDate,
                new LinearLayout.LayoutParams(-1, dp(46)));

        saveBirthDateButton = button("حفظ تاريخ الميلاد");
        saveBirthDateButton.setOnClickListener(v -> saveBirthDate());
        LinearLayout.LayoutParams saveParams =
                new LinearLayout.LayoutParams(-1, dp(46));
        saveParams.topMargin = dp(12);
        box.addView(saveBirthDateButton, saveParams);
    }

    private void buildGenderCard() {
        LinearLayout box = section("الجنس");

        genderValue = text("لم يتم تحديد الجنس", 15, ink, false);
        genderValue.setPadding(0, dp(4), 0, dp(8));
        box.addView(genderValue);

        Button chooseGender = button("اختيار الجنس");
        chooseGender.setOnClickListener(v -> {
            String[] labels = {
                    "ذكر",
                    "أنثى",
                    "مخصص",
                    "مسح الاختيار"
            };

            new AlertDialog.Builder(this)
                    .setTitle("اختر الجنس")
                    .setItems(labels, (dialog, which) -> {
                        String selected;

                        switch (which) {
                            case 0:
                                selected = "male";
                                break;
                            case 1:
                                selected = "female";
                                break;
                            case 2:
                                selected = "custom";
                                break;
                            default:
                                selected = "";
                                break;
                        }

                        saveGender(selected);
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        });

        box.addView(
                chooseGender,
                new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private void saveGender(String selected) {
        if (profile == null || busy) {
            return;
        }

        setBusy(true);

        container.profiles.updateGender(
                selected,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);

                            if (saved != null) {
                                applyProfile(saved);
                            }

                            toast(selected.isEmpty()
                                    ? "تم مسح الجنس"
                                    : "تم حفظ الجنس");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(
                                    "تعذر حفظ الجنس. تحقق من اتصالك وحاول مجددًا.");
                        });
                    }
                });
    } 
    
    private void buildSecurityCard() {
        LinearLayout box = section("الأمان");

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v ->
                startActivity(new Intent(
                        this, TwoFactorActivity.class)));

        row.addView(
                text("المصادقة الثنائية", 15, ink, true),
                new LinearLayout.LayoutParams(0, -2, 1f));

        twoFactorValue = text("", 13, muted, false);
        twoFactorValue.setPadding(dp(8), 0, dp(8), 0);
        row.addView(twoFactorValue);

        row.addView(text("‹", 24, muted, false));

        box.addView(row, new LinearLayout.LayoutParams(-1, -2));

        if (!BiometricHelper.isSupported(this)) {
            return;
        }

        View line = new View(this);
        line.setBackgroundColor(divider);
        LinearLayout.LayoutParams lineParams =
                new LinearLayout.LayoutParams(-1, dp(1));
        lineParams.topMargin = dp(8);
        lineParams.bottomMargin = dp(8);
        box.addView(line, lineParams);

        biometricSwitch = new Switch(this);
        biometricSwitch.setText("القفل بالبصمة");
        biometricSwitch.setTextSize(15);
        biometricSwitch.setTextColor(ink);
        biometricSwitch.setPadding(0, dp(6), 0, dp(6));

        updatingSwitch = true;
        biometricSwitch.setChecked(BiometricHelper.isEnabled(this));
        updatingSwitch = false;

        biometricSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (updatingSwitch) {
                return;
            }

            BiometricHelper.authenticate(
                    this,
                    checked ? "تفعيل القفل بالبصمة"
                            : "إيقاف القفل بالبصمة",
                    new BiometricHelper.Callback() {
                        @Override
                        public void onSuccess() {
                            runOnUiThread(() ->
                                    BiometricHelper.setEnabled(
                                            AccountActivity.this, checked));
                        }

                        @Override
                        public void onFailure() {
                            runOnUiThread(() -> {
                                updatingSwitch = true;
                                biometricSwitch.setChecked(!checked);
                                updatingSwitch = false;
                            });
                        }
                    });
        });

        box.addView(biometricSwitch,
                new LinearLayout.LayoutParams(-1, -2));
}
    
    // ───────────── تحميل وعرض البيانات ─────────────

    private void loadAll() {
        container.profiles.get(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile value) {
                        runOnUiThread(() -> {
                            if (alive() && value != null) {
                                applyProfile(value);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (alive() && profile == null) {
                                showStatus("تعذر تحميل بيانات الحساب.");
                            }
                        });
                    }
                });

        container.accounts.load(
                new AccountRepository.Callback<
                        AccountRepository.AccountInfo>() {
                    @Override
                    public void success(
                            AccountRepository.AccountInfo value) {
                        runOnUiThread(() -> {
                            if (alive()) {
                                applyInfo(value);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (alive() && info == null) {
                                showStatus(
                                        "تعذر تحميل البريد ورقم الهاتف.");
                            }
                        });
                    }
                });
    }

    private void loadTwoFactor() {
        container.twoFactor.status(
                new TwoFactorRepository.Callback<
                        TwoFactorRepository.Status>() {
                    @Override
                    public void success(
                            TwoFactorRepository.Status value) {
                        runOnUiThread(() -> {
                            if (alive()) {
                                twoFactorValue.setText(value.enabled
                                        ? "مفعّلة" : "غير مفعّلة");
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // نُبقي القيمة المعروضة دون رسالة.
                    }
                });
    }

    private void applyProfile(Profile value) {
        profile = value;

        nameField.setText(value.displayName);
        usernameField.setText(value.username); 
        birthDate = value.birthDate;
        
        gender = value.gender == null ? "" : value.gender;

        genderValue.setText(
                gender.equals("male") ? "ذكر"
                        : gender.equals("female") ? "أنثى"
                        : gender.equals("custom") ? "مخصص"
                        : "لم يتم تحديد الجنس");
        
        birthDateValue.setText(birthDate.isEmpty()
                ? "لم يتم تحديد تاريخ الميلاد" : displayBirthDate(birthDate));

        refreshControls();
    }

    private void applyInfo(AccountRepository.AccountInfo value) {
        info = value;

        emailValue.setText(value.email.isEmpty()
                ? "لا يوجد بريد إلكتروني" : value.email);
        phoneValue.setText(value.phone.isEmpty()
                ? "لا يوجد رقم هاتف" : value.phone);

        emailButton.setText(value.email.isEmpty()
                ? "إضافة بريد إلكتروني" : "تغيير البريد الإلكتروني");
        phoneButton.setText(value.phone.isEmpty()
                ? "إضافة رقم هاتف" : "تغيير رقم الهاتف");

        showPending(emailPending, value.pendingEmail);
        showPending(phonePending, value.pendingPhone);

        refreshControls();
    }

    private void showPending(TextView view, String pending) {
        if (pending.isEmpty()) {
            view.setVisibility(View.GONE);
            return;
        }

        view.setText("بانتظار التأكيد: " + pending);
        view.setVisibility(View.VISIBLE);
    }

    /** يعيد وقت انتهاء القفل، أو null إن لم يكن هناك قفل. */
    private OffsetDateTime lockEnd(String changedAt, int days) {
        if (changedAt == null || changedAt.isEmpty()) {
            return null;
        }

        try {
            OffsetDateTime end =
                    OffsetDateTime.parse(changedAt).plusDays(days);

            return end.isAfter(OffsetDateTime.now()) ? end : null;
        } catch (Exception error) {
            return null;
        }
    }

    private String formatDate(OffsetDateTime time) {
        return time.atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern(
                        "d/M/yyyy h:mm a", new Locale("ar")));
    }

    private void refreshControls() {
        boolean nameLocked = profile != null
                && lockEnd(profile.displayNameChangedAt,
                        NAME_LOCK_DAYS) != null;

        boolean userLocked = profile != null
                && !profile.username.isEmpty()
                && lockEnd(profile.usernameChangedAt,
                        USERNAME_LOCK_DAYS) != null;

        boolean ready = profile != null && !busy;

        enable(nameField, ready && !nameLocked);
        enable(saveNameButton, ready && !nameLocked);
        enable(usernameField, ready && !userLocked);
        enable(saveUsernameButton, ready && !userLocked);
        enable(saveBirthDateButton, ready);

        boolean authReady = info != null && !busy;

        enable(emailButton, authReady);
        enable(phoneButton, authReady);
    }

    private void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.5f);
    }

    // ───────────── المصادقة الثنائية قبل التغيير ─────────────

    /**
     * يتأكد أن المصادقة الثنائية مفعّلة، ثم يطلب رمز التطبيق،
     * وبعد نجاح التحقق ينفّذ العملية.
     */
    private void requireTwoFactor(String note, Runnable action) {
        setBusy(true);

        container.twoFactor.status(
                new TwoFactorRepository.Callback<
                        TwoFactorRepository.Status>() {
                    @Override
                    public void success(
                            TwoFactorRepository.Status value) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            twoFactorValue.setText(value.enabled
                                    ? "مفعّلة" : "غير مفعّلة");

                            if (value.enabled) {
                                askAuthCode(note, action);
                            } else {
                                showEnableDialog();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(readable(error));
                        });
                    }
                });
    }

    private void showEnableDialog() {
        new AlertDialog.Builder(this)
                .setTitle("المصادقة الثنائية مطلوبة")
                .setMessage(
                        "فعّلها أولًا لتتمكن من تغيير الاسم "
                                + "أو اسم المستخدم.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تفعيل", (d, w) ->
                        startActivity(new Intent(
                                this, TwoFactorActivity.class)))
                .show();
    }

    private void askAuthCode(String note, Runnable action) {
        EditText code = field("رمز التطبيق (6 أرقام)");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new InputFilter[] {
                new InputFilter.LengthFilter(6)
        });

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(code, new LinearLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(this)
                .setTitle("تأكيد التغيير")
                .setMessage(note)
                .setView(wrapper)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تأكيد", (d, w) ->
                        verifyThenRun(
                                code.getText().toString().trim(),
                                action))
                .show();
    }

    private void verifyThenRun(String code, Runnable action) {
        if (!code.matches("[0-9]{6}")) {
            showError("أدخل الرمز المكوّن من 6 أرقام.");
            return;
        }

        setBusy(true);

        container.twoFactor.verify(
                code,
                new TwoFactorRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            action.run();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(readable(error));
                        });
                    }
                });
    }

    // ───────────── الاسم واسم المستخدم والبيانات الاحتياطية ─────────────

    private void saveName() {
        if (profile == null || busy) {
            return;
        }

        String value = nameField.getText().toString().trim();

        if (value.isEmpty() || value.length() > 50) {
            nameField.setError("اكتب اسمًا من 1 إلى 50 حرفًا");
            return;
        }

        if (value.equals(profile.displayName)) {
            return;
        }

        requireTwoFactor(
                "أدخل رمز التطبيق. بعد الحفظ لن تستطيع تغيير الاسم "
                        + "قبل مرور 45 يومًا.",
                () -> saveIdentity(value, null, "تم حفظ الاسم"));
    }

    private void saveUsername() {
        if (profile == null || busy) {
            return;
        }

        String value = usernameField.getText().toString()
                .trim().replaceFirst("^@+", "");

        if (!value.matches("[A-Za-z0-9_]{3,24}")) {
            usernameField.setError(
                    "استخدم 3–24 حرفًا إنجليزيًا أو رقمًا أو _");
            return;
        }

        if (value.equals(profile.username)) {
            return;
        }

        requireTwoFactor(
                "أدخل رمز التطبيق. بعد الحفظ لن تستطيع تغيير اسم "
                        + "المستخدم قبل مرور 14 يومًا.",
                () -> saveIdentity(null, value, "تم حفظ اسم المستخدم"));
    }

    private void chooseBirthDate() {
        java.util.Calendar selected = java.util.Calendar.getInstance();
        if (!birthDate.isEmpty()) {
            try {
                selected.setTime(java.sql.Date.valueOf(birthDate));
            } catch (IllegalArgumentException ignored) {
                selected = java.util.Calendar.getInstance();
            }
        }

        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, day) -> {
                    birthDate = String.format(
                            Locale.US,
                            "%04d-%02d-%02d",
                            year,
                            month + 1,
                            day);
                    birthDateValue.setText(displayBirthDate(birthDate));
                },
                selected.get(java.util.Calendar.YEAR),
                selected.get(java.util.Calendar.MONTH),
                selected.get(java.util.Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMaxDate(System.currentTimeMillis());
        picker.setButton(
                DatePickerDialog.BUTTON_NEUTRAL,
                "مسح",
                (dialog, which) -> {
                    birthDate = "";
                    birthDateValue.setText("لم يتم تحديد تاريخ الميلاد");
                });
        picker.show();
    }

    private void saveBirthDate() {
        if (profile == null || busy) {
            return;
        }
        setBusy(true);
        container.profiles.updateAccountDetails(
                java.util.Collections.emptyList(),
                java.util.Collections.emptyList(),
                birthDate,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }
                            setBusy(false);
                            if (saved != null) {
                                applyProfile(saved);
                            }
                            toast("تم حفظ تاريخ الميلاد");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }
                            setBusy(false);
                            showError("تعذر حفظ البيانات. تحقق من اتصالك وحاول مجددًا.");
                        });
                    }
                });
    }


    private String displayBirthDate(String value) {
        String[] parts = value.split("-");
        if (parts.length == 3) {
            return parts[2] + "/" + parts[1] + "/" + parts[0];
        }
        return value;
    }

    private void saveIdentity(
            String name,
            String username,
            String successMessage) {

        setBusy(true);

        container.profiles.updateIdentity(
                name, username,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);

                            if (saved != null) {
                                applyProfile(saved);
                            }

                            toast(successMessage);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(readable(error));
                        });
                    }
                });
                            }
    
    // ───────────── البريد والهاتف الأساسيان ─────────────

    private void changePrimary(boolean email) {
        if (info == null || busy) {
            return;
        }

        boolean has = email
                ? !info.email.isEmpty()
                : !info.phone.isEmpty();

        EditText value = field(email
                ? "البريد الإلكتروني الجديد"
                : "رقم الهاتف الجديد (+201001234567)");
        value.setInputType(email
                ? InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                : InputType.TYPE_CLASS_PHONE);

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(value, new LinearLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(this)
                .setTitle((has ? "تغيير " : "إضافة ")
                        + (email ? "البريد الإلكتروني" : "رقم الهاتف"))
                .setView(wrapper)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إرسال الرمز", (d, w) ->
                        requestChange(email,
                                value.getText().toString().trim()))
                .show();
    }

    private void requestChange(boolean email, String value) {
        setBusy(true);

        AccountRepository.Callback<Void> callback =
                new AccountRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            askCode(email, value);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(readable(error));
                        });
                    }
                };

        if (email) {
            container.accounts.requestEmailChange(value, callback);
        } else {
            container.accounts.requestPhoneChange(value, callback);
        }
    }

    private void askCode(boolean email, String value) {
        EditText code = field("رمز التحقق (6 أرقام)");
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new InputFilter[] {
                new InputFilter.LengthFilter(6)
        });

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(code, new LinearLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(this)
                .setTitle("تأكيد التغيير")
                .setMessage("أدخل الرمز المرسل إلى:\n" + value)
                .setView(wrapper)
                .setNegativeButton("لاحقًا", null)
                .setPositiveButton("تأكيد", (d, w) ->
                        verifyChange(email, value,
                                code.getText().toString().trim()))
                .show();
    }

    private void verifyChange(
            boolean email, String value, String code) {

        setBusy(true);

        AccountRepository.Callback<AccountRepository.AccountInfo> cb =
                new AccountRepository.Callback<
                        AccountRepository.AccountInfo>() {
                    @Override
                    public void success(
                            AccountRepository.AccountInfo result) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            applyInfo(result);
                            toast("تم تأكيد التغيير");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showError(readable(error));
                        });
                    }
                };

        if (email) {
            container.accounts.verifyEmailChange(value, code, cb);
        } else {
            container.accounts.verifyPhoneChange(value, code, cb);
        }
    }

    // ───────────── رسائل الأخطاء ─────────────

    /** يحوّل رموز قاعدة البيانات إلى رسائل عربية بسيطة. */
    private String readable(Exception error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return GENERIC;
        }

        String lockedName = "display_name_locked_until:";
        String lockedUser = "username_locked_until:";

        if (message.contains("two_factor_required")) {
            return "أكّد بالمصادقة الثنائية أولًا ثم أعد المحاولة.";
        }

        if (message.contains(lockedName)) {
            return "لا يمكنك تغيير الاسم الآن. الموعد المتاح: "
                    + dateAfter(message, lockedName);
        }

        if (message.contains(lockedUser)) {
            return "لا يمكنك تغيير اسم المستخدم الآن. الموعد المتاح: "
                    + dateAfter(message, lockedUser);
        }

        if (message.contains("invalid_display_name")) {
            return "الاسم غير صالح. اكتب من 1 إلى 50 حرفًا.";
        }

        if (message.contains("invalid_username")) {
            return "اسم المستخدم غير صالح. استخدم 3–24 حرفًا "
                    + "إنجليزيًا أو رقمًا أو _.";
        }

        if (message.contains("invalid_birth_date")) {
            return "تاريخ الميلاد غير صالح.";
        }

        if (message.contains("invalid_additional_email")) {
            return "تحقق من عناوين البريد الإلكتروني.";
        }

        if (message.contains("invalid_additional_phone")) {
            return "تحقق من أرقام الهاتف.";
        }

        if (message.contains("23505")
                || message.contains("duplicate key")
                || message.contains("profiles_username_lower")) {
            return "اسم المستخدم مستخدم بالفعل. اختر اسمًا آخر.";
        }

        if (message.contains("لا يوجد اتصال")) {
            return "لا يوجد اتصال بالإنترنت. تحقق من اتصالك وحاول مجددًا.";
        }

        return GENERIC;
    }

    private String dateAfter(String message, String marker) {
        try {
            int start = message.indexOf(marker) + marker.length();
            int end = start;

            while (end < message.length()
                    && "0123456789-:TZ.+".indexOf(
                            message.charAt(end)) >= 0) {
                end++;
            }

            return formatDate(
                    OffsetDateTime.parse(message.substring(start, end)));
        } catch (Exception error) {
            return "لاحقًا";
        }
    }

    private void showError(String message) {
        if (alive()) {
            new AlertDialog.Builder(this)
                    .setMessage(message)
                    .setPositiveButton("حسنًا", null)
                    .show();
        }
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(
                message == null || message.isEmpty()
                        ? View.GONE : View.VISIBLE);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void setBusy(boolean value) {
        busy = value;
        refreshControls();
    }

    private boolean alive() {
        return !isFinishing() && !isDestroyed();
    }

    // ───────────── أدوات الواجهة ─────────────

    private LinearLayout section(String title) {
        TextView heading = text(title, 14, muted, true);
        heading.setPadding(dp(4), dp(20), dp(4), dp(8));
        content.addView(heading);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(4), 0, dp(8));
        box.setBackgroundColor(background);

        content.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private EditText field(String hint) {
        EditText view = new EditText(this);
        view.setSingleLine(true);
        view.setTextSize(15);
        view.setTextColor(ink);
        view.setHint(hint);
        view.setHintTextColor(muted);
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
        view.setBackground(round(input, dp(12), false));
        return view;
    }

    private EditText multilineField(String hint) {
        EditText view = field(hint);
        view.setSingleLine(false);
        view.setMinLines(2);
        view.setGravity(Gravity.TOP | Gravity.START);
        view.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(14);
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
