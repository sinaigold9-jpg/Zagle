package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * المصادقة الثنائية عبر Supabase Auth MFA (TOTP).
 *
 * بعد كل تحقق ناجح يُرجع Supabase جلسة جديدة تحمل إثبات الرمز،
 * فتُحفظ هنا، وقاعدة البيانات تقبل تغيير الاسم بناءً عليها.
 */
public final class SupabaseTwoFactorRepository
        implements TwoFactorRepository {

    private static final String BAD_CODE =
            "الرمز غير صحيح أو انتهت صلاحيته. حاول مرة أخرى.";

    private static final String GENERIC =
            "تعذر إكمال العملية. حاول مرة أخرى.";

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseTwoFactorRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void status(Callback<Status> cb) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                cb.success(readStatus(user.accessToken));
            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void beginEnroll(Callback<Enrollment> cb) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                removeUnverified(user.accessToken);

                JSONObject body = new JSONObject()
                        .put("factor_type", "totp")
                        .put("issuer", "Zajel")
                        .put("friendly_name",
                                "Zajel-" + System.currentTimeMillis());

                JSONObject response = api.request(
                        "POST",
                        "/auth/v1/factors",
                        user.accessToken,
                        body
                );

                JSONObject totp = response.optJSONObject("totp");

                String id = response.optString("id", "");
                String secret = totp == null
                        ? "" : totp.optString("secret", "");
                String uri = totp == null
                        ? "" : totp.optString("uri", "");

                if (id.isEmpty() || secret.isEmpty() || uri.isEmpty()) {
                    throw new IllegalStateException(GENERIC);
                }

                cb.success(new Enrollment(id, secret, uri));

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void confirmEnroll(
            String factorId,
            String code,
            Callback<Void> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                if (factorId == null || factorId.trim().isEmpty()) {
                    throw new IllegalStateException(GENERIC);
                }

                challengeAndVerify(user, factorId.trim(), cleanCode(code));
                cb.success(null);

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void verify(String code, Callback<Void> cb) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                Status current = readStatus(user.accessToken);

                if (!current.enabled) {
                    throw new IllegalStateException(
                            "فعّل المصادقة الثنائية أولًا.");
                }

                challengeAndVerify(user, current.factorId, cleanCode(code));
                cb.success(null);

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    @Override
    public void disable(String code, Callback<Void> cb) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                Status current = readStatus(user.accessToken);

                if (!current.enabled) {
                    cb.success(null);
                    return;
                }

                challengeAndVerify(user, current.factorId, cleanCode(code));

                // الجلسة الجديدة تحمل إثبات الرمز، وهو شرط حذف العامل.
                UserSession fresh = required();

                api.request(
                        "DELETE",
                        "/auth/v1/factors/" + current.factorId,
                        fresh.accessToken,
                        null
                );

                cb.success(null);

            } catch (Exception error) {
                cb.error(friendly(error));
            }
        });
    }

    // ───────────── مساعدات ─────────────

    private Status readStatus(String accessToken) throws Exception {
        JSONObject user = api.request(
                "GET",
                "/auth/v1/user",
                accessToken,
                null
        );

        JSONArray factors = user.optJSONArray("factors");

        if (factors != null) {
            for (int i = 0; i < factors.length(); i++) {
                JSONObject factor = factors.optJSONObject(i);

                if (factor != null
                        && "totp".equals(factor.optString("factor_type"))
                        && "verified".equals(factor.optString("status"))) {
                    return new Status(true, factor.optString("id", ""));
                }
            }
        }

        return new Status(false, "");
    }

    /** يحذف محاولات التفعيل غير المكتملة حتى لا تتراكم. */
    private void removeUnverified(String accessToken) {
        try {
            JSONObject user = api.request(
                    "GET",
                    "/auth/v1/user",
                    accessToken,
                    null
            );

            JSONArray factors = user.optJSONArray("factors");

            if (factors == null) {
                return;
            }

            for (int i = 0; i < factors.length(); i++) {
                JSONObject factor = factors.optJSONObject(i);

                if (factor != null
                        && !"verified".equals(factor.optString("status"))) {
                    String id = factor.optString("id", "");

                    if (!id.isEmpty()) {
                        api.request(
                                "DELETE",
                                "/auth/v1/factors/" + id,
                                accessToken,
                                null
                        );
                    }
                }
            }
        } catch (Exception ignored) {
            // المحاولة القديمة لا تمنع بدء تفعيل جديد.
        }
    }

    private void challengeAndVerify(
            UserSession user,
            String factorId,
            String code
    ) throws Exception {

        JSONObject challenge = api.request(
                "POST",
                "/auth/v1/factors/" + factorId + "/challenge",
                user.accessToken,
                new JSONObject()
        );

        String challengeId = challenge.optString("id", "");

        if (challengeId.isEmpty()) {
            throw new IllegalStateException(GENERIC);
        }

        JSONObject response = api.request(
                "POST",
                "/auth/v1/factors/" + factorId + "/verify",
                user.accessToken,
                new JSONObject()
                        .put("challenge_id", challengeId)
                        .put("code", code)
        );

        String access = response.optString("access_token", "");

        if (access.isEmpty()) {
            throw new IllegalStateException(GENERIC);
        }

        String refresh = response.optString("refresh_token", "");

        if (refresh.isEmpty()) {
            refresh = user.refreshToken;
        }

        sessions.save(new UserSession(
                access,
                refresh,
                user.userId,
                user.email
        ));
    }

    private static String cleanCode(String value) {
        String code = value == null ? "" : value.trim();

        if (!code.matches("^[0-9]{6}$")) {
            throw new IllegalArgumentException(
                    "أدخل الرمز المكوّن من 6 أرقام.");
        }

        return code;
    }

    /** رسائل عربية بسيطة بلا تفاصيل تقنية. */
    private static Exception friendly(Exception error) {
        String message = error == null ? null : error.getMessage();

        if (message == null || message.trim().isEmpty()) {
            return new Exception(GENERIC);
        }

        if (message.startsWith("HTTP 400")
                || message.startsWith("HTTP 422")
                || message.contains("Invalid TOTP")) {
            return new Exception(BAD_CODE);
        }

        if (message.startsWith("HTTP")) {
            return new Exception(GENERIC);
        }

        if (message.matches(".*[\\u0600-\\u06FF].*")) {
            return error;
        }

        return new Exception(GENERIC);
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId.isEmpty()
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولًا.");
        }

        return user;
    }
        }
