package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.SupabaseConfig;
import com.zajel.app.data.AuthRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.BiometricHelper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AuthActivity extends Activity {

    private static final String GENERIC_ERROR =
            "تعذر إكمال العملية. حاول مرة أخرى.";

    private AppContainer container;

    // عناصر شاشة الدخول والتسجيل الموجودة في ملفات XML.
    private EditText firstName;
    private EditText lastName;
    private EditText identifier;
    private EditText password;
    private EditText confirmation;
    private EditText otpCode;

    private TextView status;
    private TextView otpFeedback;
    private TextView otpSuccessIcon;
    private TextView otpCountdown;

    private Button primaryButton;
    private Button verifyEmailButton;
    private Button resendOtpButton;
    private Button confirmOtpButton;

    private LinearLayout otpSection;

    private String pendingOtpIdentifier;

    private final Handler otpHandler =
            new Handler(Looper.getMainLooper());

    private long otpResendAt;

    private final Runnable otpCountdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (resendOtpButton == null || otpCountdown == null) {
                return;
            }

            long remaining =
                    otpResendAt - System.currentTimeMillis();

            if (remaining <= 0) {
                resendOtpButton.setEnabled(true);
                otpCountdown.setText(
                        "يمكنك طلب رمز جديد الآن");
                return;
            }

            resendOtpButton.setEnabled(false);
            otpCountdown.setText(
                    "إعادة الإرسال بعد "
                            + ((remaining + 999) / 1000)
                            + " ثانية");

            otpHandler.postDelayed(this, 1000);
        }
    };

    private boolean registration;
    private boolean awaitingOtp;
    private boolean processingCallback;
    private boolean busy;

    private final ExecutorService authExecutor =
            Executors.newSingleThreadExecutor();

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        container =
                ((ZajelApplication) getApplication()).container();

        if (handleCallback(getIntent())) {
            if (status == null) {
                render(false);
            }
            return;
        }

        if (hasSession()) {
            enter();
        } else {
            render(false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCallback(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        otpHandler.removeCallbacks(otpCountdownRunnable);
        authExecutor.shutdown();
    }

    private boolean hasSession() {
        try {
            return container.auth.current() != null;
        } catch (Exception error) {
            return false;
        }
    }

    /** يفتح الرئيسية أو يطلب البصمة إذا كان القفل مفعّلًا. */
    private void enter() {
        if (BiometricHelper.isEnabled(this)
                && BiometricHelper.isSupported(this)) {
            renderLock();
        } else {
            openHome();
        }
    }

    // ───────────── العودة من رابط الدخول ─────────────

    private boolean handleCallback(Intent intent) {
        if (intent == null || intent.getData() == null) {
            return false;
        }

        Uri uri = intent.getData();

        if (!"com.zajel.app".equals(uri.getScheme())
                || !"auth-callback".equals(uri.getHost())) {
            return false;
        }

        if (processingCallback) {
            return true;
        }

        String fragment = uri.getFragment();

        if (fragment == null || fragment.isEmpty()) {
            showCallbackError();
            return true;
        }

        Uri parameters = Uri.parse(
                "https://callback.invalid/?" + fragment);

        String accessToken =
                parameters.getQueryParameter("access_token");

        String refreshToken =
                parameters.getQueryParameter("refresh_token");

        if (accessToken == null
                || accessToken.trim().isEmpty()) {
            showCallbackError();
            return true;
        }

        processingCallback = true;
        verifyAndSaveSession(accessToken, refreshToken);

        return true;
    }

    private void verifyAndSaveSession(
            String accessToken,
            String refreshToken) {

        authExecutor.execute(() -> {
            HttpURLConnection connection = null;

            try {
                URL url = new URL(
                        SupabaseConfig.url() + "/auth/v1/user");

                connection = (HttpURLConnection)
                        url.openConnection();

                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);

                connection.setRequestProperty(
                        "apikey", SupabaseConfig.key());

                connection.setRequestProperty(
                        "Authorization",
                        "Bearer " + accessToken);

                connection.setRequestProperty(
                        "Accept", "application/json");

                int responseCode =
                        connection.getResponseCode();

                InputStream input =
                        responseCode >= 200
                                && responseCode < 300
                                ? connection.getInputStream()
                                : connection.getErrorStream();

                String responseText = readStream(input);

                if (responseCode < 200
                        || responseCode >= 300) {
                    throw new Exception("rejected");
                }

                JSONObject user =
                        new JSONObject(responseText);

                String userId = user.optString("id", "");

                String email = user.optString(
                        "email",
                        user.optString("phone", ""));

                if (userId.isEmpty()) {
                    throw new Exception("rejected");
                }

                new SecureSessionStore(getApplicationContext())
                        .save(new UserSession(
                                accessToken,
                                refreshToken,
                                userId,
                                email));

                runOnUiThread(() -> {
                    processingCallback = false;
                    openHome();
                });

            } catch (Exception error) {
                runOnUiThread(() -> {
                    processingCallback = false;
                    showCallbackError();
                });

            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private String readStream(InputStream input)
            throws Exception {

        if (input == null) {
            return "";
        }

        StringBuilder result = new StringBuilder();

        try (BufferedReader reader =
                     new BufferedReader(
                             new InputStreamReader(
                                     input,
                                     StandardCharsets.UTF_8))) {

            String line;

            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private void showCallbackError() {
        if (status == null) {
            render(false);
        }

        status.setText(
                "تعذر تسجيل الدخول. حاول مرة أخرى.");
    }

    // ───────────── ربط واجهات XML ─────────────

    private void render(boolean signup) {
        registration = signup;
        awaitingOtp = false;
        busy = false;
        pendingOtpIdentifier = null;

        otpHandler.removeCallbacks(otpCountdownRunnable);

        if (signup) {
            setContentView(R.layout.activity_auth_register);
            bindRegisterViews();
        } else {
            setContentView(R.layout.activity_auth_login);
            bindLoginViews();
        }

        clearStatus();
    }

    private void bindLoginViews() {
        identifier = findViewById(
                R.id.auth_login_email);

        password = findViewById(
                R.id.auth_login_password);

        status = findViewById(
                R.id.auth_login_status);

        primaryButton = findViewById(
                R.id.auth_login_submit);

        TextView switchButton = findViewById(
                R.id.auth_login_switch);

        primaryButton.setOnClickListener(
                view -> submit());

        switchButton.setOnClickListener(
                view -> render(true));
    }

    private void bindRegisterViews() {
        firstName = findViewById(
                R.id.auth_register_first_name);

        lastName = findViewById(
                R.id.auth_register_last_name);

        identifier = findViewById(
                R.id.auth_register_email);

        password = findViewById(
                R.id.auth_register_password);

        confirmation = findViewById(
                R.id.auth_register_confirmation);

        otpCode = findViewById(
                R.id.auth_register_otp_code);

        status = findViewById(
                R.id.auth_register_status);

        otpSection = findViewById(
                R.id.auth_register_otp_section);

        otpFeedback = findViewById(
                R.id.auth_register_otp_feedback);

        otpSuccessIcon = findViewById(
                R.id.auth_register_otp_success_icon);

        otpCountdown = findViewById(
                R.id.auth_register_otp_countdown);

        verifyEmailButton = findViewById(
                R.id.auth_register_send_code);

        confirmOtpButton = findViewById(
                R.id.auth_register_confirm_otp);

        resendOtpButton = findViewById(
                R.id.auth_register_resend_otp);

        primaryButton = findViewById(
                R.id.auth_register_submit);

        TextView switchButton = findViewById(
                R.id.auth_register_switch);

        verifyEmailButton.setOnClickListener(
                view -> sendRegistrationCode());

        confirmOtpButton.setOnClickListener(
                view -> verifyOtp());

        resendOtpButton.setOnClickListener(
                view -> resendOtp());

        primaryButton.setOnClickListener(
                view -> submit());

        switchButton.setOnClickListener(
                view -> render(false));

        otpCode.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(6)
        });

        otpSection.setVisibility(View.GONE);
        resetOtpFeedback();
    }

    private void clearStatus() {
        if (status != null) {
            status.setText("");
            status.setVisibility(View.GONE);
        }
    }

    private void showStatus(String message) {
        if (status == null) {
            return;
        }

        status.setText(message);
        status.setVisibility(
                message == null || message.isEmpty()
                        ? View.GONE
                        : View.VISIBLE);
    }

    private void resetOtpFeedback() {
        if (otpFeedback != null) {
            otpFeedback.setText("");
        }

        if (otpSuccessIcon != null) {
            otpSuccessIcon.setVisibility(View.GONE);
        }
    }
        // ───────────── شاشة القفل بالبصمة ─────────────

    private void renderLock() {
        registration = false;
        awaitingOtp = false;
        busy = false;

        setContentView(R.layout.activity_auth_login);

        // شاشة القفل مستقلة عن واجهتي المصادقة.
        // نستخدم تخطيط الدخول دون تشغيل تسجيل الدخول العادي.
        TextView brand = findViewById(
                R.id.auth_login_brand);

        TextView title = findViewById(
                R.id.auth_login_title);

        TextView subtitle = findViewById(
                R.id.auth_login_subtitle);

        EditText email = findViewById(
                R.id.auth_login_email);

        EditText pass = findViewById(
                R.id.auth_login_password);

        TextView switchButton = findViewById(
                R.id.auth_login_switch);

        Button loginButton = findViewById(
                R.id.auth_login_submit);

        status = findViewById(
                R.id.auth_login_status);

        brand.setVisibility(View.GONE);
        title.setText("التطبيق مقفل");
        subtitle.setText("استخدم البصمة لفتح زاجل");

        email.setVisibility(View.GONE);
        pass.setVisibility(View.GONE);
        loginButton.setVisibility(View.GONE);

        switchButton.setText("تسجيل الدخول بحساب آخر");
        switchButton.setOnClickListener(view -> {
            try {
                BiometricHelper.setEnabled(this, false);
                container.auth.signOut();
            } catch (Exception ignored) {
                // نكمل إلى شاشة الدخول في كل الأحوال.
            }

            render(false);
        });

        status.setVisibility(View.GONE);

        promptBiometric();
    }

    private void promptBiometric() {
        BiometricHelper.authenticate(
                this,
                "فتح زاجل",
                new BiometricHelper.Callback() {
                    @Override
                    public void onSuccess() {
                        runOnUiThread(() -> openHome());
                    }

                    @Override
                    public void onFailure() {
                        // تبقى شاشة القفل ظاهرة لإعادة المحاولة.
                    }
                });
    }

    // ───────────── الدخول وإنشاء الحساب ─────────────

    private void submit() {
        if (busy) {
            return;
        }

        if (registration && awaitingOtp) {
            verifyOtp();
            return;
        }

        String value = identifier.getText()
                .toString().trim();

        String pass = password.getText().toString();

        if (!android.util.Patterns.EMAIL_ADDRESS
                .matcher(value).matches()) {
            showStatus("أدخل بريدًا إلكترونيًا صحيحًا.");
            return;
        }

        if (pass.length() < 6) {
            showStatus(
                    "أدخل كلمة مرور من 6 أحرف على الأقل.");
            return;
        }

        if (registration) {
            String first = firstName.getText()
                    .toString().trim();

            String last = lastName.getText()
                    .toString().trim();

            if (first.isEmpty() || last.isEmpty()) {
                showStatus(
                        "اكتب الاسم الأول واسم العائلة.");
                return;
            }

            if (!pass.equals(
                    confirmation.getText().toString())) {
                showStatus(
                        "كلمتا المرور غير متطابقتين.");
                return;
            }

            showStatus("");
            setBusy(true);

            container.auth.signUpIdentifier(
                    first,
                    last,
                    value,
                    pass,
                    resultCallback());

        } else {
            showStatus("");
            setBusy(true);

            container.auth.signInIdentifier(
                    value,
                    pass,
                    resultCallback());
        }
    }

    /**
     * إرسال رمز التسجيل.
     *
     * تنبيه: تنفيذ SupabaseAuthRepository الحالي يشترط
     * الاسم الأول واسم العائلة في طلب الإرسال.
     * لذلك لا يمكن حذف هذا الشرط من Activity وحدها.
     */
    private void sendRegistrationCode() {
        if (busy || awaitingOtp) {
            return;
        }

        String value = identifier.getText()
                .toString().trim();

        if (!android.util.Patterns.EMAIL_ADDRESS
                .matcher(value).matches()) {
            showStatus("أدخل بريدًا إلكترونيًا صحيحًا.");
            return;
        }

        String first = firstName.getText()
                .toString().trim();

        String last = lastName.getText()
                .toString().trim();

        if (first.isEmpty() || last.isEmpty()) {
            showStatus(
                    "اكتب الاسم الأول واسم العائلة لإرسال الرمز.");
            return;
        }

        String pass = password.getText().toString();

        if (pass.length() < 6) {
            showStatus(
                    "أدخل كلمة مرور من 6 أحرف على الأقل.");
            return;
        }

        if (!pass.equals(
                confirmation.getText().toString())) {
            showStatus(
                    "كلمتا المرور غير متطابقتين.");
            return;
        }

        showStatus("");
        setBusy(true);

        container.auth.signUpIdentifier(
                first,
                last,
                value,
                pass,
                new AuthRepository.Callback<UserSession>() {

                    @Override
                    public void success(UserSession session) {
                        runOnUiThread(() -> {
                            setBusy(false);

                            if (session != null) {
                                openProfileSetup();
                                return;
                            }

                            pendingOtpIdentifier = value;
                            awaitingOtp = true;

                            firstName.setEnabled(false);
                            lastName.setEnabled(false);
                            identifier.setEnabled(false);
                            password.setEnabled(false);
                            confirmation.setEnabled(false);

                            verifyEmailButton.setEnabled(false);
                            otpSection.setVisibility(View.VISIBLE);

                            otpCountdown.setText(
                                    "تم إرسال الرمز إلى بريدك الإلكتروني.");

                            resetOtpFeedback();
                            startOtpCountdown();

                            showStatus(
                                    "أدخل الرمز لتأكيد حسابك.");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            showStatus(friendly(error));
                        });
                    }
                });
    }

    private AuthRepository.Callback<UserSession>
    resultCallback() {

        return new AuthRepository.Callback<UserSession>() {

            @Override
            public void success(UserSession session) {
                runOnUiThread(() -> {
                    setBusy(false);

                    if (session == null) {
                        pendingOtpIdentifier =
                                identifier.getText()
                                        .toString().trim();

                        awaitingOtp = true;

                        if (verifyEmailButton != null) {
                            verifyEmailButton.setEnabled(false);
                        }

                        if (firstName != null) {
                            firstName.setEnabled(false);
                        }

                        if (lastName != null) {
                            lastName.setEnabled(false);
                        }

                        identifier.setEnabled(false);
                        password.setEnabled(false);

                        if (confirmation != null) {
                            confirmation.setEnabled(false);
                        }

                        if (otpSection != null) {
                            otpSection.setVisibility(View.VISIBLE);
                        }

                        if (otpCountdown != null) {
                            otpCountdown.setText(
                                    "تم إرسال الرمز إلى بريدك الإلكتروني.");
                        }

                        startOtpCountdown();
                        showStatus(
                                "أدخل الرمز لتأكيد حسابك.");

                    } else {
                        if (registration) {
                            openProfileSetup();
                        } else {
                            openHome();
                        }
                    }
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> {
                    setBusy(false);
                    showStatus(friendly(error));
                });
            }
        };
    }

    // ───────────── تأكيد OTP ─────────────

    private void verifyOtp() {
        if (busy) {
            return;
        }

        if (pendingOtpIdentifier == null
                || pendingOtpIdentifier.trim().isEmpty()) {
            showStatus("ارجع وسجّل من جديد.");
            return;
        }

        String token = otpCode.getText()
                .toString().trim();

        if (!token.matches("[0-9]{6}")) {
            showStatus(
                    "أدخل رمز التحقق المكوّن من 6 أرقام.");
            return;
        }

        showStatus("");
        setBusy(true);

        container.auth.verifySignUpOtp(
                pendingOtpIdentifier,
                token,
                new AuthRepository.Callback<UserSession>() {

                    @Override
                    public void success(UserSession session) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            showOtpSuccess();

                            if (session == null) {
                                showStatus(
                                        "تم التحقق. سجّل الدخول الآن.");
                            } else {
                                awaitingOtp = false;

                                otpHandler.postDelayed(() -> {
                                    if (isFinishing()
                                            || isDestroyed()) {
                                        return;
                                    }

                                    if (registration) {
                                        openProfileSetup();
                                    } else {
                                        openHome();
                                    }
                                }, 900L);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            showOtpError();
                            showStatus(friendly(error));
                        });
                    }
                });
    }

    private void showOtpSuccess() {
        if (otpSuccessIcon == null
                || otpFeedback == null) {
            return;
        }

        otpSuccessIcon.setText("✓");
        otpSuccessIcon.setTextColor(
                Color.rgb(28, 145, 75));

        GradientDrawable circle =
                new GradientDrawable();

        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.rgb(232, 248, 237));
        circle.setStroke(
                dp(2), Color.rgb(28, 145, 75));

        otpSuccessIcon.setBackground(circle);
        otpSuccessIcon.setVisibility(View.VISIBLE);

        otpFeedback.setText("تم التحقق بنجاح");
        otpFeedback.setTextColor(
                Color.rgb(28, 145, 75));
    }

    private void showOtpError() {
        if (otpSuccessIcon == null
                || otpFeedback == null) {
            return;
        }

        otpSuccessIcon.setText("×");
        otpSuccessIcon.setTextColor(
                Color.rgb(200, 55, 55));

        GradientDrawable circle =
                new GradientDrawable();

        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.rgb(253, 235, 235));
        circle.setStroke(
                dp(2), Color.rgb(200, 55, 55));

        otpSuccessIcon.setBackground(circle);
        otpSuccessIcon.setVisibility(View.VISIBLE);

        otpFeedback.setText(
                "تعذر التحقق من الرمز");

        otpFeedback.setTextColor(
                Color.rgb(200, 55, 55));
    }
        // ───────────── عداد وإعادة إرسال OTP ─────────────

    private void startOtpCountdown() {
        otpHandler.removeCallbacks(
                otpCountdownRunnable);

        otpResendAt =
                System.currentTimeMillis() + 60_000L;

        if (resendOtpButton != null) {
            resendOtpButton.setEnabled(false);
        }

        otpHandler.post(otpCountdownRunnable);
    }

    private void resendOtp() {
        if (busy
                || pendingOtpIdentifier == null
                || pendingOtpIdentifier.trim().isEmpty()) {
            return;
        }

        if (System.currentTimeMillis() < otpResendAt) {
            return;
        }

        setBusy(true);
        showStatus("");

        container.auth.resendSignUpOtp(
                pendingOtpIdentifier,
                new AuthRepository.Callback<Void>() {

                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            resetOtpFeedback();
                            startOtpCountdown();

                            showStatus(
                                    "تم إرسال رمز جديد.");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            showStatus(friendly(error));

                            String message =
                                    error == null
                                            ? ""
                                            : error.getMessage();

                            if (message != null
                                    && message.toLowerCase(
                                            Locale.ROOT)
                                            .contains(
                                                    "otp_hourly_limit")) {

                                long retrySeconds =
                                        retryAfterSeconds(message);

                                otpResendAt =
                                        System.currentTimeMillis()
                                                + retrySeconds
                                                * 1000L;

                                otpHandler.removeCallbacks(
                                        otpCountdownRunnable);

                                otpHandler.post(
                                        otpCountdownRunnable);

                            } else if (
                                    System.currentTimeMillis()
                                            >= otpResendAt
                                            && resendOtpButton
                                            != null) {

                                resendOtpButton.setEnabled(true);
                            }
                        });
                    }
                });
    }

    // ───────────── حالة تنفيذ الطلب ─────────────

    private void setBusy(boolean value) {
        busy = value;

        if (primaryButton != null) {
            primaryButton.setEnabled(!value);
            primaryButton.setAlpha(
                    value ? 0.6f : 1f);
        }

        if (verifyEmailButton != null) {
            verifyEmailButton.setEnabled(
                    !value && !awaitingOtp);
        }

        if (confirmOtpButton != null) {
            confirmOtpButton.setEnabled(!value);
        }

        if (resendOtpButton != null && value) {
            resendOtpButton.setEnabled(false);
        }
    }

    // ───────────── رسائل الأخطاء ─────────────

    /** يحوّل أخطاء الخادم إلى رسائل عربية مفهومة. */
    private String friendly(Exception error) {
        String message =
                error == null ? null : error.getMessage();

        if (message == null
                || message.trim().isEmpty()) {
            return GENERIC_ERROR;
        }

        String lower =
                message.toLowerCase(Locale.ROOT);

        if (lower.contains("invalid login")
                || lower.contains("invalid_credentials")) {
            return "بيانات الدخول غير صحيحة.";
        }

        if (lower.contains("not confirmed")
                || lower.contains("email_not_confirmed")) {
            return "لم يتم تأكيد الحساب بعد.";
        }

        if (lower.contains("already")
                || lower.contains("user_already_exists")) {
            return "هذا الحساب مسجّل بالفعل.";
        }

        if (lower.contains("weak_password")
                || lower.contains("should be at least")) {
            return "كلمة المرور ضعيفة. اختر كلمة أقوى.";
        }

        if (lower.contains("otp_hourly_limit")) {
            long seconds =
                    retryAfterSeconds(message);

            return "وصلت إلى الحد المسموح لإرسال "
                    + "رموز التحقق. حاول مرة أخرى بعد "
                    + formatRetryWait(seconds)
                    + ".";
        }

        if (lower.contains("rate limit")
                || lower.contains("rate_limit")
                || lower.contains("http 429")) {
            return "محاولات كثيرة. انتظر قليلًا ثم حاول مجددًا.";
        }

        if (lower.contains("otp_expired")
                || lower.contains("token has expired")
                || lower.contains("invalid")) {
            return "رمز التحقق غير صحيح أو انتهت صلاحيته.";
        }

        if (lower.contains("network")
                || lower.contains("connection")) {
            return "تعذر الاتصال. تحقق من الإنترنت وحاول مجددًا.";
        }

        return GENERIC_ERROR;
    }

    private long retryAfterSeconds(String message) {
        if (message == null
                || message.trim().isEmpty()) {
            return 3600L;
        }

        try {
            int start = message.indexOf('{');
            int end = message.lastIndexOf('}');

            if (start >= 0 && end > start) {
                JSONObject response =
                        new JSONObject(
                                message.substring(
                                        start, end + 1));

                return Math.max(
                        1L,
                        response.optLong(
                                "retry_after_seconds",
                                3600L));
            }

        } catch (Exception ignored) {
            // نستخدم القيمة الافتراضية عند تعذر قراءة الرد.
        }

        return 3600L;
    }

    private String formatRetryWait(long seconds) {
        if (seconds >= 3600L) {
            long hours = seconds / 3600L;

            long minutes =
                    (seconds % 3600L + 59L) / 60L;

            if (minutes == 60L) {
                hours++;
                minutes = 0L;
            }

            return minutes == 0L
                    ? hours + " ساعة"
                    : hours + " ساعة و"
                            + minutes + " دقيقة";
        }

        if (seconds >= 60L) {
            return ((seconds + 59L) / 60L)
                    + " دقيقة";
        }

        return seconds + " ثانية";
    }

    // ───────────── الانتقال إلى بقية التطبيق ─────────────

    private void openHome() {
        Intent intent =
                new Intent(this, MainActivity.class);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    private void openProfileSetup() {
        Intent intent =
                new Intent(this, ProfileSetupActivity.class);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    // ───────────── أدوات مساعدة ─────────────

    private int dp(float value) {
        return (int) (
                value * getResources()
                        .getDisplayMetrics().density
                        + 0.5f);
    }
}
