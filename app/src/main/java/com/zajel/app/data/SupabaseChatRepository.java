package com.zajel.app.data;

import android.content.Context;
import android.net.Uri;

import com.zajel.app.core.NetworkStatus;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Attachment;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.MessageStatus;
import com.zajel.app.domain.UserSession;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

public final class SupabaseChatRepository implements ChatRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final LocalMediaCache cache;
    private final MediaStorageRepository mediaStorage;
    private final Context appContext;
    private final LocalChatCache chatCache;

    public SupabaseChatRepository(
            Context context,
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this(
                context,
                api,
                sessions,
                new B2MediaStorageRepository(api)
        );
    }

    public SupabaseChatRepository(
            Context context,
            SupabaseClient api,
            SecureSessionStore sessions,
            MediaStorageRepository mediaStorage
    ) {
        if (context == null || api == null
                || sessions == null || mediaStorage == null) {
            throw new IllegalArgumentException(
                    "Chat repository dependencies must not be null"
            );
        }

        this.api = api;
        this.sessions = sessions;
        this.appContext = context.getApplicationContext();
        this.cache = new LocalMediaCache(this.appContext);
        this.chatCache = new LocalChatCache(this.appContext);
        this.mediaStorage = mediaStorage;
    }

    @Override
    public void conversations(Callback<List<Conversation>> cb) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession u = required();

                // The messages embed is nested inside conversations,
                // so its order/limit parameters must use the full path.
                JSONObject r = api.request(
                        "GET",
                        "/rest/v1/conversation_members?user_id=eq."
                                + u.userId
                                + "&select=conversation_id,"
                                + "conversations("
                                + "id,title,is_direct,"
                                + "messages(body,created_at,message_type)"
                                + ")"
                                + "&conversations.messages.order=created_at.desc"
                                + "&conversations.messages.limit=1"
                                + "&order=created_at.desc",
                        u.accessToken,
                        null
                );

                JSONArray rows = r.optJSONArray("rows");
                List<Conversation> out = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject member = rows.optJSONObject(i);

                        JSONObject c = member == null
                                ? null
                                : member.optJSONObject("conversations");

                        if (c == null) {
                            continue;
                        }

                        String lastMessage = null;
                        String lastMessageAt = null;
                        String lastMessageType = null;

                        JSONArray messages = c.optJSONArray("messages");

                        if (messages != null && messages.length() > 0) {
                            JSONObject latest = messages.optJSONObject(0);

                            if (latest != null) {
                                lastMessage = latest.optString("body", "");
                                lastMessageAt =
                                        latest.optString("created_at", null);
                                lastMessageType =
                                        latest.optString("message_type", "text");
                            }
                        }

                        out.add(new Conversation(
                                c.optString("id"),
                                c.optString("title"),
                                c.optBoolean("is_direct"),
                                lastMessage,
                                lastMessageAt,
                                lastMessageType
                        ));
                    }
                }

                cb.success(out);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void ensureSelfConversation(Callback<Conversation> cb) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession u = required();
                final String selfTitle = "دردشتي مع نفسي";

                JSONObject existing = api.request(
                        "GET",
                        "/rest/v1/conversation_members?user_id=eq."
                                + u.userId
                                + "&select=conversation_id,conversations(id,title,is_direct)"
                                + "&order=created_at.desc",
                        u.accessToken,
                        null
                );

                JSONArray rows = existing.optJSONArray("rows");

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject member = rows.optJSONObject(i);
                        JSONObject c = member == null
                                ? null
                                : member.optJSONObject("conversations");

                        if (c != null
                                && selfTitle.equals(c.optString("title"))
                                && c.optBoolean("is_direct", false)) {
                            cb.success(new Conversation(
                                    c.optString("id"),
                                    selfTitle,
                                    true
                            ));
                            return;
                        }
                    }
                }

                String conversationId = UUID.randomUUID().toString();

                JSONObject conversationPayload = new JSONObject()
                        .put("id", conversationId)
                        .put("title", selfTitle)
                        .put("is_direct", true);

                api.request(
                        "POST",
                        "/rest/v1/conversations",
                        u.accessToken,
                        conversationPayload
                );

                JSONObject memberPayload = new JSONObject()
                        .put("conversation_id", conversationId)
                        .put("user_id", u.userId)
                        .put("role", "owner");

                api.request(
                        "POST",
                        "/rest/v1/conversation_members",
                        u.accessToken,
                        memberPayload
                );

                cb.success(new Conversation(
                        conversationId,
                        selfTitle,
                        true
                ));

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    /**
     * Opens an existing direct conversation or creates one
     * through the secure Supabase RPC function.
     *
     * The database function must verify friendship and blocks.
     *
     * Offline behavior: when there is no connection, the conversation
     * that was opened before (and cached on this device) is returned,
     * so the chat screen can open and show saved messages.
     */
    @Override
    public void openDirectConversation(
            String friendUserId,
            Callback<Conversation> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession u = required();

                if (friendUserId == null
                        || friendUserId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "معرّف الصديق غير صالح."
                    );
                }

                String friendId = friendUserId.trim();

                if (friendId.equals(u.userId)) {
                    throw new IllegalArgumentException(
                            "لا يمكنك فتح محادثة مباشرة مع حسابك."
                    );
                }

                try {
                    if (!NetworkStatus.isOnline(appContext)) {
                        throw new IOException("offline");
                    }

                    JSONObject payload = new JSONObject()
                            .put("p_friend_id", friendId);

                    JSONObject response = api.request(
                            "POST",
                            "/rest/v1/rpc/open_direct_conversation_with_friend",
                            u.accessToken,
                            payload
                    );

                    JSONArray rows = response.optJSONArray("rows");

                    JSONObject result = rows == null
                            ? null
                            : rows.optJSONObject(0);

                    if (result == null) {
                        throw new IllegalStateException(
                                "لم تُرجع قاعدة البيانات محادثة صالحة."
                        );
                    }

                    String conversationId =
                            result.optString("conversation_id", "");

                    String conversationTitle =
                            result.optString("conversation_title", "");

                    if (conversationId.trim().isEmpty()) {
                        throw new IllegalStateException(
                                "لم يتم استلام معرّف المحادثة من Supabase."
                        );
                    }

                    chatCache.saveDirectConversation(
                            u.userId,
                            friendId,
                            conversationId,
                            conversationTitle
                    );

                    cb.success(new Conversation(
                            conversationId,
                            conversationTitle,
                            true
                    ));
                    return;

                } catch (Exception connectionOrServer) {
                    if (isConnectionProblem(connectionOrServer)) {
                        Conversation cached =
                                chatCache.loadDirectConversation(
                                        u.userId,
                                        friendId
                                );

                        if (cached != null) {
                            cb.success(cached);
                            return;
                        }
                    }

                    throw connectionOrServer;
                }

            } catch (Exception e) {
                cb.error(e);
            }
        });
            }
    
    @Override
    public void messages(
            String id,
            Callback<List<Message>> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession u = required();

                try {
                    if (!NetworkStatus.isOnline(appContext)) {
                        throw new IOException("offline");
                    }

                    JSONObject r = api.request(
                            "GET",
                            "/rest/v1/messages?conversation_id=eq."
                                    + id
                                    + "&select=id,conversation_id,sender_id,body,"
                                    + "created_at,status,"
                                    + "attachments(id,message_id,name,mime_type,"
                                    + "storage_path,size_bytes)"
                                    + "&order=created_at.asc&limit=100",
                            u.accessToken,
                            null
                    );

                    JSONArray rows = r.optJSONArray("rows");
                    List<Message> out = new ArrayList<>();

                    if (rows != null) {
                        for (int i = 0; i < rows.length(); i++) {
                            JSONObject x = rows.optJSONObject(i);

                            if (x != null) {
                                out.add(message(x));
                            }
                        }
                    }

                    chatCache.saveMessages(u.userId, id, out);

                    cb.success(out);
                    return;

                } catch (Exception connectionOrServer) {
                    if (isConnectionProblem(connectionOrServer)) {
                        List<Message> cached =
                                chatCache.loadMessages(u.userId, id);

                        if (cached != null) {
                            cb.success(cached);
                            return;
                        }
                    }

                    throw connectionOrServer;
                }

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void sendText(
            String id,
            String body,
            Callback<Message> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                cb.success(insertMessage(
                        required(),
                        id,
                        body,
                        "text",
                        null,
                        null,
                        0
                ));
            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void sendAttachment(
            String id,
            Uri source,
            String name,
            String mime,
            Callback<Message> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            File temp = null;

            try {
                UserSession u = required();

                if (source == null) {
                    throw new IllegalArgumentException(
                            "missing_attachment_source"
                    );
                }

                if (name == null || name.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_attachment_name"
                    );
                }

                temp = cache.copy(source, name);

                String path = u.userId
                        + "/"
                        + UUID.randomUUID()
                        + "_"
                        + new File(name).getName();

                MediaStorageRepository.StoredMedia stored =
                        mediaStorage.upload(
                                u.accessToken,
                                temp,
                                path,
                                mime
                        );

                if (stored == null
                        || stored.path == null
                        || stored.path.trim().isEmpty()) {
                    throw new IOException(
                            "Media storage returned an invalid path"
                    );
                }

                cb.success(insertMessage(
                        u,
                        id,
                        "",
                        mime,
                        stored.path,
                        name,
                        stored.sizeBytes,
                        mime
                ));

            } catch (Exception e) {
                cb.error(e);
            } finally {
                cache.delete(temp);
            }
        });
    }

    private Message insertMessage(
            UserSession u,
            String id,
            String body,
            String type,
            String path,
            String name,
            long sizeBytes
    ) throws Exception {
        return insertMessage(
                u, id, body, type, path, name, sizeBytes, type
        );
    }

    private Message insertMessage(
            UserSession u,
            String id,
            String body,
            String type,
            String path,
            String name,
            long sizeBytes,
            String mimeType
    ) throws Exception {
        JSONObject payload = new JSONObject()
                .put("conversation_id", id)
                .put("sender_id", u.userId)
                .put("body", body)
                .put("message_type", type)
                .put("status", "SENT");

        JSONObject r = api.request(
                "POST",
                "/rest/v1/messages",
                u.accessToken,
                payload
        );

        JSONObject x = first(r);

        if (x == null) {
            throw new IOException(
                    "Message was not acknowledged"
            );
        }

        if (path != null && name != null) {
            JSONObject attachmentPayload = new JSONObject()
                    .put("message_id", x.optString("id"))
                    .put("name", name)
                    .put("mime_type", mimeType)
                    .put("storage_path", path)
                    .put("size_bytes", sizeBytes);

            JSONObject attachmentResponse = api.request(
                    "POST",
                    "/rest/v1/attachments",
                    u.accessToken,
                    attachmentPayload
            );

            JSONObject attachment = first(attachmentResponse);

            if (attachment != null) {
                x.put(
                        "attachments",
                        new JSONArray().put(attachment)
                );
            }
        }

        return message(x);
    }

    @Override
    public void updateStatus(
            String id,
            MessageStatus status,
            Callback<Boolean> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                api.request(
                        "PATCH",
                        "/rest/v1/messages?id=eq." + id,
                        required().accessToken,
                        new JSONObject().put("status", status.name())
                );

                cb.success(true);
            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    /**
     * Records the authenticated user's read position for a conversation.
     * Requires the mark_conversation_read RPC function in Supabase.
     */
    @Override
    public void markConversationRead(
            String conversationId,
            Callback<Boolean> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession u = required();

                if (conversationId == null
                        || conversationId.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "معرّف المحادثة غير صالح."
                    );
                }

                JSONObject payload = new JSONObject()
                        .put(
                                "p_conversation_id",
                                conversationId.trim()
                        );

                api.request(
                        "POST",
                        "/rest/v1/rpc/mark_conversation_read",
                        u.accessToken,
                        payload
                );

                cb.success(true);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    /**
     * True when the failure is caused by the network (offline, timeout,
     * unreachable server) rather than by a real server/authorization error.
     * Only then is it safe to fall back to data cached on the device.
     */
    private boolean isConnectionProblem(Exception error) {
        return error instanceof IOException
                || !NetworkStatus.isOnline(appContext);
    }

    private Message message(JSONObject x) {
        Attachment a = null;
        JSONArray aa = x.optJSONArray("attachments");

        if (aa != null && aa.length() > 0) {
            JSONObject z = aa.optJSONObject(0);

            if (z != null) {
                a = new Attachment(
                        z.optString("id"),
                        z.optString("message_id"),
                        z.optString("name"),
                        z.optString("mime_type"),
                        z.optString("storage_path"),
                        z.optLong("size_bytes")
                );
            }
        }

        MessageStatus st;

        try {
            st = MessageStatus.valueOf(
                    x.optString("status", "SENT")
            );
        } catch (Exception e) {
            st = MessageStatus.SENT;
        }

        return new Message(
                x.optString("id"),
                x.optString("conversation_id"),
                x.optString("sender_id"),
                x.optString("body"),
                x.optString("created_at"),
                st,
                a
        );
    }

    private JSONObject first(JSONObject r) {
        JSONArray a = r.optJSONArray("rows");
        return a == null ? null : a.optJSONObject(0);
    }

    private UserSession required() {
        UserSession u = sessions.read();

        if (u == null) {
            throw new IllegalStateException(
                    "Not signed in"
            );
        }

        return u;
    }
    }
