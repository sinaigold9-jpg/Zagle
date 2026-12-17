package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Friend;
import com.zajel.app.domain.FriendRequest;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /**
     * Sends a friend request to a discoverable profile.
     *
     * Possible results:
     * request_sent
     * request_received
     * friend
     */
    public void sendRequest(
            String targetUserId,
            Callback<String> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                String targetId = validateTarget(targetUserId, user);

                String profilePath =
                        "/rest/v1/profiles"
                        + "?id=eq." + encode(targetId)
                        + "&is_discoverable=eq.true"
                        + "&select=id"
                        + "&limit=1";

                JSONArray profiles = rows(api.request(
                        "GET",
                        profilePath,
                        user.accessToken,
                        null
                ));

                if (profiles.length() == 0) {
                    throw new IllegalStateException(
                            "هذا الحساب غير متاح لإرسال طلب صداقة."
                    );
                }

                String existingPath =
                        "/rest/v1/friend_requests"
                        + "?or=(and(sender_id.eq."
                        + encode(user.userId)
                        + ",receiver_id.eq."
                        + encode(targetId)
                        + "),and(sender_id.eq."
                        + encode(targetId)
                        + ",receiver_id.eq."
                        + encode(user.userId)
                        + "))"
                        + "&status=in.(pending,accepted)"
                        + "&select=sender_id,receiver_id,status"
                        + "&limit=2";

                JSONArray existing = rows(api.request(
                        "GET",
                        existingPath,
                        user.accessToken,
                        null
                ));

                for (int i = 0; i < existing.length(); i++) {
                    JSONObject item = existing.optJSONObject(i);

                    if (item == null) {
                        continue;
                    }

                    String senderId =
                            item.optString("sender_id", "");

                    String status =
                            item.optString("status", "");

                    if ("accepted".equalsIgnoreCase(status)) {
                        callback.success("friend");
                        return;
                    }

                    if ("pending".equalsIgnoreCase(status)) {
                        callback.success(
                                user.userId.equals(senderId)
                                        ? "request_sent"
                                        : "request_received"
                        );
                        return;
                    }
                }

                JSONObject body = new JSONObject();
                body.put("sender_id", user.userId);
                body.put("receiver_id", targetId);
                body.put("status", "pending");

                api.request(
                        "POST",
                        "/rest/v1/friend_requests",
                        user.accessToken,
                        body
                );

                callback.success("request_sent");

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Cancels a pending request sent by the current user.
     * Only the current sender's pending request is targeted.
     */
    public void cancelOutgoingRequest(
            String targetUserId,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                String targetId = validateTarget(targetUserId, user);

                String path =
                        "/rest/v1/friend_requests"
                        + "?sender_id=eq." + encode(user.userId)
                        + "&receiver_id=eq." + encode(targetId)
                        + "&status=eq.pending";

                api.request(
                        "DELETE",
                        path,
                        user.accessToken,
                        null
                );

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Lists incoming pending friend requests, with each
     * sender's name and avatar.
     */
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

                JSONArray data = rows(api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                ));

                List<FriendRequest> requests = new ArrayList<>();

                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);

                    if (item == null) {
                        continue;
                    }

                    String requestId =
                            item.optString("id", "");

                    String senderId =
                            item.optString("sender_id", "");

                    String createdAt =
                            item.optString("created_at", "");

                    String[] sender = loadSender(
                            senderId,
                            user.accessToken
                    );

                    requests.add(new FriendRequest(
                            requestId,
                            senderId,
                            sender[0],
                            createdAt,
                            sender[1]
                    ));
                }

                callback.success(requests);

            } catch (Exception error) {
                callback.error(error);
            }
        });
                    }
    
    /**
     * Lists the current user's accepted friends, including the
     * avatar media id of each friend (empty when none).
     */
    public void listFriends(
            Callback<List<Friend>> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONArray links = rows(api.request(
                        "GET",
                        "/rest/v1/friends"
                                + "?select=friend_id,friends_since"
                                + "&order=friends_since.desc"
                                + "&limit=200",
                        user.accessToken,
                        null
                ));

                Set<String> ids = new LinkedHashSet<>();

                for (int i = 0; i < links.length(); i++) {
                    JSONObject item = links.optJSONObject(i);

                    if (item == null) {
                        continue;
                    }

                    String friendId =
                            item.optString("friend_id", "").trim();

                    if (!friendId.isEmpty()
                            && !friendId.equals(user.userId)) {
                        ids.add(friendId);
                    }
                }

                List<Friend> friends = new ArrayList<>();

                if (ids.isEmpty()) {
                    callback.success(friends);
                    return;
                }

                StringBuilder idList = new StringBuilder();

                for (String id : ids) {
                    if (idList.length() > 0) {
                        idList.append(",");
                    }

                    idList.append(encode(id));
                }

                JSONArray profiles = rows(api.request(
                        "GET",
                        "/rest/v1/profiles"
                                + "?id=in.(" + idList + ")"
                                + "&select=id,username,display_name,"
                                + "first_name,last_name,avatar_url"
                                + "&limit=200",
                        user.accessToken,
                        null
                ));

                Map<String, JSONObject> byId = new HashMap<>();

                for (int i = 0; i < profiles.length(); i++) {
                    JSONObject profile = profiles.optJSONObject(i);

                    if (profile != null) {
                        byId.put(
                                profile.optString("id", ""),
                                profile
                        );
                    }
                }

                for (String id : ids) {
                    JSONObject profile = byId.get(id);

                    if (profile == null) {
                        friends.add(new Friend(id, "", "", ""));
                        continue;
                    }

                    String username =
                            clean(profile.optString("username", ""));

                    String displayName =
                            clean(profile.optString("display_name", ""));

                    String avatar =
                            clean(profile.optString("avatar_url", ""));

                    String fullName = (
                            clean(profile.optString("first_name", ""))
                            + " "
                            + clean(profile.optString("last_name", ""))
                    ).trim();

                    String title = !displayName.isEmpty()
                            ? displayName
                            : !fullName.isEmpty()
                                    ? fullName
                                    : !username.isEmpty()
                                            ? "@" + removeAt(username)
                                            : "";

                    friends.add(new Friend(
                            id,
                            title,
                            removeAt(username),
                            avatar
                    ));
                }

                callback.success(friends);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Accepts an incoming pending request.
     */
    public void accept(
            String requestId,
            Callback<Void> callback
    ) {
        respond(requestId, "accepted", callback);
    }

    /**
     * Rejects an incoming pending request.
     */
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

                if (!"accepted".equals(status)
                        && !"rejected".equals(status)) {
                    throw new IllegalArgumentException(
                            "حالة طلب الصداقة غير صالحة."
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

    /** يرجع {الاسم، معرّف الصورة}. */
    private String[] loadSender(
            String senderId,
            String accessToken
    ) throws Exception {

        String fallback = "مستخدم زاجل";

        if (senderId == null || senderId.isEmpty()) {
            return new String[] { fallback, "" };
        }

        String path =
                "/rest/v1/profiles"
                + "?id=eq." + encode(senderId)
                + "&select=display_name,username,avatar_url"
                + "&limit=1";

        JSONArray profiles = rows(api.request(
                "GET",
                path,
                accessToken,
                null
        ));

        JSONObject profile = profiles.length() == 0
                ? null
                : profiles.optJSONObject(0);

        if (profile == null) {
            return new String[] { fallback, "" };
        }

        String avatar =
                clean(profile.optString("avatar_url", ""));

        String displayName =
                clean(profile.optString("display_name", ""));

        if (!displayName.isEmpty()) {
            return new String[] { displayName, avatar };
        }

        String username =
                clean(profile.optString("username", ""));

        if (!username.isEmpty()) {
            return new String[] { "@" + removeAt(username), avatar };
        }

        return new String[] { fallback, avatar };
    }

    private String validateTarget(
            String targetUserId,
            UserSession user
    ) {
        if (targetUserId == null
                || targetUserId.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "حساب المستخدم غير صالح."
            );
        }

        String targetId = targetUserId.trim();

        if (targetId.equals(user.userId)) {
            throw new IllegalArgumentException(
                    "لا يمكنك إرسال طلب صداقة إلى حسابك."
            );
        }

        return targetId;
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

        if (result == null) {
            result = response.optJSONArray("data");
        }

        return result == null ? new JSONArray() : result;
    }

    private String clean(String value) {
        if (value == null
                || "null".equalsIgnoreCase(value.trim())) {
            return "";
        }

        return value.trim();
    }

    private String removeAt(String username) {
        String value = username == null ? "" : username.trim();

        while (value.startsWith("@")) {
            value = value.substring(1);
        }

        return value;
    }

    private String encode(String value) throws Exception {
        return URLEncoder.encode(
                value == null ? "" : value,
                StandardCharsets.UTF_8.name()
        );
    }
                     }
