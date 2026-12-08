package com.zajel.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AuthActivity extends AppCompatActivity {

    private SecureSessionStore store;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        store = new SecureSessionStore(this);

        if (handleCallback(getIntent())) {
            return;
        }

        showAuthScreen();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCallback(intent);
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

        String fragment = uri.getFragment();

        if (fragment == null || fragment.isEmpty()) {
            Toast.makeText(
                    this,
                    "لم تصل بيانات جلسة تسجيل الدخول. حاول تسجيل الدخول مرة أخرى.",
                    Toast.LENGTH_LONG
            ).show();
            showAuthScreen();
            return true;
        }

        Uri fragmentUri = Uri.parse("https://callback.local/?" + fragment);

        String accessToken = fragmentUri.getQueryParameter("access_token");
        String refreshToken = fragmentUri.getQueryParameter("refresh_token");

        if (accessToken == null || accessToken.trim().isEmpty()) {
            Toast.makeText(
                    this,
                    "لم يتم العثور على رمز الدخول. حاول مرة أخرى.",
                    Toast.LENGTH_LONG
            ).show();
            showAuthScreen();
            return true;
        }

        verifyAndSaveSession(accessToken, refreshToken);
        return true;
    }

    private void verifyAndSaveSession(String accessToken, String refreshToken) {
        executor.execute(() -> {
            HttpURLConnection connection = null;

            try {
                URL url = new URL(
                        SupabaseConfig.url() + "/auth/v1/user"
                );

                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty(
                        "apikey",
                        SupabaseConfig.key()
                );
                connection.setRequestProperty(
                        "Authorization",
                        "Bearer " + accessToken
                );

                int status = connection.getResponseCode();

                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream()
                        : connection.getErrorStream();

                String responseText = readStream(stream);

                if (status < 200 || status >= 300) {
                    throw new Exception(
                            "تعذر التحقق من جلسة الدخول. رمز الاستجابة: " + status
                    );
                }

                JSONObject user = new JSONObject(responseText);

                String userId = user.optString("id", "");
                String email = user.optString(
                        "email",
                        user.optString("phone", "")
                );

                if (userId.isEmpty()) {
                    throw new Exception("لم يتم العثور على بيانات المستخدم.");
                }

                store.save(new UserSession(
                        accessToken,
                        refreshToken,
                        userId,
                        email
                ));

                runOnUiThread(() -> {
                    Toast.makeText(
                            AuthActivity.this,
                            "تم التحقق من الحساب بنجاح",
                            Toast.LENGTH_SHORT
                    ).show();

                    Intent mainIntent = new Intent(
                            AuthActivity.this,
                            MainActivity.class
                    );

                    mainIntent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    );

                    startActivity(mainIntent);
                    finish();
                });

            } catch (Exception error) {
                runOnUiThread(() -> {
                    Toast.makeText(
                            AuthActivity.this,
                            "فشل التحقق من تسجيل الدخول: " + error.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                    showAuthScreen();
                });
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private String readStream(InputStream stream) throws Exception {
        if (stream == null) {
            return "";
        }

        StringBuilder result = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8)
        )) {
            String line;

            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private void showAuthScreen() {
        /*
         * احتفظ هنا بكود واجهة التسجيل وتسجيل الدخول الأصلي
         * الموجود في مشروعك.
         *
         * لا يمكنني إعادة بناء واجهتك الأصلية بدقة من هذا الجزء
         * وحده دون الاطلاع على بقية الملف.
         */
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
            }
