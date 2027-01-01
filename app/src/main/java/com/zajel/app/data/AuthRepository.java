package com.zajel.app.data;

import com.zajel.app.domain.UserSession;

public interface AuthRepository {

    UserSession current();

    void signIn(
            String email,
            String password,
            Callback<UserSession> callback
    );

    void signUp(
            String email,
            String password,
            Callback<UserSession> callback
    );

    void signInIdentifier(
            String identifier,
            String password,
            Callback<UserSession> callback
    );

    void signUpIdentifier(
            String firstName,
            String lastName,
            String identifier,
            String password,
            Callback<UserSession> callback
    );

    // إرسال رمز التسجيل إلى البريد فقط، دون اشتراط بقية البيانات.
    void requestSignUpOtp(
            String email,
            Callback<Void> callback
    );

    void resendSignUpOtp(
            String email,
            Callback<Void> callback
    );

    // الإبقاء على الدالة القديمة للتوافق مع أي استخدام سابق.
    void verifySignUpOtp(
            String identifier,
            String token,
            Callback<UserSession> callback
    );

    // التحقق وإنشاء الحساب باستخدام البيانات التي أدخلها المستخدم.
    void verifySignUpOtp(
            String identifier,
            String token,
            String firstName,
            String lastName,
            String password,
            Callback<UserSession> callback
    );

    void signOut();

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
