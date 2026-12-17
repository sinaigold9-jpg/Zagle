package com.zajel.app.data;

/**
 * المصادقة الثنائية عبر تطبيق المصادقة (Google Authenticator وما شابهه).
 * السر يُحفظ عند Supabase Auth، ولا يمر عبر كود التطبيق.
 */
public interface TwoFactorRepository {

    /** هل المصادقة الثنائية مفعّلة لهذا الحساب؟ */
    void status(Callback<Status> cb);

    /** يبدأ التفعيل ويعيد السر ورابط الباركود. */
    void beginEnroll(Callback<Enrollment> cb);

    /** يكمل التفعيل برمز من التطبيق. */
    void confirmEnroll(String factorId, String code, Callback<Void> cb);

    /** يتحقق من رمز التطبيق قبل عملية حساسة (مثل تغيير الاسم). */
    void verify(String code, Callback<Void> cb);

    /** يوقف المصادقة الثنائية بعد التحقق من الرمز. */
    void disable(String code, Callback<Void> cb);

    final class Status {
        public final boolean enabled;
        public final String factorId;

        public Status(boolean enabled, String factorId) {
            this.enabled = enabled;
            this.factorId = factorId == null ? "" : factorId;
        }
    }

    final class Enrollment {
        public final String factorId;
        public final String secret;
        public final String uri;

        public Enrollment(String factorId, String secret, String uri) {
            this.factorId = factorId == null ? "" : factorId;
            this.secret = secret == null ? "" : secret;
            this.uri = uri == null ? "" : uri;
        }
    }

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
