package com.zajel.app.data;

import com.zajel.app.core.AppExecutors;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.*;

import java.util.ArrayList;
import java.util.List;
import java.io.File;

import org.json.JSONArray;
import org.json.JSONObject;

public final class SupabaseChannelRepository implements ChannelRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final MediaStorageRepository mediaStorage;

    public SupabaseChannelRepository(
            SupabaseClient api,
            SecureSessionStore sessions) {
        this(api, sessions, new B2MediaStorageRepository(api));
    }

    public SupabaseChannelRepository(
            SupabaseClient api,
            SecureSessionStore sessions,
            MediaStorageRepository mediaStorage) {
        this.api = api;
        this.sessions = sessions;
        this.mediaStorage = mediaStorage;
    }

    public void publicChannels(Callback<List<Channel>> callback) {
        get(
                "/rest/v1/channels?is_private=eq.false"
                        + "&select=id,title,description,owner_id,"
                        + "is_private,invite_token,avatar_url"
                        + "&order=created_at.desc",
                callback
        );
    }

    public void myChannels(Callback<List<Channel>> callback) {
        UserSession user = required();

        get(
                "/rest/v1/channel_members?user_id=eq."
                        + user.userId
                        + "&select=role,channels(id,title,description,"
                        + "owner_id,is_private,invite_token,avatar_url)",
                callback
        );
    }

    private void get(
            String path,
            Callback<List<Channel>> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                JSONArray rows = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                ).optJSONArray("rows");

                List<Channel> channels = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        JSONObject channel = row == null
                                ? null
                                : (row.optJSONObject("channels") != null
                                    ? row.optJSONObject("channels")
                                    : row);

                        if (channel != null) {
                            if (row != null && row.has("role")
                                    && !channel.has("role")) {
                                channel.put("role", row.optString("role"));
                            }
                            if (user.userId.equals(
                                    channel.optString("owner_id"))
                                    && !channel.has("role")) {
                                channel.put("role", "owner");
                            }
                            channels.add(channel(channel));
                        }
                    }
                }

                callback.success(channels);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void create(
            String title,
            String description,
            boolean isPrivate,
            Callback<Channel> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                if (title == null || title.trim().length() < 2
                        || title.trim().length() > 80) {
                    throw new IllegalArgumentException("invalid_channel_name");
                }
                if (description != null && description.length() > 500) {
                    throw new IllegalArgumentException("invalid_channel_description");
                }

                JSONObject body = new JSONObject();
                body.put("p_title", title.trim());
                body.put("p_description",
                        description == null ? "" : description.trim());
                body.put("p_is_private", isPrivate);

                JSONObject result = first(
                        api.request(
                                "POST",
                                "/rest/v1/rpc/create_channel",
                                user.accessToken,
                                body
                        )
                );

                if (result == null) {
                    throw new IllegalStateException(
                            "Channel creation failed");
                }

                callback.success(channel(result));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void follow(String id, Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();
                JSONObject body = new JSONObject();
                body.put("p_channel_id", id);
                api.request("POST", "/rest/v1/rpc/follow_channel",
                        user.accessToken, body);
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void unfollow(String id, Callback<Void> callback) {
    AppExecutors.network().execute(() -> {
        try {
            JSONObject body = new JSONObject();
            body.put("p_channel_id", id);
            api.request(
                    "POST",
                    "/rest/v1/rpc/unfollow_channel",
                    required().accessToken,
                    body
            );
            callback.success(null);
        } catch (Exception error) {
            callback.error(error);
        }
    });
    }

    @Override
    public void setMuted(
            String id,
            boolean muted,
            Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("p_entity_type", "channel")
                        .put("p_entity_id", id)
                        .put("p_muted", muted);
                api.request(
                        "POST",
                        "/rest/v1/rpc/set_conversation_mute",
                        required().accessToken,
                        body
                );
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void setPinned(
            String postId,
            boolean pinned,
            Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("p_post_id", postId);
                body.put("p_pinned", pinned);
                api.request("POST", "/rest/v1/rpc/set_channel_pinned",
                        required().accessToken, body);
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void react(
            String postId,
            String emoji,
            boolean active,
            Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();
                if (active) {
                    JSONObject body = new JSONObject();
                    body.put("post_id", postId);
                    body.put("channel_id",
                            postChannelId(postId, user.accessToken));
                    body.put("user_id", user.userId);
                    body.put("emoji", emoji);
                    api.request("POST",
                            "/rest/v1/channel_post_reactions"
                                    + "?on_conflict=post_id,user_id,emoji",
                            user.accessToken, body);
                } else {
                    api.request("DELETE",
                            "/rest/v1/channel_post_reactions?post_id=eq." + postId
                                    + "&user_id=eq." + user.userId
                                    + "&emoji=" + android.net.Uri.encode(emoji),
                            user.accessToken, null);
                }
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void publishPoll(
            String id,
            String question,
            List<String> options,
            boolean allowChange,
            Callback<ChannelPost> callback) {
        AppExecutors.network().execute(() -> {
            try {
                if (question == null || question.trim().isEmpty()
                        || question.trim().length() > 500
                        || options == null || options.size() < 2
                        || options.size() > 10) {
                    throw new IllegalArgumentException("invalid_poll");
                }

                UserSession user = required();
                JSONObject body = new JSONObject();
                body.put("channel_id", id);
                body.put("author_id", user.userId);
                body.put("body", "");
                body.put("post_type", "poll");

                JSONObject pollPost = first(api.request(
                        "POST",
                        "/rest/v1/channel_posts",
                        user.accessToken,
                        body
                ));
                if (pollPost == null) {
                    throw new IllegalStateException("Poll post failed");
                }

                JSONObject poll = new JSONObject();
                poll.put("post_id", pollPost.optString("id"));
                poll.put("channel_id", id);
                poll.put("question", question.trim());
                poll.put("allow_change", allowChange);

                JSONObject pollRow = first(api.request(
                        "POST",
                        "/rest/v1/channel_polls",
                        user.accessToken,
                        poll
                ));
                if (pollRow == null) {
                    throw new IllegalStateException("Poll failed");
                }

                for (int i = 0; i < options.size(); i++) {
                    String optionText = options.get(i) == null
                            ? "" : options.get(i).trim();
                    if (optionText.isEmpty() || optionText.length() > 200) {
                        throw new IllegalArgumentException("invalid_poll");
                    }
                    JSONObject option = new JSONObject();
                    option.put("poll_id", pollRow.optString("id"));
                    option.put("text", optionText);
                    option.put("position", i);
                    api.request(
                            "POST",
                            "/rest/v1/channel_poll_options",
                            user.accessToken,
                            option
                    );
                }

                callback.success(post(pollPost));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
        public void vote(
            String pollId,
            String optionId,
            Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();
                JSONObject body = new JSONObject();
                body.put("poll_id", pollId);
                body.put("option_id", optionId);
                body.put("user_id", user.userId);
                api.request(
                        "POST",
                        "/rest/v1/channel_poll_votes"
                                + "?on_conflict=poll_id,user_id",
                        user.accessToken,
                        body
                );
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void posts(
            String id,
            Callback<List<ChannelPost>> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                JSONArray rows = api.request(
                        "GET",
                        "/rest/v1/channel_posts?channel_id=eq."
                                + id
                                + "&select=id,channel_id,author_id,"
                                + "body,post_type,pinned_at,created_at"
                                + "&order=pinned_at.desc,created_at.desc",
                        user.accessToken,
                        null
                ).optJSONArray("rows");

                List<ChannelPost> posts = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row != null) {
                            posts.add(post(row));
                        }
                    }
                }

                callback.success(posts);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    @Override
    public void channelIdForPost(
            String postId,
            Callback<String> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (postId == null || postId.trim().isEmpty()) {
                    throw new IllegalArgumentException("invalid_post_id");
                }

                UserSession user = required();
                String channelId = postChannelId(
                        postId.trim(),
                        user.accessToken);

                if (channelId == null || channelId.trim().isEmpty()) {
                    throw new IllegalStateException("Channel not found");
                }

                callback.success(channelId);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    
    public void publishAttachment(
            String id,
            File file,
            String mimeType,
            Callback<ChannelPost> callback) {
        AppExecutors.network().execute(() -> {
            try {
                if (file == null || !file.isFile()
                        || file.length() <= 0
                        || file.length() > 25L * 1024L * 1024L) {
                    throw new IllegalArgumentException("invalid_media_file");
                }

                UserSession user = required();
                MediaStorageRepository.StoredMedia stored =
                        mediaStorage.uploadChannel(
                                user.accessToken,
                                file,
                                file.getName(),
                                mimeType
                        );

                JSONObject postBody = new JSONObject();
                postBody.put("channel_id", id);
                postBody.put("author_id", user.userId);
                postBody.put("body", "");
                postBody.put("post_type",
                        mimeType != null && mimeType.startsWith("image/")
                                ? "media"
                                : mimeType != null && mimeType.startsWith("video/")
                                    ? "media"
                                    : "file");

                JSONObject post = first(api.request(
                        "POST",
                        "/rest/v1/channel_posts",
                        user.accessToken,
                        postBody
                ));
                if (post == null) {
                    throw new IllegalStateException("Post failed");
                }

                JSONObject attachment = new JSONObject();
                attachment.put("post_id", post.optString("id"));
                attachment.put("channel_id", id);
                attachment.put("media_id", stored.path);
                attachment.put("name", file.getName());
                attachment.put("mime_type", mimeType);
                attachment.put("size_bytes", stored.sizeBytes);

                api.request(
                        "POST",
                        "/rest/v1/channel_post_attachments",
                        user.accessToken,
                        attachment
                );

                callback.success(post(post));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    
    @Override
    public void updateAvatar(
            String channelId,
            File file,
            String mimeType,
            Callback<String> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()) {
                    throw new IllegalArgumentException("invalid_channel_id");
                }

                if (file == null || !file.isFile()
                        || file.length() <= 0
                        || file.length() > 5L * 1024L * 1024L
                        || mimeType == null
                        || !mimeType.startsWith("image/")) {
                    throw new IllegalArgumentException("invalid_channel_avatar");
                }

                UserSession user = required();

                MediaStorageRepository.StoredMedia stored =
                        mediaStorage.uploadChannelAvatar(
                                user.accessToken,
                                file,
                                "channel-avatar-" + System.currentTimeMillis()
                                        + "-" + file.getName(),
                                mimeType
                        );

                if (stored == null || stored.path == null
                        || stored.path.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "Channel avatar upload failed");
                }

                String channelFilter =
                        "/rest/v1/channels?id=eq."
                                + android.net.Uri.encode(channelId.trim())
                                + "&owner_id=eq."
                                + android.net.Uri.encode(user.userId);

                JSONObject body = new JSONObject();
                body.put("avatar_url", stored.path);

                api.request(
                        "PATCH",
                        channelFilter,
                        user.accessToken,
                        body
                );

                JSONObject verification = api.request(
                        "GET",
                        channelFilter + "&select=id,avatar_url",
                        user.accessToken,
                        null
                );

                JSONArray rows = verification.optJSONArray("rows");

                if (rows == null || rows.length() == 0) {
                    throw new SecurityException(
                            "Channel not found or you are not its owner");
                }

                JSONObject updatedChannel = rows.optJSONObject(0);

                if (updatedChannel == null
                        || !stored.path.equals(
                                updatedChannel.optString("avatar_url"))) {
                    throw new IllegalStateException(
                            "Channel avatar update could not be verified");
                }

                callback.success(stored.path);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    
    public void publish(
            String id,
            String body,
            Callback<ChannelPost> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                JSONObject requestBody = new JSONObject();
                requestBody.put("channel_id", id);
                requestBody.put("author_id", user.userId);
                requestBody.put("body", body);

                JSONObject result = first(
                        api.request(
                                "POST",
                                "/rest/v1/channel_posts",
                                user.accessToken,
                                requestBody
                        )
                );

                if (result == null) {
                    throw new IllegalStateException("Post failed");
                }

                callback.success(post(result));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void createInvite(
            String id,
            Callback<String> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();
                JSONObject body = new JSONObject();
                body.put("p_channel_id", id);

                JSONObject result = api.request(
                        "POST",
                        "/rest/v1/rpc/create_channel_invite",
                        user.accessToken,
                        body
                );

                String token = result.optString("value");
                if (token.isEmpty()) {
                    JSONArray rows = result.optJSONArray("rows");
                    if (rows != null && rows.length() > 0) {
                        token = rows.optJSONObject(0).optString("value");
                    }
                }

                if (token.isEmpty()) {
                    throw new IllegalStateException("Invite failed");
                }

                callback.success(token);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    public void joinByInvite(
            String token,
            Callback<Channel> callback) {

        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                JSONObject body = new JSONObject();
                body.put("p_token", token.trim());

                JSONObject result = first(
                        api.request(
                                "POST",
                                "/rest/v1/rpc/redeem_channel_invite",
                                user.accessToken,
                                body
                        )
                );

                if (result == null) {
                    throw new IllegalStateException("Invite invalid");
                }

                callback.success(channel(result));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
    
    @Override
    public void updateTitle(
            String channelId,
            String title,
            Callback<Void> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()
                        || title == null
                        || title.trim().length() < 2
                        || title.trim().length() > 80) {
                    throw new IllegalArgumentException(
                            "invalid_channel_title");
                }

                JSONObject body = new JSONObject();
                body.put("p_channel_id", channelId.trim());
                body.put("p_title", title.trim());

                writeRpc(
                        "/rest/v1/rpc/update_channel_title",
                        body,
                        callback);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void updatePrivacy(
            String channelId,
            boolean isPrivate,
            Callback<Void> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_channel_id");
                }

                JSONObject body = new JSONObject();
                body.put("p_channel_id", channelId.trim());
                body.put("p_is_private", isPrivate);

                writeRpc(
                        "/rest/v1/rpc/set_channel_privacy",
                        body,
                        callback);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void listMembers(
            String channelId,
            Callback<List<ChannelMember>> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_channel_id");
                }

                UserSession user = required();

                JSONObject response = api.request(
                        "GET",
                        "/rest/v1/channel_members?channel_id=eq."
                                + android.net.Uri.encode(channelId.trim())
                                + "&select=user_id,role"
                                + "&order=created_at.asc",
                        user.accessToken,
                        null);

                JSONArray rows = response.optJSONArray("rows");
                List<ChannelMember> members = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row == null) {
                            continue;
                        }

                        String userId = row.optString("user_id", "");
                        String role = row.optString("role", "");

                        if (!userId.isEmpty()) {
                            members.add(
                                    new ChannelMember(userId, role));
                        }
                    }
                }

                callback.success(members);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void removeMember(
            String channelId,
            String userId,
            Callback<Void> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()
                        || userId == null || userId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_channel_member");
                }

                JSONObject body = new JSONObject();
                body.put("p_channel_id", channelId.trim());
                body.put("p_user_id", userId.trim());

                writeRpc(
                        "/rest/v1/rpc/remove_channel_member",
                        body,
                        callback);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void joinByShareLink(
            String channelId,
            Callback<Channel> callback) {

        AppExecutors.network().execute(() -> {
            try {
                if (channelId == null || channelId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_channel_id");
                }

                UserSession user = required();

                JSONObject body = new JSONObject();
                body.put("p_channel_id", channelId.trim());

                JSONObject result = first(
                        api.request(
                                "POST",
                                "/rest/v1/rpc/join_channel_by_share_link",
                                user.accessToken,
                                body));

                if (result == null || result.optString("id").isEmpty()) {
                    throw new IllegalStateException(
                            "Could not join channel using share link");
                }

                callback.success(channel(result));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
        private void write(
            String path,
            JSONObject body,
            Callback<Void> callback) {
        AppExecutors.network().execute(() -> {
            try {
                api.request(
                        "POST",
                        path,
                        required().accessToken,
                        body
                );
                callback.success(null);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private void writeRpc(
            String path,
            JSONObject body,
            Callback<Void> callback) {
        write(path, body, callback);
    }

    private String postChannelId(
            String postId,
            String bearer) throws Exception {
        JSONObject response = api.request(
                "GET",
                "/rest/v1/channel_posts?id=eq." + postId
                        + "&select=channel_id",
                bearer,
                null
        );

        JSONArray rows = response.optJSONArray("rows");
        if (rows == null || rows.length() == 0
                || rows.optJSONObject(0) == null) {
            throw new IllegalStateException("Post not found");
        }

        return rows.optJSONObject(0).optString("channel_id");
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null) {
            throw new IllegalStateException("Not signed in");
        }

        return user;
    }

    private JSONObject first(JSONObject response) {
        JSONArray rows = response.optJSONArray("rows");
        if (rows != null && rows.length() > 0) {
            return rows.optJSONObject(0);
        }

        if (response != null
                && response.length() > 0
                && !response.has("value")) {
            return response;
        }

        return null;
    }

    private Channel channel(JSONObject json) {
        return new Channel(
                json.optString("id"),
                json.optString("title"),
                json.optString("description"),
                json.optString("owner_id"),
                json.optBoolean("is_private"),
                json.optString("invite_token"),
                json.optString("avatar_url"),
                json.optString("role")
        );
    }

    private ChannelPost post(JSONObject json) {
        return new ChannelPost(
                json.optString("id"),
                json.optString("channel_id"),
                json.optString("author_id"),
                json.optString("body"),
                json.optString("created_at"),
                json.optString("post_type", "text"),
                !json.isNull("pinned_at")
                        && !json.optString("pinned_at").isEmpty(),
                json.optString("pinned_at")
        );
    }
}
