package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.AccountRepository;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Profile;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * صفحة الحساب: الاسم، اسم المستخدم، البريد والهاتف الأساسيان،
 * والبريد والهاتف الاحتياطيان. قيود 45 يومًا (الاسم) و14 يومًا
 * (اسم المستخدم) تُفرض في قاعدة البيانات، والواجهة تعرضها فقط.
 */
public final class AccountActivity extends BaseActivity {

    private static final int NAME_LOCK_DAYS = 45;
    private static final int USERNAME_LOCK_DAYS = 14;

    private AppContainer container;

    private LinearLayout content;
    private TextView status;

    private EditText nameField;
    private TextView nameNote;
    private Button saveNameButton;

    private EditText usernameField;
    private TextView usernameNote;
    private Button saveUsernameButton;

    private TextView emailValue;
    private TextView emailPending;
    private Button emailButton;

    private TextView phoneValue;
    private TextView phonePending;
    private Button phoneButton;

    private EditText backupEmailField;
    private EditText backupPhoneField;
    private Button saveBackupButton;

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

        TextView back = text("رجوع", 14, accent, true);
        back.setPadding(dp(4), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> finish());
        header.addView(back);

        header.addView(
                text("الحساب", 19, ink, true),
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
        buildBackupCard();

        setContentView(root);
    }

    private void buildNameCard() {
        LinearLayout box = section("الاسم");

        nameField = field("الاسم الظاهر");
        nameField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(nameField, new LinearLayout.LayoutParams(-1, -2));

        nameNote = text("", 12, muted, false);
        nameNote.setPadding(0, dp(8), 0, dp(10));
        box.addView(nameNote);

        saveNameButton = button("حفظ الاسم");
        saveNameButton.setOnClickListener(v -> saveName());
        box.addView(saveNameButton,
                new LinearLayout.LayoutParams(-1, dp(46)));
    }

    private void buildUsernameCard() {
        LinearLayout box = section("اسم المستخدم");

        usernameField = field("مثال: mohamed_123");
        usernameField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(usernameField, new LinearLayout.LayoutParams(-1, -2));

        usernameNote = text("", 12, muted, false);
        usernameNote.setPadding(0, dp(8), 0, dp(10));
        box.addView(usernameNote);

        saveUsernameButton = button("حفظ اسم المستخدم");
        saveUsernameButton.setOnClickListener(v -> saveUsername());
        box.addView(saveUsernameButton,
                new LinearLayout.LayoutParams(-1, dp(46)));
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

        TextView hint = text(
                "التغيير لا يسري إلا بعد إدخال رمز التحقق المرسل "
                        + "إلى القيمة الجديدة.",
                12, muted, false);
        hint.setPadding(0, dp(12), 0, 0);
        box.addView(hint);
    }

