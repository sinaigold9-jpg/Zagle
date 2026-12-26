package com.zajel.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.zajel.app.core.AppExecutors;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** معلومات المحادثات والملف العام والعضويات. النتائج على خيط الواجهة. */
public final class ChatDirectory {

    public static final class Entry {
        public final boolean group;
        public final String groupId, peerId, peerName, peerAvatar;

        Entry(JSONObject row) {
            group = row.optBoolean("is_group");
            groupId = text(row, "group_id");
            peerId = text(row, "peer_id");
            peerName = text(row, "peer_name");
            peerAvatar = text(row, "peer_avatar");
        }
    }

    public static final class PublicProfile {
        public final String name, username, bio, avatar;

        PublicProfile(JSONObject row) {
            name = text(row, "display_name");
            username = text(row, "username");
            bio = text(row, "bio");
            avatar = text(row, "avatar_url");
        }
    }

    public interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }

    private interface Job<T> {
        T run(UserSession user) throws Exception;
    }

    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final SharedPreferences cache;
    private final SharedPreferences profileCache;
    
    public ChatDirectory(Context context) {
        Context app = context.getApplicationContext();
        api = new SupabaseClient(app);
        sessions = new SecureSessionStore(app);
        cache = app.getSharedPreferences(
                "zajel_chat_directory", Context.MODE_PRIVATE);
    profileCache = app.getSharedPreferences(
        "zajel_public_profiles", Context.MODE_PRIVATE);
    }
     /** آخر نسخة محفوظة على الجهاز، بمفتاح معرّف المحادثة. */
    public Map<String, Entry> cached() {
        try {
            UserSession user = sessions.read();

            if (user != null) {
                return parse(new JSONArray(
                        cache.getString(user.userId, "[]")));
            }
        } catch (Exception ignored) {
            // النسخة المحفوظة اختيارية.
        }

        return new HashMap<>();
    }
public PublicProfile cachedPublicProfile(String userId) {
    try {
        UserSession user = sessions.read();

        if (user == null || userId == null || userId.trim().isEmpty()) {
            return null;
        }

        String key = user.userId + ":" + userId.trim();
        String saved = profileCache.getString(key, null);

        if (saved != null) {
            return new PublicProfile(new JSONObject(saved));
        }
    } catch (Exception ignored) {
        // الكاش اختياري.
    }

    return null;
}
public void clearCachedPublicProfile(String userId) {
    try {
        UserSession user = sessions.read();

        if (user == null || userId == null
                || userId.trim().isEmpty()) {
            return;
        }

        String key = user.userId + ":" + userId.trim();
        profileCache.edit().remove(key).apply();
    } catch (Exception ignored) {
        // الكاش اختياري.
    }
}
    public void load(Callback<Map<String, Entry>> callback) {
        run(user -> {
            JSONArray rows = rpc(user, "my_conversation_directory",
                    new JSONObject()).optJSONArray("rows");

            if (rows == null) {
                rows = new JSONArray();
            }

            cache.edit().putString(user.userId, rows.toString()).apply();
            return parse(rows);
        }, callback);
    }

    public void publicProfile(
            String userId, Callback<PublicProfile> callback) {
        run(user -> {
    JSONArray rows = rpc(user, "get_public_profile",
            new JSONObject().put("p_user_id", userId))
            .optJSONArray("rows");

    JSONObject row = rows == null ? null : rows.optJSONObject(0);

    if (row == null) {
        return null;
    }

    String key = user.userId + ":" + userId.trim();
    profileCache.edit().putString(key, row.toString()).apply();

    return new PublicProfile(row);
}, callback);
    }

    public void leaveGroup(String groupId, Callback<Void> callback) {
        run(user -> {
            rpc(user, "leave_group",
                    new JSONObject().put("p_group_id", groupId));
            return null;
        }, callback);
    }

    /** owner أو admin أو subscriber، أو "" إن لم يكن متابعًا. */
    public void channelRole(String channelId, Callback<String> callback) {
        run(user -> text(rpc(user, "my_channel_role",
                new JSONObject().put("p_channel_id", channelId)), "value"),
                callback);
    }

    public void leaveChannel(String channelId, Callback<Void> callback) {
        run(user -> {
            rpc(user, "leave_channel",
                    new JSONObject().put("p_channel_id", channelId));
            return null;
        }, callback);
    }

    private <T> void run(Job<T> job, Callback<T> callback) {
        AppExecutors.network().execute(() -> {
            try {
                UserSession user = sessions.read();

                if (user == null) {
                    throw new IllegalStateException("Not signed in");
                }

                T value = job.run(user);
                AppExecutors.main(() -> callback.success(value));
            } catch (Exception error) {
                AppExecutors.main(() -> callback.error(error));
            }
        });
    }

    private JSONObject rpc(UserSession user, String name, JSONObject body)
            throws Exception {
        return api.request("POST", "/rest/v1/rpc/" + name,
                user.accessToken, body);
    }

    private static Map<String, Entry> parse(JSONArray rows) {
        Map<String, Entry> result = new HashMap<>();

        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);

            if (row != null) {
                result.put(text(row, "conversation_id"), new Entry(row));
            }
        }

        return result;
    }

    private static String text(JSONObject json, String key) {
        return json.isNull(key) ? "" : json.optString(key, "").trim();
    }
}
