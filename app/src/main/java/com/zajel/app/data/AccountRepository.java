package com.zajel.app.data;

/**
 * Primary sign-in identifiers (email / phone) of the current account.
 *
 * These live in Supabase Auth, not in the profiles table:
 *   - GET  /auth/v1/user            reads email, phone and pending changes
 *   - PUT  /auth/v1/user            requests a change; Supabase sends a code
 *   - POST /auth/v1/verify          confirms it (type email_change / phone_change)
 *
 * Backup email / phone are stored through ProfileRepository.updateIdentity.
 */
public interface AccountRepository {

    /** Loads the current email and phone, including pending changes. */
    void load(Callback<AccountInfo> cb);

    /** Asks Supabase to send a confirmation code for a new email. */
    void requestEmailChange(String newEmail, Callback<Void> cb);

    /** Asks Supabase to send an SMS code for a new phone number. */
    void requestPhoneChange(String newPhone, Callback<Void> cb);

    /** Confirms the new email with the code that was sent. */
    void verifyEmailChange(
            String newEmail,
            String code,
            Callback<AccountInfo> cb
    );

    /** Confirms the new phone number with the SMS code. */
    void verifyPhoneChange(
            String newPhone,
            String code,
            Callback<AccountInfo> cb
    );

    final class AccountInfo {
        /** Confirmed email, or "" if the account has none. */
        public final String email;

        /** Confirmed phone (international format), or "" if none. */
        public final String phone;

        /** Email waiting for confirmation, or "". */
        public final String pendingEmail;

        /** Phone waiting for confirmation, or "". */
        public final String pendingPhone;

        public AccountInfo(
                String email,
                String phone,
                String pendingEmail,
                String pendingPhone
        ) {
            this.email = nz(email);
            this.phone = nz(phone);
            this.pendingEmail = nz(pendingEmail);
            this.pendingPhone = nz(pendingPhone);
        }

        private static String nz(String value) {
            return value == null ? "" : value.trim();
        }
    }

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
