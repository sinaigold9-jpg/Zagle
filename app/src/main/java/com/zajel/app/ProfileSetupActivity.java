package com.zajel.app;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;

import java.io.File;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.Locale;

public final class ProfileSetupActivity extends BaseActivity {

    private static final int PICK_AVATAR = 7401;

    private AppContainer container;
    private Profile profile;

    private LinearLayout root;
    private EditText usernameField;
    private TextView birthDateValue;
    private TextView genderValue;
    private TextView status;
    private ImageView avatarView;
    private Button saveButton;
    private Button skipButton;

    private Uri selectedAvatar;
    private String birthDate = "";
    private String gender = "";
    private boolean busy;
    private boolean screenAlive = true;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int card;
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
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();

        if (container.auth.current() == null) {
            openLogin();
            return;
        }

        buildScreen();

        Profile cached = container.profiles.cached();
        if (cached != null) {
            applyProfile(cached);
        }

        loadProfile();
    }

    @Override
    protected void onDestroy() {
        screenAlive = false;
        super.onDestroy();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(8), dp(12), dp(8));
        header.setBackgroundColor(surface);

        TextView title = text("إعداد الملف الشخصي", 17, ink, true);
        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1f));

        skipButton = button("تخطي");
        skipButton.setOnClickListener(v -> openHome());
        header.addView(skipButton);

        root.addView(header);
        addDivider(root);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(20), dp(20), dp(24));

        scroll.addView(content);
        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView intro = text(
                "أكمل بياناتك الاختيارية الآن أو تخطَّ هذه الخطوة "
                        + "وأكملها لاحقًا من إعدادات الحساب.",
                14,
                muted,
                false);
        intro.setGravity(Gravity.CENTER);
        intro.setPadding(dp(4), dp(4), dp(4), dp(20));
        content.addView(intro);

        LinearLayout avatarSection = section(content, "الصورة الشخصية");

        avatarView = new ImageView(this);
        avatarView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarView.setBackground(roundBackground(card, dp(64)));
        avatarView.setClipToOutline(true);

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(112), dp(112));
        avatarParams.gravity = Gravity.CENTER_HORIZONTAL;
        avatarParams.bottomMargin = dp(12);
        avatarSection.addView(avatarView, avatarParams);

        Button chooseAvatar = button("اختيار صورة");
        chooseAvatar.setOnClickListener(v -> chooseAvatar());
        avatarSection.addView(
                chooseAvatar,
                new LinearLayout.LayoutParams(-1, dp(48)));

        Button removeAvatar = button("إلغاء الصورة المختارة");
        removeAvatar.setOnClickListener(v -> {
            selectedAvatar = null;
            showCachedAvatar();
            refreshSaveButton();
        });
        avatarSection.addView(
                removeAvatar,
                new LinearLayout.LayoutParams(-1, dp(44)));

        content.addView(avatarSection);

        LinearLayout usernameSection = section(content, "اسم المستخدم");

        usernameField = field("مثال: mohamed_123");
        usernameField.setSingleLine(true);
        usernameField.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        usernameField.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                refreshSaveButton();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        usernameSection.addView(
                usernameField,
                new LinearLayout.LayoutParams(-1, -2));

        usernameSection.addView(
                text("يمكنك تركه فارغًا دون تغيير اسم المستخدم الحالي.",
                        12, muted, false));

        content.addView(usernameSection);
                LinearLayout birthdaySection = section(content, "تاريخ الميلاد");

        birthDateValue = text("لم يتم تحديد تاريخ الميلاد", 15, ink, false);
        birthdaySection.addView(birthDateValue);

        Button chooseBirthDate = button("اختيار تاريخ الميلاد");
        chooseBirthDate.setOnClickListener(v -> chooseBirthDate());
        birthdaySection.addView(
                chooseBirthDate,
                new LinearLayout.LayoutParams(-1, dp(48)));

        content.addView(birthdaySection);

        LinearLayout genderSection = section(content, "الجنس");

        genderValue = text("لم يتم تحديد الجنس", 15, ink, false);
        genderSection.addView(genderValue);

        Button chooseGender = button("اختيار الجنس");
        chooseGender.setOnClickListener(v -> chooseGender());
        genderSection.addView(
                chooseGender,
                new LinearLayout.LayoutParams(-1, dp(48)));

        Button clearGender = button("مسح اختيار الجنس");
        clearGender.setOnClickListener(v -> {
            gender = "";
            updateGenderLabel();
            refreshSaveButton();
        });
        genderSection.addView(
                clearGender,
                new LinearLayout.LayoutParams(-1, dp(44)));

        content.addView(genderSection);

        status = text("", 13, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(4), dp(12), dp(4), dp(8));
        content.addView(status);

        saveButton = button("حفظ ومتابعة");
        saveButton.setEnabled(false);
        saveButton.setOnClickListener(v -> saveProfile());

        root.addView(saveButton,
                new LinearLayout.LayoutParams(-1, dp(52)));

        root.setPadding(dp(12), 0, dp(12), dp(12));
        setContentView(root);
    }

    private void loadProfile() {
        container.profiles.get(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile value) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            if (value != null) {
                                applyProfile(value);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            status.setText(
                                    "تعذر تحميل بياناتك. يمكنك المتابعة "
                                            + "أو المحاولة لاحقًا.");
                            refreshSaveButton();
                        });
                    }
                });
    }

    private void applyProfile(Profile value) {
        if (value == null) {
            return;
        }

        profile = value;

        usernameField.setText(value.username);
        birthDate = value.birthDate == null ? "" : value.birthDate;
        gender = value.gender == null ? "" : value.gender;

        birthDateValue.setText(birthDate.isEmpty()
                ? "لم يتم تحديد تاريخ الميلاد"
                : birthDate);

        updateGenderLabel();
        showCachedAvatar();
        refreshSaveButton();
    }

    private void chooseAvatar() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);

        try {
            startActivityForResult(
                    Intent.createChooser(intent, "اختيار صورة شخصية"),
                    PICK_AVATAR);
        } catch (Exception error) {
            status.setText("تعذر فتح معرض الصور.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != PICK_AVATAR
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        selectedAvatar = data.getData();

        try {
            avatarView.setImageURI(selectedAvatar);
            status.setText("تم اختيار الصورة. اضغط حفظ لرفعها.");
        } catch (Exception error) {
            selectedAvatar = null;
            showCachedAvatar();
            status.setText("تعذر قراءة الصورة المختارة.");
        }

        refreshSaveButton();
    }

    private void showCachedAvatar() {
        if (selectedAvatar != null) {
            avatarView.setImageURI(selectedAvatar);
            return;
        }

        File file = container.profiles.cachedAvatarFile();

        if (file != null && file.exists()) {
            avatarView.setImageBitmap(
                    BitmapFactory.decodeFile(file.getAbsolutePath()));
        } else {
            avatarView.setImageDrawable(null);
        }
    }

    private void chooseBirthDate() {
        Calendar now = Calendar.getInstance();

        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH);
        int day = now.get(Calendar.DAY_OF_MONTH);

        if (!birthDate.isEmpty()) {
            try {
                LocalDate saved = LocalDate.parse(birthDate);
                year = saved.getYear();
                month = saved.getMonthValue() - 1;
                day = saved.getDayOfMonth();
            } catch (Exception ignored) {
                // نستخدم تاريخ اليوم إذا كانت القيمة القديمة غير صالحة.
            }
        }

        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (picker, selectedYear, selectedMonth, selectedDay) -> {
                    birthDate = String.format(
                            Locale.US,
                            "%04d-%02d-%02d",
                            selectedYear,
                            selectedMonth + 1,
                            selectedDay);

                    birthDateValue.setText(birthDate);
                    refreshSaveButton();
                },
                year,
                month,
                day);

        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }
        private void chooseGender() {
        String[] labels = {"ذكر", "أنثى", "مخصص"};

        new android.app.AlertDialog.Builder(this)
                .setTitle("اختر الجنس")
                .setItems(labels, (dialog, which) -> {
                    if (which == 0) {
                        gender = "male";
                    } else if (which == 1) {
                        gender = "female";
                    } else {
                        gender = "custom";
                    }

                    updateGenderLabel();
                    refreshSaveButton();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void updateGenderLabel() {
        if (genderValue == null) {
            return;
        }

        genderValue.setText(
                gender.equals("male") ? "ذكر"
                        : gender.equals("female") ? "أنثى"
                        : gender.equals("custom") ? "مخصص"
                        : "لم يتم تحديد الجنس");
    }

    private void refreshSaveButton() {
        if (saveButton == null || busy) {
            return;
        }

        String username = usernameField == null
                ? ""
                : usernameField.getText().toString().trim();

        boolean usernameChanged = profile != null
                && !username.isEmpty()
                && !username.equalsIgnoreCase(profile.username);

        boolean birthdayChanged = profile != null
                && !birthDate.equals(profile.birthDate);

        boolean genderChanged = profile != null
                && !gender.equals(profile.gender);

        boolean avatarChanged = selectedAvatar != null;

        saveButton.setEnabled(
                usernameChanged
                        || birthdayChanged
                        || genderChanged
                        || avatarChanged);
    }

    private void saveProfile() {
        if (busy) {
            return;
        }

        if (profile == null) {
            status.setText("انتظر حتى يتم تحميل بيانات الحساب.");
            return;
        }

        String username = usernameField.getText().toString().trim();

        if (!username.isEmpty()
                && !username.matches("[A-Za-z0-9_]{3,30}")) {
            status.setText(
                    "اسم المستخدم يجب أن يتكون من 3 إلى 30 حرفًا "
                            + "إنجليزيًا أو رقمًا أو شرطة سفلية.");
            return;
        }

        hideKeyboard();
        setBusy(true);
        status.setText("جارٍ حفظ بيانات الملف الشخصي...");

        saveUsername(username);
    }

    private void saveUsername(String username) {
        if (username.isEmpty()
                || username.equalsIgnoreCase(profile.username)) {
            saveBirthday();
            return;
        }

        container.profiles.updateIdentity(
                null,
                username,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            if (saved != null) {
                                profile = saved;
                            }

                            saveBirthday();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        failSave(
                                "تعذر حفظ اسم المستخدم. "
                                        + "تحقق من الاسم وحاول مجددًا.");
                    }
                });
    }

    private void saveBirthday() {
        if (birthDate.equals(profile.birthDate)) {
            saveGenderValue();
            return;
        }

        container.profiles.updateAccountDetails(
                profile.additionalEmails,
                profile.additionalPhones,
                birthDate,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            if (saved != null) {
                                profile = saved;
                            }

                            saveGenderValue();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        failSave("تعذر حفظ تاريخ الميلاد.");
                    }
                });
    }

    private void saveGenderValue() {
        if (gender.equals(profile.gender)) {
            saveAvatar();
            return;
        }

        container.profiles.updateGender(
                gender,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            if (saved != null) {
                                profile = saved;
                            }

                            saveAvatar();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        failSave("تعذر حفظ اختيار الجنس.");
                    }
                });
    }
        private void saveAvatar() {
        if (selectedAvatar == null) {
            finishSave();
            return;
        }

        Uri source = selectedAvatar;

        container.profiles.updateAvatar(
                source,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!screenAlive || isFinishing()) {
                                return;
                            }

                            if (saved != null) {
                                profile = saved;
                            }

                            selectedAvatar = null;
                            showCachedAvatar();
                            finishSave();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        failSave("تعذر رفع الصورة الشخصية.");
                    }
                });
    }

    private void finishSave() {
        if (!screenAlive || isFinishing()) {
            return;
        }

        setBusy(false);
        status.setText("تم حفظ بيانات الملف الشخصي.");
        Toast.makeText(
                this,
                "تم حفظ بياناتك",
                Toast.LENGTH_SHORT).show();

        openHome();
    }

    private void failSave(String message) {
        runOnUiThread(() -> {
            if (!screenAlive || isFinishing()) {
                return;
            }

            setBusy(false);
            status.setText(message);
        });
    }

    private void setBusy(boolean value) {
        busy = value;

        if (saveButton != null) {
            saveButton.setEnabled(!value);
            saveButton.setText(value ? "جارٍ الحفظ..." : "حفظ ومتابعة");
        }

        if (skipButton != null) {
            skipButton.setEnabled(!value);
        }

        if (usernameField != null) {
            usernameField.setEnabled(!value);
        }
    }

    private void openHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void openLogin() {
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void hideKeyboard() {
        try {
            InputMethodManager manager =
                    (InputMethodManager) getSystemService(
                            Context.INPUT_METHOD_SERVICE);

            View focus = getCurrentFocus();
            if (manager != null && focus != null) {
                manager.hideSoftInputFromWindow(
                        focus.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
            // إخفاء لوحة المفاتيح ليس شرطًا للحفظ.
        }
    }

    private LinearLayout section(LinearLayout parent, String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(14));
        box.setBackground(roundBackground(card, dp(16)));

        TextView heading = text(title, 15, ink, true);
        heading.setPadding(0, 0, 0, dp(10));
        box.addView(heading);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        parent.addView(box, params);

        return box;
    }

    private EditText field(String hint) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setTextSize(15);
        edit.setSingleLine(true);
        edit.setPadding(dp(12), dp(8), dp(12), dp(8));
        edit.setTextColor(ink);
        edit.setHintTextColor(muted);
        edit.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent));
        return edit;
    }

    private Button button(String label) {
        Button result = new Button(this);
        result.setText(label);
        result.setTextSize(14);
        result.setAllCaps(false);
        result.setTextColor(accentText);
        result.setGravity(Gravity.CENTER);
        result.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent));
        return result;
    }

    private TextView text(
            String value, int size, int color, boolean bold) {
        TextView result = new TextView(this);
        result.setText(value);
        result.setTextSize(size);
        result.setTextColor(color);

        if (bold) {
            result.setTypeface(
                    android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD);
        }

        return result;
    }

    private void addDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(divider);
        parent.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private android.graphics.drawable.GradientDrawable roundBackground(
            int color, int radius) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value
                * getResources().getDisplayMetrics().density + 0.5f);
    }
}
