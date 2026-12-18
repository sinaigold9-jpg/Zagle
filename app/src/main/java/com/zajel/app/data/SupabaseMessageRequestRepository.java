package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.MessageRequest;
import com.zajel.app.domain.UserSession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Compatibility layer for the retired message-request system.
 *
 * Direct conversations are opened through ChatRepository.
 * This class remains temporarily so existing callers still compile.
 */
public final class SupabaseMessageRequestRepository {

    public interface Callback<T> {
        void success(T result);
        void error(Exception error);
    }

    private final SecureSessionStore sessions;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseMessageRequestRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        if (sessions == null) {
            throw new IllegalArgumentException(
                    "Session store must not be null"
            );
        }

        this.sessions = sessions;
    }

    /**
     * Legacy inbox: no pending requests in open direct messaging.
     */
    public void list(Callback<List<MessageRequest>> callback) {
        executor.execute(() -> {
            try {
                required();
                callback.success(new ArrayList<>());
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Legacy request badge: always zero.
     */
    public void count(Callback<Integer> callback) {
        executor.execute(() -> {
            try {
                required();
                callback.success(0);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Request acceptance is retired. Open the conversation directly
     * through ChatRepository.openDirectConversation instead.
     */
    public void accept(
            String requestId,
            Callback<Conversation> callback
    ) {
        executor.execute(() -> {
            try {
                required();
                callback.error(new IllegalStateException(
                        "طلبات الرسائل متوقفة. افتح محادثة مباشرة من البحث."
                ));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Request rejection is retired.
     */
    public void decline(
            String requestId,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                required();
                callback.error(new IllegalStateException(
                        "نظام طلبات الرسائل متوقف."
                ));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Preserved for existing callers that translate server errors.
     */
    public static String describeError(Exception error) {
        String text = error == null || error.getMessage() == null
                ? ""
                : error.getMessage();

        if (text.contains("This conversation is not allowed")
                || text.contains("user_blocks")) {
            return "لا يمكن مراسلة هذا المستخدم.";
        }

        if (text.contains("Authentication")
                || text.contains("JWT")
                || text.contains("401")) {
            return "انتهت جلسة تسجيل الدخول. سجّل الدخول مجددًا.";
        }

        if (text.contains("message_request_limit_reached")) {
            return "خطأ قديم متعلق بحد الرسائل؛ حدّث إعدادات الخادم.";
        }

        if (text.contains("user_disallows_message_requests")) {
            return "خطأ قديم متعلق بطلبات الرسائل؛ حدّث إعدادات الخادم.";
        }

        return "تعذر تنفيذ العملية. تحقق من الاتصال ثم حاول مجددًا.";
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId == null
                || user.userId.trim().isEmpty()
                || user.accessToken == null
                || user.accessToken.trim().isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }

        return user;
    }
}
