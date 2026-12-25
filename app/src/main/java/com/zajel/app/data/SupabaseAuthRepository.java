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
            Callback<UserSession> callback) {

        executor.execute(() -> {
            try {
                if (!isEmail(identifier)) {
                    throw new IllegalArgumentException(
                            "التحقق متاح باستخدام البريد الإلكتروني فقط."
                    );
                }

                JSONObject body = new JSONObject()
                        .put("email", identifier.trim().toLowerCase(
                                java.util.Locale.ROOT))
                        .put("token", token.trim())
                        .put("type", "signup");

                JSONObject response = api.request(
                        "POST",
                        "/auth/v1/verify",
                        null,
                        body
                );

                String accessToken =
                        response.optString("access_token", "").trim();

                if (accessToken.isEmpty()) {
                    throw new IllegalStateException(
                            "تم التحقق، لكن لم تُرجع الخدمة جلسة دخول."
                    );
                }

                UserSession verifiedSession = session(response);

                String password = pendingSignupPassword;

                if (password == null || password.isEmpty()) {
                    throw new IllegalStateException(
                            "تعذر استعادة كلمة المرور. أعد التسجيل."
                    );
                }

                JSONObject passwordBody = new JSONObject()
                        .put("password", password);

                api.request(
                        "PUT",
                        "/auth/v1/user",
                        accessToken,
                        passwordBody
                );

                pendingSignupPassword = null;

                callback.success(save(verifiedSession));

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
