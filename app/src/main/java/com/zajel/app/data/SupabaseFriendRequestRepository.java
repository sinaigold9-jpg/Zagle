package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Friend;
import com.zajel.app.domain.FriendRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Compatibility repository.
 *
 * Friend requests and friend lists are disabled.
 * Existing method signatures are retained temporarily so
 * callers can be migrated without breaking compilation.
 */
public final class SupabaseFriendRequestRepository {

    public interface Callback<T> {
        void success(T result);
        void error(Exception error);
    }

    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseFriendRequestRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.sessions = sessions;
    }

    /**
     * Friendship requests are disabled.
     * Direct messaging should be used instead.
     */
    public void sendRequest(
            String targetUserId,
            Callback<String> callback
    ) {
        executor.execute(() -> {
            try {
                required();
                callback.success("none");
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Compatibility method; no request is cancelled because
     * friend requests are no longer part of the application.
     */
    public void cancelOutgoingRequest(
            String targetUserId,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                required();
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * There are no incoming friend requests.
     */
    public void listIncoming(
            Callback<List<FriendRequest>> callback
    ) {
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
     * The friend list is disabled.
     * User discovery and direct conversations replace it.
     */
    public void listFriends(
            Callback<List<Friend>> callback
    ) {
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
     * Compatibility method; there are no requests to accept.
     */
    public void accept(
            String requestId,
            Callback<Void> callback
    ) {
        completeWithoutFriendship(callback);
    }

    /**
     * Compatibility method; there are no requests to reject.
     */
    public void reject(
            String requestId,
            Callback<Void> callback
    ) {
        completeWithoutFriendship(callback);
    }

    private void completeWithoutFriendship(
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                required();
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private void required() {
        if (sessions == null) {
            throw new IllegalStateException(
                    "جلسة المستخدم غير متاحة."
            );
        }

        if (sessions.read() == null) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }

        if (sessions.read().userId == null
                || sessions.read().userId.isEmpty()
                || sessions.read().accessToken == null
                || sessions.read().accessToken.isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }
    }
}