    private void buildBackupCard() {
        LinearLayout box = section("بيانات احتياطية");

        backupEmailField = field("بريد إلكتروني احتياطي");
        backupEmailField.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        box.addView(backupEmailField,
                new LinearLayout.LayoutParams(-1, -2));

        backupPhoneField = field("رقم هاتف احتياطي (+201001234567)");
        backupPhoneField.setInputType(InputType.TYPE_CLASS_PHONE);

        LinearLayout.LayoutParams phoneParams =
                new LinearLayout.LayoutParams(-1, -2);
        phoneParams.topMargin = dp(10);
        box.addView(backupPhoneField, phoneParams);

        TextView note = text(
                "هذه البيانات تُحفظ كمعلومات احتياطية فقط ولا تُستخدم "
                        + "لتسجيل الدخول، ولا يتم التحقق منها.",
                12, muted, false);
        note.setPadding(0, dp(8), 0, dp(10));
        box.addView(note);

        saveBackupButton = button("حفظ البيانات الاحتياطية");
        saveBackupButton.setOnClickListener(v -> saveBackup());
        box.addView(saveBackupButton,
                new LinearLayout.LayoutParams(-1, dp(46)));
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

    private void applyProfile(Profile value) {
        profile = value;

        nameField.setText(value.displayName);
        usernameField.setText(value.username);
        backupEmailField.setText(value.backupEmail);
        backupPhoneField.setText(value.backupPhone);

        OffsetDateTime nameEnd =
                lockEnd(value.displayNameChangedAt, NAME_LOCK_DAYS);

        if (nameEnd != null) {
            nameNote.setText("لا يمكنك تغيير الاسم حتى "
                    + formatDate(nameEnd) + ".");
        } else {
            nameNote.setText(
                    "تنبيه: بعد حفظ الاسم لن تستطيع تغييره مرة أخرى "
                            + "قبل مرور 45 يومًا.");
        }

        OffsetDateTime userEnd = value.username.isEmpty()
                ? null
                : lockEnd(value.usernameChangedAt, USERNAME_LOCK_DAYS);

        if (userEnd != null) {
            usernameNote.setText("لا يمكنك تغيير اسم المستخدم حتى "
                    + formatDate(userEnd) + ".");
        } else {
            usernameNote.setText(
                    "من 3 إلى 24 حرفًا: حروف إنجليزية وأرقام وشرطة "
                            + "سفلية فقط. تنبيه: بعد الحفظ لن تستطيع "
                            + "تغييره قبل مرور 14 يومًا.");
        }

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

        view.setText("بانتظار التأكيد: " + pending
                + " (اضغط هنا لإدخال الرمز)");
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
        enable(backupEmailField, ready);
        enable(backupPhoneField, ready);
        enable(saveBackupButton, ready);

        boolean authReady = info != null && !busy;

        enable(emailButton, authReady);
        enable(phoneButton, authReady);
    }

    private void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.5f);
          }
  
    // ───────────── الاسم واسم المستخدم ─────────────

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
            showStatus("لم يتغير الاسم.");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("تغيير الاسم")
                .setMessage(
                        "بعد حفظ الاسم الجديد لن تستطيع تغييره مرة "
                                + "أخرى قبل مرور 45 يومًا. هل تريد "
                                + "المتابعة؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (d, w) ->
                        saveIdentity(value, null, null, null,
                                "تم حفظ الاسم"))
                .show();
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
            showStatus("لم يتغير اسم المستخدم.");
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("تغيير اسم المستخدم")
                .setMessage(
                        "بعد الحفظ لن تستطيع تغيير اسم المستخدم مرة "
                                + "أخرى قبل مرور 14 يومًا. هل تريد "
                                + "المتابعة؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (d, w) ->
                        saveIdentity(null, value, null, null,
                                "تم حفظ اسم المستخدم"))
                .show();
    }

    private void saveBackup() {
        if (profile == null || busy) {
            return;
        }

        String email = backupEmailField.getText().toString().trim();
        String phone = backupPhoneField.getText().toString().trim();

        if (!email.isEmpty()
                && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            backupEmailField.setError("بريد إلكتروني غير صالح");
            return;
        }

        if (!phone.isEmpty() && !phone.replaceAll("[\\s\\-()]", "")
                .matches("^\\+?[0-9]{7,15}$")) {
            backupPhoneField.setError("رقم هاتف غير صالح");
            return;
        }

        saveIdentity(null, null, email, phone,
                "تم حفظ البيانات الاحتياطية");
    }

    private void saveIdentity(
            String name,
            String username,
            String backupEmail,
            String backupPhone,
            String successMessage) {

        setBusy(true);
        showStatus("جارٍ الحفظ...");

        container.profiles.updateIdentity(
                name, username, backupEmail, backupPhone,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile saved) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showStatus("");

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
                            showStatus("");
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
                .setMessage("سيصلك رمز تحقق على القيمة الجديدة.")
                .setView(wrapper)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إرسال الرمز", (d, w) ->
                        requestChange(email,
                                value.getText().toString().trim()))
                .show();
    }

    private void requestChange(boolean email, String value) {
        setBusy(true);
        showStatus("جارٍ إرسال رمز التحقق...");

        AccountRepository.Callback<Void> callback =
                new AccountRepository.Callback<Void>() {
                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            if (!alive()) {
                                return;
                            }

                            setBusy(false);
                            showStatus("");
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
                            showStatus("");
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
        showStatus("جارٍ التحقق من الرمز...");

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
                            showStatus("");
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
                            showStatus("");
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

    // ───────────── أخطاء ورسائل ─────────────

    /** يحوّل رموز قاعدة البيانات إلى رسائل عربية واضحة. */
    private String readable(Exception error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return "حدث خطأ غير معروف. حاول مرة أخرى.";
        }

        String lockedName = "display_name_locked_until:";
        String lockedUser = "username_locked_until:";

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

        if (message.contains("invalid_backup_email")) {
            return "البريد الاحتياطي غير صالح.";
        }

        if (message.contains("invalid_backup_phone")) {
            return "الرقم الاحتياطي غير صالح.";
        }

        if (message.contains("23505")
                || message.contains("duplicate key")
                || message.contains("profiles_username_lower")) {
            return "اسم المستخدم مستخدم بالفعل. اختر اسمًا آخر.";
        }

        return message;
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
                    .setTitle("تعذّر تنفيذ العملية")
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
        box.setPadding(dp(14), dp(14), dp(14), dp(14));
        box.setBackground(round(card, dp(16), true));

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
