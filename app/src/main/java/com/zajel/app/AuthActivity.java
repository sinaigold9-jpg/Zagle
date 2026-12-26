package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
    private LinearLayout form;

    private EditText firstName;
    private EditText lastName;
    private EditText identifier;
    private EditText password;
    private EditText confirmation;
    private EditText otpCode;
    private TextView otpFeedback;
    private TextView otpSuccessIcon;

    private TextView status;
    private Button primaryButton;

    private String pendingOtpIdentifier;

    private LinearLayout otpSection;
    private Button verifyEmailButton;
    private Button resendOtpButton;
    private TextView otpCountdown;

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
                otpCountdown.setText("يمكنك طلب رمز جديد الآن");
                return;
            }

            resendOtpButton.setEnabled(false);
            otpCountdown.setText(
                    "إعادة الإرسال بعد "
                            + ((remaining + 999) / 1000)
                            + " ثانية"
            );

            otpHandler.postDelayed(this, 1000);
        }
    };

    private boolean registration;
    private boolean awaitingOtp;
    private boolean processingCallback;
    private boolean busy;

    private final ExecutorService authExecutor =
            Executors.newSingleThreadExecutor();

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private int color(int resourceId) {
        return getResources().getColor(resourceId);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        container = ((ZajelApplication) getApplication()).container();

        if (handleCallback(getIntent())) {
            if (form == null) {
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

    /** يفتح الرئيسية مباشرة، أو يطلب البصمة إن كان القفل مفعّلًا. */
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

        if (accessToken == null || accessToken.trim().isEmpty()) {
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

                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);

                connection.setRequestProperty(
                        "apikey", SupabaseConfig.key());
                connection.setRequestProperty(
                        "Authorization", "Bearer " + accessToken);
                connection.setRequestProperty(
                        "Accept", "application/json");

                int responseCode = connection.getResponseCode();

                InputStream input = responseCode >= 200
                        && responseCode < 300
                        ? connection.getInputStream()
                        : connection.getErrorStream();

                String responseText = readStream(input);

                if (responseCode < 200 || responseCode >= 300) {
                    throw new Exception("rejected");
                }

                JSONObject user = new JSONObject(responseText);
                String userId = user.optString("id", "");

                String email = user.optString(
                        "email", user.optString("phone", ""));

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

    private String readStream(InputStream input) throws Exception {
        if (input == null) {
            return "";
        }

        StringBuilder result = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;

            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private void showCallbackError() {
        if (form == null || status == null) {
            render(false);
        }

        status.setText("تعذر تسجيل الدخول. حاول مرة أخرى.");
    }

    // ───────────── الشاشات ─────────────

    /** يبني صفحة جديدة ويضع رأس التطبيق، ثم يعيد ترك المحتوى للمستدعي. */
    private void newPage(String subtitleText, int subtitleSize) {
        busy = false;
        primaryButton = null;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(color(R.color.zajel_background));

        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setGravity(Gravity.CENTER_HORIZONTAL);
        form.setPadding(dp(24), dp(24), dp(24), dp(24));
        form.setBackgroundColor(color(R.color.zajel_background));

        scroll.addView(form, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(scroll);

        TextView brand = text("ZAJEL", 30, color(R.color.zajel_ink));
        brand.setGravity(Gravity.CENTER);
        addText(brand);

        TextView subtitle = text(
                subtitleText,
                subtitleSize,
                color(R.color.zajel_muted));
        subtitle.setGravity(Gravity.CENTER);
        addText(subtitle);
    }

    private void addStatus() {
        status = text("", 14, Color.rgb(200, 65, 65));
        status.setGravity(Gravity.CENTER);
        addText(status);
    }
        private void render(boolean signup) {
        registration = signup;
        awaitingOtp = false;
        pendingOtpIdentifier = null;
        otpHandler.removeCallbacks(otpCountdownRunnable);

        newPage(signup ? "أنشئ حسابك الآمن" : "مرحباً بعودتك", 20);

        if (signup) {
            firstName = field("الاسم الأول");
            lastName = field("اسم العائلة");
            addField(firstName);
            addField(lastName);
        }

        identifier = field("البريد الإلكتروني");
        identifier.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        if (signup) {
            LinearLayout emailRow = new LinearLayout(this);
            emailRow.setOrientation(LinearLayout.HORIZONTAL);
            emailRow.setGravity(Gravity.CENTER_VERTICAL);

            emailRow.addView(
                    identifier,
                    new LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f));

            verifyEmailButton = button("إرسال الرمز");

            emailRow.addView(
                    verifyEmailButton,
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams rowParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);

            rowParams.bottomMargin = dp(10);
            form.addView(emailRow, rowParams);
            verifyEmailButton.setOnClickListener(v -> submit());

        } else {
            addField(identifier);
        }

        password = field("كلمة المرور");
        password.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addField(password);

        if (signup) {
            confirmation = field("تأكيد كلمة المرور");
            confirmation.setInputType(
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            addField(confirmation);

            otpSection = new LinearLayout(this);
            otpSection.setOrientation(LinearLayout.VERTICAL);
            otpSection.setVisibility(View.GONE);

            TextView instructions = text(
                    "أدخل رمز التحقق المكوّن من 6 أرقام المرسل إلى بريدك الإلكتروني",
                    15,
                    color(R.color.zajel_muted));
            instructions.setGravity(Gravity.CENTER);
            otpSection.addView(instructions);

            otpCode = field("رمز التحقق (6 أرقام)");
            otpCode.setInputType(InputType.TYPE_CLASS_NUMBER);
            otpCode.setFilters(new InputFilter[]{
                    new InputFilter.LengthFilter(6)
            });

            otpSection.addView(
                    otpCode,
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout feedbackRow = new LinearLayout(this);
            feedbackRow.setOrientation(LinearLayout.HORIZONTAL);
            feedbackRow.setGravity(Gravity.CENTER);
            feedbackRow.setPadding(0, dp(8), 0, dp(8));

            otpSuccessIcon = new TextView(this);
            otpSuccessIcon.setText("✓");
            otpSuccessIcon.setTextSize(18);
            otpSuccessIcon.setTextColor(Color.rgb(28, 145, 75));
            otpSuccessIcon.setGravity(Gravity.CENTER);
            otpSuccessIcon.setVisibility(View.GONE);

            GradientDrawable successCircle = new GradientDrawable();
            successCircle.setShape(GradientDrawable.OVAL);
            successCircle.setColor(Color.rgb(232, 248, 237));
            successCircle.setStroke(dp(2), Color.rgb(28, 145, 75));
            otpSuccessIcon.setBackground(successCircle);

            LinearLayout.LayoutParams iconParams =
                    new LinearLayout.LayoutParams(dp(32), dp(32));
            iconParams.setMargins(0, 0, dp(8), 0);
            feedbackRow.addView(otpSuccessIcon, iconParams);

            otpFeedback = text("", 14, color(R.color.zajel_muted));
            otpFeedback.setGravity(Gravity.CENTER);
            feedbackRow.addView(
                    otpFeedback,
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));

            otpSection.addView(feedbackRow);

            Button confirmOtp = button("تأكيد الرمز");
            otpSection.addView(confirmOtp);
            confirmOtp.setOnClickListener(v -> verifyOtp());

            resendOtpButton = button("إعادة إرسال الرمز");
            resendOtpButton.setEnabled(false);
            otpSection.addView(resendOtpButton);
            resendOtpButton.setOnClickListener(v -> resendOtp());

            otpCountdown = text(
                    "سيظهر عداد إعادة الإرسال بعد إرسال الرمز",
                    14,
                    color(R.color.zajel_muted));
            otpCountdown.setGravity(Gravity.CENTER);
            otpSection.addView(otpCountdown);

            LinearLayout.LayoutParams otpParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);

            otpParams.bottomMargin = dp(10);
            form.addView(otpSection, otpParams);
        }

        if (!signup) {
            primaryButton = button("تسجيل الدخول");
            addButton(primaryButton);
            primaryButton.setOnClickListener(v -> submit());
        } else {
            primaryButton = null;
        }

        Button toggleButton = button(
                signup
                        ? "لديك حساب؟ تسجيل الدخول"
                        : "مستخدم جديد؟ إنشاء حساب");
        addButton(toggleButton);
        toggleButton.setOnClickListener(v -> render(!registration));

        addStatus();
    }

    private void renderLock() {
        awaitingOtp = false;
        registration = false;

        newPage("التطبيق مقفل", 20);

        Button unlock = button("فتح بالبصمة");
        addButton(unlock);
        unlock.setOnClickListener(v -> promptBiometric());

        Button other = button("تسجيل الدخول بحساب آخر");
        addButton(other);
        other.setOnClickListener(v -> {
            try {
                BiometricHelper.setEnabled(this, false);
                container.auth.signOut();
            } catch (Exception ignored) {
                // نكمل إلى شاشة الدخول في كل الأحوال.
            }

            render(false);
        });

        addStatus();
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
                        // تبقى شاشة القفل ظاهرة ليعيد المستخدم المحاولة.
                    }
                });
    }

    // ───────────── الدخول وإنشاء الحساب ─────────────

    private void submit() {
        if (busy) {
            return;
        }

        if (awaitingOtp) {
            verifyOtp();
            return;
        }

        String value = identifier.getText().toString().trim();
        String pass = password.getText().toString();

        if (!android.util.Patterns.EMAIL_ADDRESS
                .matcher(value)
                .matches()) {
            status.setText("أدخل بريدًا إلكترونيًا صحيحًا.");
            return;
        }

        if (pass.length() < 6) {
            status.setText(
                    "أدخل بياناتك وكلمة مرور من 6 أحرف على الأقل");
            return;
        }

        if (registration) {
            String first = firstName.getText().toString().trim();
            String last = lastName.getText().toString().trim();

            if (first.isEmpty() || last.isEmpty()) {
                status.setText("اكتب الاسم الأول واسم العائلة");
                return;
            }

            if (!pass.equals(confirmation.getText().toString())) {
                status.setText("كلمتا المرور غير متطابقتين");
                return;
            }

            status.setText("");
            setBusy(true);

            container.auth.signUpIdentifier(
                    first, last, value, pass, resultCallback());

        } else {
            status.setText("");
            setBusy(true);

            container.auth.signInIdentifier(
                    value, pass, resultCallback());
        }
    }

    private AuthRepository.Callback<UserSession> resultCallback() {
        return new AuthRepository.Callback<UserSession>() {

            @Override
            public void success(UserSession session) {
                runOnUiThread(() -> {
                    setBusy(false);

                    if (session == null) {
                        pendingOtpIdentifier =
                                identifier.getText().toString().trim();

                        awaitingOtp = true;

                        if (verifyEmailButton != null) {
                            verifyEmailButton.setEnabled(false);
                        }

                        firstName.setEnabled(false);
                        lastName.setEnabled(false);
                        identifier.setEnabled(false);
                        password.setEnabled(false);
                        confirmation.setEnabled(false);

                        otpSection.setVisibility(View.VISIBLE);
                        otpCountdown.setText(
                                "تم إرسال الرمز إلى بريدك الإلكتروني");

                        startOtpCountdown();
                        status.setText("أدخل الرمز لتأكيد حسابك.");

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
                    status.setText(friendly(error));
                });
            }
        };
    }
        private void verifyOtp() {
        if (busy) {
            return;
        }

        if (pendingOtpIdentifier == null
                || pendingOtpIdentifier.trim().isEmpty()) {
            status.setText("ارجع وسجّل من جديد.");
            return;
        }

        String token = otpCode.getText().toString().trim();

        if (!token.matches("[0-9]{6}")) {
            status.setText("أدخل رمز التحقق المكوّن من 6 أرقام.");
            return;
        }

        status.setText("");
        setBusy(true);

        container.auth.verifySignUpOtp(
                pendingOtpIdentifier,
                token,
                new AuthRepository.Callback<UserSession>() {

                    @Override
                    public void success(UserSession session) {
                        runOnUiThread(() -> {
                            setBusy(false);

                            otpSuccessIcon.setText("✓");
otpSuccessIcon.setTextColor(Color.rgb(28, 145, 75));

GradientDrawable successCircle = new GradientDrawable();
successCircle.setShape(GradientDrawable.OVAL);
successCircle.setColor(Color.rgb(232, 248, 237));
successCircle.setStroke(dp(2), Color.rgb(28, 145, 75));
otpSuccessIcon.setBackground(successCircle);
otpSuccessIcon.setVisibility(View.VISIBLE);

otpFeedback.setText("تم التحقق بنجاح");
otpFeedback.setTextColor(Color.rgb(28, 145, 75));

                            if (session == null) {
                                status.setText(
                                        "تم التحقق. سجّل الدخول الآن.");
                            } else {
                                awaitingOtp = false;

                                otpHandler.postDelayed(() -> {
                                    if (isFinishing() || isDestroyed()) {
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
                            otpSuccessIcon.setText("×");
otpSuccessIcon.setTextColor(Color.rgb(200, 55, 55));

GradientDrawable errorCircle = new GradientDrawable();
errorCircle.setShape(GradientDrawable.OVAL);
errorCircle.setColor(Color.rgb(253, 235, 235));
errorCircle.setStroke(dp(2), Color.rgb(200, 55, 55));
otpSuccessIcon.setBackground(errorCircle);
otpSuccessIcon.setVisibility(View.VISIBLE);

otpFeedback.setText("تعذر التحقق من الرمز");
otpFeedback.setTextColor(Color.rgb(200, 55, 55));
status.setText(friendly(error));
                        });
                    }
                });
    }

    private void startOtpCountdown() {
        otpHandler.removeCallbacks(otpCountdownRunnable);

        otpResendAt = System.currentTimeMillis() + 60_000L;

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
        status.setText("");

        container.auth.resendSignUpOtp(
                pendingOtpIdentifier,
                new AuthRepository.Callback<Void>() {

                    @Override
                    public void success(Void ignored) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            startOtpCountdown();
                            status.setText("تم إرسال رمز جديد.");
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            setBusy(false);
                            status.setText(friendly(error));

                            String message = error == null
                                    ? ""
                                    : error.getMessage();

                            if (message != null
                                    && message.toLowerCase(Locale.ROOT)
                                            .contains("otp_hourly_limit")) {
                                long retrySeconds =
                                        retryAfterSeconds(message);

                                otpResendAt = System.currentTimeMillis()
                                        + retrySeconds * 1000L;

                                otpHandler.removeCallbacks(
                                        otpCountdownRunnable);
                                otpHandler.post(otpCountdownRunnable);

                            } else if (System.currentTimeMillis()
                                            >= otpResendAt
                                    && resendOtpButton != null) {
                                resendOtpButton.setEnabled(true);
                            }
                        });
                    }
                });
    }

    private void setBusy(boolean value) {
        busy = value;

        if (primaryButton != null) {
            primaryButton.setEnabled(!value);
            primaryButton.setAlpha(value ? 0.6f : 1f);
        }

        if (verifyEmailButton != null) {
            verifyEmailButton.setEnabled(!value && !awaitingOtp);
        }

        if (resendOtpButton != null && value) {
            resendOtpButton.setEnabled(false);
        }
    }

    /** يحوّل أي خطأ إلى جملة عربية بسيطة بلا تفاصيل تقنية. */
    private String friendly(Exception error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return GENERIC_ERROR;
        }

        String lower = message.toLowerCase(Locale.ROOT);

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
            long seconds = retryAfterSeconds(message);
            return "وصلت إلى الحد المسموح لإرسال رموز التحقق. "
                    + "حاول مرة أخرى بعد "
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
        if (message == null || message.trim().isEmpty()) {
            return 3600L;
        }

        try {
            int start = message.indexOf('{');
            int end = message.lastIndexOf('}');

            if (start >= 0 && end > start) {
                JSONObject response = new JSONObject(
                        message.substring(start, end + 1));

                return Math.max(
                        1L,
                        response.optLong("retry_after_seconds", 3600L));
            }
        } catch (Exception ignored) {
            // نستخدم القيمة الافتراضية إذا تعذرت قراءة رد الخادم.
        }

        return 3600L;
    }

    private String formatRetryWait(long seconds) {
        if (seconds >= 3600L) {
            long hours = seconds / 3600L;
            long minutes = (seconds % 3600L + 59L) / 60L;

            if (minutes == 60L) {
                hours++;
                minutes = 0L;
            }

            return minutes == 0L
                    ? hours + " ساعة"
                    : hours + " ساعة و" + minutes + " دقيقة";
        }

        if (seconds >= 60L) {
            return ((seconds + 59L) / 60L) + " دقيقة";
        }

        return seconds + " ثانية";
    }
        private void openHome() {
        Intent intent = new Intent(this, MainActivity.class);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    private void openProfileSetup() {
        Intent intent = new Intent(this, ProfileSetupActivity.class);

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        startActivity(intent);
        finish();
    }

    // ───────────── أدوات الواجهة ─────────────

    private EditText field(String hint) {
        EditText edit = new EditText(this);

        edit.setHint(hint);
        edit.setTextSize(16);
        edit.setSingleLine(true);
        edit.setPadding(dp(16), dp(8), dp(16), dp(8));
        edit.setMinHeight(dp(56));

        edit.setTextColor(color(R.color.zajel_ink));
        edit.setHintTextColor(color(R.color.zajel_muted));
        edit.setBackgroundTintList(
                ColorStateList.valueOf(color(R.color.zajel_accent)));

        return edit;
    }

    private Button button(String label) {
        Button button = new Button(this);

        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(false);
        button.setMinHeight(dp(52));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));

        button.setTextColor(color(R.color.zajel_accent_text));
        button.setBackgroundTintList(
                ColorStateList.valueOf(color(R.color.zajel_accent)));

        return button;
    }

    private TextView text(String value, int size, int textColor) {
        TextView view = new TextView(this);

        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(textColor);
        view.setPadding(0, dp(8), 0, dp(8));

        return view;
    }

    private void addText(TextView view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);

        params.bottomMargin = dp(8);
        form.addView(view, params);
    }

    private void addField(EditText view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);

        params.bottomMargin = dp(10);
        form.addView(view, params);
    }

    private void addButton(Button view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);

        params.bottomMargin = dp(8);
        form.addView(view, params);
    }
}
