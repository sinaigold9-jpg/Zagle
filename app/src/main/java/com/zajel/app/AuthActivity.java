package com.zajel.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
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

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AuthActivity extends Activity {

    private AppContainer container;
    private LinearLayout form;
    private EditText firstName, lastName, identifier, password, confirmation;
    private TextView status;
    private boolean registration;
    private boolean processingCallback;

    private final ExecutorService authExecutor =
            Executors.newSingleThreadExecutor();

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        container = ((ZajelApplication) getApplication()).container();

        if (handleCallback(getIntent())) {
            render(false);
            status.setText("جارٍ التحقق من جلسة التأكيد…");
            return;
        }

        if (container.auth.current() != null) {
            openHome();
        } else {
            render(false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (handleCallback(intent)) {
            if (status != null) {
                status.setText("جارٍ التحقق من جلسة التأكيد…");
            }
        }
    }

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

        processingCallback = true;

        String fragment = uri.getFragment();

        if (fragment == null || fragment.isEmpty()) {
            processingCallback = false;
            return false;
        }

        Uri parameters = Uri.parse(
                "https://callback.invalid/?" + fragment
        );

        String accessToken =
                parameters.getQueryParameter("access_token");

        String refreshToken =
                parameters.getQueryParameter("refresh_token");

        if (accessToken == null || accessToken.isEmpty()
                || refreshToken == null || refreshToken.isEmpty()) {
            processingCallback = false;
            showCallbackError(
                    "رابط العودة لا يحتوي على بيانات جلسة مكتملة."
            );
            return true;
        }

        authExecutor.execute(() -> {
            HttpURLConnection connection = null;

            try {
                URL url = new URL(
                        SupabaseConfig.url() + "/auth/v1/user"
                );

                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty(
                        "apikey", SupabaseConfig.key()
                );
                connection.setRequestProperty(
                        "Authorization", "Bearer " + accessToken
                );
                connection.setRequestProperty(
                        "Accept", "application/json"
                );

                int responseCode = connection.getResponseCode();

                InputStream input = responseCode >= 400
                        ? connection.getErrorStream()
                        : connection.getInputStream();

                StringBuilder content = new StringBuilder();

                if (input != null) {
                    try (BufferedReader reader =
                                 new BufferedReader(
                                         new InputStreamReader(
                                                 input,
                                                 StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            content.append(line);
                        }
                    }
                }

                if (responseCode < 200 || responseCode >= 300) {
                    throw new Exception(
                            "رفض Supabase التحقق من الجلسة. رمز الاستجابة: "
                                    + responseCode
                    );
                }

                JSONObject user = new JSONObject(content.toString());

                String userId = user.optString("id", "");
                String email = user.optString("email", "");

                if (userId.isEmpty()) {
                    throw new Exception(
                            "لم يرجع Supabase هوية مستخدم صالحة."
                    );
                }

                SecureSessionStore store =
                        new SecureSessionStore(getApplicationContext());

                store.save(new UserSession(
                        accessToken,
                        userId,
                        email
                ));

                runOnUiThread(() -> {
                    processingCallback = false;
                    openHome();
                });

            } catch (Exception error) {
                runOnUiThread(() -> {
                    processingCallback = false;
                    showCallbackError(
                            "تعذر التحقق من الجلسة: "
                                    + (error.getMessage() == null
                                    ? "حدث خطأ غير معروف"
                                    : error.getMessage())
                    );
                });
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });

        return true;
    }

    private void showCallbackError(String message) {
        if (form == null) {
            render(false);
        }

        if (status != null) {
            status.setText(message);
        }
    }

    private void render(boolean signup) {
        registration = signup;

        ScrollView scroll = new ScrollView(this);

        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setGravity(Gravity.CENTER_HORIZONTAL);
        form.setPadding(48, 64, 48, 36);
        form.setBackgroundColor(Color.rgb(247, 249, 252));

        scroll.addView(form);
        setContentView(scroll);

        TextView brand = text("ZAJEL", 30, Color.rgb(24, 45, 61));
        brand.setGravity(Gravity.CENTER);
        form.addView(brand);

        TextView subtitle = text(
                signup ? "أنشئ حسابك الآمن" : "مرحباً بعودتك",
                20,
                Color.rgb(55, 70, 85)
        );

        subtitle.setGravity(Gravity.CENTER);
        form.addView(subtitle);

        if (signup) {
            firstName = field("الاسم الأول");
            lastName = field("اسم العائلة");
            form.addView(firstName);
            form.addView(lastName);
        }

        identifier = field("البريد الإلكتروني أو رقم الهاتف");
        identifier.setInputType(InputType.TYPE_CLASS_TEXT);
        form.addView(identifier);

        password = field("كلمة المرور");
        password.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD
        );
        form.addView(password);

        if (signup) {
            confirmation = field("تأكيد كلمة المرور");
            confirmation.setInputType(
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_PASSWORD
            );
            form.addView(confirmation);
        }

        Button submit = button(
                signup ? "إنشاء الحساب" : "تسجيل الدخول"
        );

        form.addView(submit);
        submit.setOnClickListener(v -> submit());

        Button toggle = button(
                signup
                        ? "لديك حساب؟ تسجيل الدخول"
                        : "مستخدم جديد؟ إنشاء حساب"
        );

        form.addView(toggle);
        toggle.setOnClickListener(v -> render(!registration));

        status = text("", 14, Color.rgb(180, 55, 55));
        form.addView(status);
    }

    private void submit() {
        String value = identifier.getText().toString().trim();
        String pass = password.getText().toString();

        if (value.isEmpty() || pass.length() < 6) {
            status.setText(
                    "أدخل وسيلة التسجيل وكلمة مرور من 6 أحرف على الأقل"
            );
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

            status.setText("جارٍ إنشاء الحساب…");

            container.auth.signUpIdentifier(
                    first, last, value, pass, resultCallback()
            );

        } else {
            status.setText("جارٍ تسجيل الدخول…");

            container.auth.signInIdentifier(
                    value, pass, resultCallback()
            );
        }
    }

    private AuthRepository.Callback<UserSession> resultCallback() {
        return new AuthRepository.Callback<UserSession>() {
            @Override
            public void success(UserSession session) {
                runOnUiThread(() -> {
                    if (session == null) {
                        status.setText(
                                "تم إرسال طلب التسجيل. تحقق من بريدك الإلكتروني."
                        );
                    } else {
                        openHome();
                    }
                });
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() -> status.setText(
                        "تعذر إتمام العملية: "
                                + (error.getMessage() == null
                                ? "تحقق من البيانات"
                                : error.getMessage())
                ));
            }
        };
    }

    private void openHome() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private EditText field(String hint) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setTextSize(16);
        edit.setSingleLine(true);
        edit.setPadding(24, 8, 24, 8);
        edit.setLayoutParams(
                new LinearLayout.LayoutParams(-1, 64)
        );
        return edit;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setLayoutParams(
                new LinearLayout.LayoutParams(-1, 62)
        );
        return button;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, 12, 0, 12);
        return view;
    }
                    }
            
