package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.UserSession;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Changes the primary email / phone through Supabase Auth.
 *
 * Request:  PUT  /auth/v1/user    (Supabase sends a code)
 * Confirm:  POST /auth/v1/verify  (type email_change / phone_change)
 * The old value stays active until the new one is confirmed.
 */
public final class SupabaseAccountRepository
        implements AccountRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseAccountRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void load(Callback<AccountInfo> cb) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                cb.success(fetchInfo(user.accessToken));
            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void requestEmailChange(
            String newEmail,
            Callback<Void> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                String email = newEmail == null
                        ? ""
                        : newEmail.trim().toLowerCase(
                                java.util.Locale.ROOT);

                if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
                        || email.length() > 254) {
                    throw new IllegalArgumentException(
                            "البريد الإلكتروني غير صالح.");
                }

                api.request(
                        "PUT",
                        "/auth/v1/user",
                        user.accessToken,
                        new JSONObject().put("email", email)
                );

                cb.success(null);

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void requestPhoneChange(
            String newPhone,
            Callback<Void> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                String phone = normalizePhone(newPhone);

                api.request(
                        "PUT",
                        "/auth/v1/user",
                        user.accessToken,
                        new JSONObject().put("phone", phone)
                );

                cb.success(null);

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
                  }
          
    @Override
    public void verifyEmailChange(
            String newEmail,
            String code,
            Callback<AccountInfo> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                String email = newEmail == null
                        ? ""
                        : newEmail.trim().toLowerCase(
                                java.util.Locale.ROOT);

                JSONObject body = new JSONObject()
                        .put("type", "email_change")
                        .put("email", email)
                        .put("token", cleanCode(code));

                JSONObject response = api.request(
                        "POST",
                        "/auth/v1/verify",
                        user.accessToken,
                        body
                );

                cb.success(finishVerify(user, response));

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void verifyPhoneChange(
            String newPhone,
            String code,
            Callback<AccountInfo> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONObject body = new JSONObject()
                        .put("type", "phone_change")
                        .put("phone", normalizePhone(newPhone))
                        .put("token", cleanCode(code));

                JSONObject response = api.request(
                        "POST",
                        "/auth/v1/verify",
                        user.accessToken,
                        body
                );

                cb.success(finishVerify(user, response));

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    // ───────────── helpers ─────────────

    /**
     * Supabase returns a fresh session after confirmation.
     * It is saved so the stored tokens stay valid, then the
     * account data is read again.
     */
    private AccountInfo finishVerify(
            UserSession old,
            JSONObject response
    ) throws Exception {

        String accessToken = old.accessToken;
        String access = response.optString("access_token", "");

        if (!access.isEmpty()) {
            accessToken = access;
        }

        AccountInfo info = fetchInfo(accessToken);

        if (!access.isEmpty()) {
            String refresh = response.optString("refresh_token", "");

            if (refresh.isEmpty()) {
                refresh = old.refreshToken;
            }

            sessions.save(new UserSession(
                    access,
                    refresh,
                    old.userId,
                    !info.email.isEmpty() ? info.email : info.phone
            ));
        }

        return info;
    }

    private AccountInfo fetchInfo(String accessToken) throws Exception {
        JSONObject user = api.request(
                "GET",
                "/auth/v1/user",
                accessToken,
                null
        );

        return new AccountInfo(
                text(user, "email"),
                displayPhone(text(user, "phone")),
                text(user, "new_email"),
                displayPhone(text(user, "new_phone"))
        );
    }

    /** Supabase stores phones without "+"; show them in full format. */
    private static String displayPhone(String value) {
        if (value.isEmpty() || value.startsWith("+")) {
            return value;
        }

        return "+" + value;
    }

    private static String normalizePhone(String value) {
        String phone = value == null
                ? ""
                : value.replaceAll("[\\s\\-()]", "");

        if (!phone.matches("^\\+?[0-9]{7,15}$")) {
            throw new IllegalArgumentException(
                    "رقم الهاتف غير صالح. اكتبه بالصيغة الدولية، "
                            + "مثل +201001234567");
        }

        return phone.startsWith("+") ? phone : "+" + phone;
    }

    private static String cleanCode(String value) {
        String code = value == null ? "" : value.trim();

        if (!code.matches("^[0-9]{6}$")) {
            throw new IllegalArgumentException(
                    "أدخل رمز التحقق المكوّن من 6 أرقام.");
        }

        return code;
    }

    private static String text(JSONObject json, String key) {
        if (json == null || json.isNull(key)) {
            return "";
        }

        String value = json.optString(key, "");
        return "null".equalsIgnoreCase(value) ? "" : value.trim();
    }

    /**
     * SupabaseClient reports failures as "HTTP 422: {json}".
     * Reads the readable message from that JSON when possible.
     */
    private static Exception friendly(Exception error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || !message.startsWith("HTTP ")) {
            return error;
        }

        int start = message.indexOf('{');

        if (start < 0) {
            return error;
        }

        try {
            JSONObject json = new JSONObject(message.substring(start));

            String readable = json.optString("msg", "");

            if (readable.isEmpty()) {
                readable = json.optString("error_description", "");
            }

            if (readable.isEmpty()) {
                readable = json.optString("message", "");
            }

            if (readable.isEmpty()) {
                return error;
            }

            return new Exception(readable, error);

        } catch (Exception ignored) {
            return error;
        }
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId.isEmpty()
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً.");
        }

        return user;
    }
      }
