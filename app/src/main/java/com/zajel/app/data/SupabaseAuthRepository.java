package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.UserSession;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONObject;

public final class SupabaseAuthRepository implements AuthRepository {

    private final SupabaseClient api;
    private final SecureSessionStore store;
    private String pendingSignupPassword;
    
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseAuthRepository(
            SupabaseClient api,
            SecureSessionStore store) {
        this.api = api;
        this.store = store;
    }

    @Override
    public UserSession current() {
        return store.read();
    }

    @Override
    public void signIn(
            String email,
            String password,
            Callback<UserSession> callback) {
        signInIdentifier(email, password, callback);
    }

    @Override
    public void signUp(
            String email,
            String password,
            Callback<UserSession> callback) {
        signUpIdentifier("", "", email, password, callback);
    }

    @Override
    public void signInIdentifier(
            String identifier,
            String password,
            Callback<UserSession> callback) {

        executor.execute(() -> {
            try {
                if (!isEmail(identifier)) {
    throw new IllegalArgumentException(
            "تسجيل الدخول متاح باستخدام البريد الإلكتروني فقط."
    );
}

JSONObject body = new JSONObject()
        .put("email", identifier.trim().toLowerCase(
                java.util.Locale.ROOT))
        .put("password", password);

                JSONObject response = api.request(
                        "POST",
                        "/auth/v1/token?grant_type=password",
                        null,
                        body
                );

                callback.success(save(session(response)));

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
public void signUpIdentifier(
        String firstName,
        String lastName,
        String identifier,
        String password,
        Callback<UserSession> callback) {

    executor.execute(() -> {
        try {
            if (!isEmail(identifier)) {
                throw new IllegalArgumentException(
                        "التسجيل متاح باستخدام البريد الإلكتروني فقط."
                );
            }

            String email = identifier.trim().toLowerCase(
                    java.util.Locale.ROOT
            );

            String first = firstName == null
                    ? ""
                    : firstName.trim();

            String last = lastName == null
                    ? ""
                    : lastName.trim();

            if (first.isEmpty() || last.isEmpty()) {
                throw new IllegalArgumentException(
                        "اكتب الاسم الأول واسم العائلة."
                );
            }

            JSONObject body = new JSONObject()
                    .put("action", "send")
                    .put("email", email)
                    .put("first_name", first)
                    .put("last_name", last);

            api.request(
                    "POST",
                    "/functions/v1/auth-email-otp",
                    null,
                    body
            );

            pendingSignupPassword = password;
            callback.success(null);

        } catch (Exception error) {
            callback.error(error);
        }
    });
}
    @Override
    public void requestSignUpOtp(
            String email,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                if (!isEmail(email)) {
                    throw new IllegalArgumentException(
                            "أدخل بريدًا إلكترونيًا صحيحًا."
                    );
                }

                JSONObject body = new JSONObject()
                        .put("action", "send")
                        .put(
                                "email",
                                email.trim().toLowerCase(
                                        java.util.Locale.ROOT
                                )
                        );

                api.request(
                        "POST",
                        "/functions/v1/auth-email-otp",
                        null,
                        body
                );

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    @Override
public void resendSignUpOtp(
        String email,
        Callback<Void> callback
) {
    executor.execute(() -> {
        try {
            if (!isEmail(email)) {
                throw new IllegalArgumentException(
                        "أدخل بريدًا إلكترونيًا صحيحًا."
                );
            }

            JSONObject body = new JSONObject()
                    .put("action", "resend")
                    .put(
                            "email",
                            email.trim().toLowerCase(
                                    java.util.Locale.ROOT
                            )
                    );

            api.request(
                    "POST",
                    "/functions/v1/auth-email-otp",
                    null,
                    body
            );

            callback.success(null);

        } catch (Exception error) {
            callback.error(error);
        }
    });
}
        @Override
    public void verifySignUpOtp(
            String identifier,
            String token,
            Callback<UserSession> callback
    ) {
        callback.error(new IllegalStateException(
                "بيانات التسجيل مطلوبة لإكمال إنشاء الحساب."
        ));
    }

    @Override
    public void verifySignUpOtp(
            String identifier,
            String token,
            String firstName,
            String lastName,
            String password,
            Callback<UserSession> callback
    ) {
        executor.execute(() -> {
            try {
                if (!isEmail(identifier)) {
                    throw new IllegalArgumentException(
                            "أدخل بريدًا إلكترونيًا صحيحًا."
                    );
                }

                String email = identifier.trim().toLowerCase(
                        java.util.Locale.ROOT
                );

                String code = token == null ? "" : token.trim();
                String first = firstName == null ? "" : firstName.trim();
                String last = lastName == null ? "" : lastName.trim();
                String pass = password == null ? "" : password;

                if (!code.matches("\\d{6}")) {
                    throw new IllegalArgumentException(
                            "أدخل رمز التحقق المكوّن من 6 أرقام."
                    );
                }

                if (first.isEmpty() || last.isEmpty()) {
                    throw new IllegalArgumentException(
                            "اكتب الاسم الأول واسم العائلة."
                    );
                }

                if (pass.length() < 6) {
                    throw new IllegalArgumentException(
                            "كلمة المرور يجب ألا تقل عن 6 أحرف."
                    );
                }

                JSONObject verifyBody = new JSONObject()
                        .put("email", email)
                        .put("token", code)
                        .put("type", "signup");

                JSONObject verifyResponse = api.request(
                        "POST",
                        "/auth/v1/verify",
                        null,
                        verifyBody
                );

                UserSession verifiedSession = session(verifyResponse);

                String accessToken = verifyResponse.optString(
                        "access_token",
                        ""
                ).trim();

                if (accessToken.isEmpty()
                        || verifiedSession.userId == null
                        || verifiedSession.userId.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "تم التحقق، لكن لم تُرجع الخدمة بيانات الجلسة كاملة."
                    );
                }

                String fullName = first + " " + last;

                JSONObject userBody = new JSONObject()
                        .put("password", pass)
                        .put(
                                "data",
                                new JSONObject()
                                        .put("first_name", first)
                                        .put("last_name", last)
                                        .put("full_name", fullName)
                        );

                api.request(
                        "PUT",
                        "/auth/v1/user",
                        accessToken,
                        userBody
                );

                save(verifiedSession);

                JSONObject profileBody = new JSONObject()
                        .put("first_name", first)
                        .put("last_name", last)
                        .put("display_name", fullName);

                                try {
                    api.request(
                            "PATCH",
                            "/rest/v1/profiles?id=eq."
                                    + verifiedSession.userId,
                            accessToken,
                            profileBody
                    );
                } catch (Exception profileError) {
                    android.util.Log.e(
                            "SupabaseAuthRepository",
                            "Profile update failed after successful signup",
                            profileError
                    );
                                }

                callback.success(verifiedSession);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void signOut() {
        store.clear();
    }

    private UserSession save(UserSession session) {
        if (session != null) {
            store.save(session);
        }

        return session;
    }

    private UserSession session(JSONObject response) {
        JSONObject user = response.optJSONObject("user");

        String id = user == null
                ? ""
                : user.optString("id", "");

        String email = user == null
                ? ""
                : user.optString(
                        "email",
                        user.optString("phone", "")
                );

        return new UserSession(
                response.optString("access_token", ""),
                response.optString("refresh_token", ""),
                id,
                email
        );
    }

    private boolean isEmail(String value) {
        return value != null && value.contains("@");
    }
}
