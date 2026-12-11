package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.FriendRequest;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SupabaseFriendRequestRepository {

    public interface Callback<T> {
        void success(T result);
        void error(Exception error);
    }

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseFriendRequestRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    public void listIncoming(
            Callback<List<FriendRequest>> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                String path =
                        "/rest/v1/friend_requests"
                        + "?receiver_id=eq."
                        + encode(user.userId)
                        + "&status=eq.pending"
                        + "&select=id,sender_id,created_at"
                        + "&order=created_at.desc"
                        + "&limit=100";

                JSONObject response = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

                JSONArray rows = rows(response);

                List<FriendRequest> requests =
                        new ArrayList<>();

                for (int i = 0; i < rows.length(); i++) {
                    JSONObject item = rows.optJSONObject(i);

                    if (item == null) {
                        continue;
                    }

                    String requestId =
                            item.optString("id", "");

                    String senderId =
                            item.optString("sender_id", "");

                    String createdAt =
                            item.optString("created_at", "");

                    String senderName =
                            loadSenderName(
                                    senderId,
                                    user.accessToken
                            );

                    requests.add(
                            new FriendRequest(
                                    requestId,
                                    senderId,
                                    senderName,
                                    createdAt
                            )
                    );
                }

                callback.success(requests);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void accept(
            String requestId,
            Callback<Void> callback
    ) {
        respond(requestId, "accepted", callback);
    }

    public void reject(
            String requestId,
            Callback<Void> callback
    ) {
        respond(requestId, "rejected", callback);
    }

    private void respond(
            String requestId,
            String status,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                if (requestId == null
                        || requestId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "معرّف طلب الصداقة غير صالح."
                    );
                }

                String path =
                        "/rest/v1/friend_requests"
                        + "?id=eq."
                        + encode(requestId.trim())
                        + "&receiver_id=eq."
                        + encode(user.userId)
                        + "&status=eq.pending";

                JSONObject body = new JSONObject();
                body.put("status", status);

                api.request(
                        "PATCH",
                        path,
                        user.accessToken,
                        body
                );

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private String loadSenderName(
            String senderId,
            String accessToken
    ) throws Exception {

        if (senderId == null || senderId.isEmpty()) {
            return "مستخدم زاجل";
        }

        String path =
                "/rest/v1/profiles"
                + "?id=eq."
                + encode(senderId)
                + "&select=display_name,username"
                + "&limit=1";

        JSONObject response = api.request(
                "GET",
                path,
                accessToken,
                null
        );

        JSONArray profiles = rows(response);

        if (profiles.length() == 0) {
            return "مستخدم زاجل";
        }

        JSONObject profile = profiles.optJSONObject(0);

        if (profile == null) {
            return "مستخدم زاجل";
        }

        String displayName =
                profile.optString("display_name", "").trim();

        if (!displayName.isEmpty()
                && !"null".equalsIgnoreCase(displayName)) {
            return displayName;
        }

        String username =
                profile.optString("username", "").trim();

        if (!username.isEmpty()
                && !"null".equalsIgnoreCase(username)) {
            return username;
        }

        return "مستخدم زاجل";
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId == null
                || user.userId.isEmpty()
                || user.accessToken == null
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }

        return user;
    }

    private JSONArray rows(JSONObject response) {
        if (response == null) {
            return new JSONArray();
        }

        JSONArray result = response.optJSONArray("rows");

        if (result != null) {
            return result;
        }

        result = response.optJSONArray("data");

        return result == null
                ? new JSONArray()
                : result;
    }

    private String encode(String value) throws Exception {
        return URLEncoder.encode(
                value == null ? "" : value,
                StandardCharsets.UTF_8.name()
        );
    }
  }
