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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

public final class SupabaseChatRepository implements ChatRepository {

    private static final int MAX_FILE_NAME_LENGTH = 80;

    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final LocalMediaCache cache;
    private final MediaStorageRepository mediaStorage;
    private final Context appContext;
    private final LocalChatCache chatCache;

    private final ExecutorService downloads =
            Executors.newFixedThreadPool(3);

    // Prevents two downloads from writing the same file together.
    private final ConcurrentHashMap<String, Object> downloadLocks =
            new ConcurrentHashMap<>();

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

                        String peerId = "";
                        String peerName = "";
                        String peerAvatar = "";

                        if (c.optBoolean("is_direct", false)) {
                            JSONObject members = api.request(
                                    "GET",
                                    "/rest/v1/conversation_members"
                                            + "?conversation_id=eq."
                                            + c.optString("id")
                                            + "&select=user_id",
                                    u.accessToken,
                                    null
                            );

                            JSONArray memberRows =
                                    members.optJSONArray("rows");

                            if (memberRows != null) {
                                for (int m = 0;
                                     m < memberRows.length();
                                     m++) {
                                    JSONObject memberRow =
        memberRows.optJSONObject(m);
if (memberRow == null) {
    continue;
}

String memberId =
        memberRow.optString("user_id");
                                    if (!memberId.isEmpty()
                                            && !memberId.equals(u.userId)) {
                                        peerId = memberId;
                                        break;
                                    }
                                }
                            }

                            if (!peerId.isEmpty()) {
                                JSONObject profileResponse = api.request(
                                        "GET",
                                        "/rest/v1/profiles"
                                                + "?id=eq."
                                                + peerId
                                                + "&select=id,display_name,"
                                                + "avatar_url&limit=1",
                                        u.accessToken,
                                        null
                                );
                                JSONArray profileRows =
                                        profileResponse.optJSONArray("rows");
                                if (profileRows != null
                                        && profileRows.length() > 0) {
                                    JSONObject profile =
                                            profileRows.optJSONObject(0);
                                    if (profile != null) {
                                        peerName =
                                                profile.optString(
                                                        "display_name", "");
                                        peerAvatar =
                                                profile.optString(
                                                        "avatar_url", "");
                                    }
                                }
                            }

                            if (!peerName.isEmpty()) {
                                c.put("title", peerName);
                            }
                        }

                        out.add(new Conversation(
                                c.optString("id"),
                                c.optString("title"),
                                c.optBoolean("is_direct"),
                                lastMessage,
                                lastMessageAt,
                                lastMessageType,
                                peerId,
                                peerAvatar
                        ));
                    }
                }

                chatCache.saveConversations(u.userId, out);
                cb.success(out);

            } catch (Exception e) {
                try {
                    UserSession u = required();
                    List<Conversation> cached =
                            chatCache.loadConversations(u.userId);
                    if (cached != null) {
                        cb.success(cached);
                        return;
                    }
                } catch (Exception ignored) {
                }
                cb.error(e);
            }
        });
    }

    @Override
    public List<Conversation> cachedConversations() {
        try {
            UserSession user = required();
            return chatCache.loadConversations(user.userId);
        } catch (Exception error) {
            return null;
        }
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
                                + "&select=conversation_id,"
                                + "conversations(id,title,is_direct)"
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
     * Opens an existing direct conversation or creates one through
     * the secure Supabase RPC open_direct_conversation.
     *
     * A friend opens a normal chat. For a user who is not a friend,
     * the server creates a message request: the conversation opens
     * for the sender, and the receiver sees it in the message
     * requests page until it is accepted. The server also checks
     * blocks and the receiver's privacy setting, and the errors it
     * returns can be described with
     * SupabaseMessageRequestRepository.describeError.
     * Offline, the conversation cached on this device is returned.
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
                            "معرّف المستخدم غير صالح."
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
                            .put("p_user_id", friendId);

                    JSONObject response = api.request(
                            "POST",
                            "/rest/v1/rpc/open_direct_conversation",
                            u.accessToken,
                            payload
                    );

                    JSONObject result = first(response);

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

                    // Newest 100 first, then reversed for display.
                    JSONObject r = api.request(
                            "GET",
                            "/rest/v1/messages?conversation_id=eq."
                                    + id
                                    + "&select=id,conversation_id,sender_id,body,"
                                    + "created_at,status,message_type,"
                                    + "attachments(id,message_id,name,mime_type,"
                                    + "storage_path,size_bytes)"
                                    + "&order=created_at.desc&limit=100",
                            u.accessToken,
                            null
                    );

                    JSONArray rows = r.optJSONArray("rows");
                    List<Message> out = new ArrayList<>();

                    if (rows != null) {
                        for (int i = rows.length() - 1; i >= 0; i--) {
                            JSONObject x = rows.optJSONObject(i);

                            if (x != null) {
                                out.add(message(x));
                            }
                        }
                    }

                    chatCache.saveMessages(u.userId, id, out);
                    cb.success(out);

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
    public void react(
            String messageId,
            String emoji,
            boolean active,
            Callback<Boolean> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                if (active) {
                    JSONObject body = new JSONObject()
                            .put("message_id", messageId)
                            .put("user_id", user.userId)
                            .put("emoji", emoji);
                    api.request(
                            "POST",
                            "/rest/v1/message_reactions"
                                    + "?on_conflict=message_id,user_id,emoji",
                            user.accessToken,
                            body
                    );
                } else {
                    api.request(
                            "DELETE",
                            "/rest/v1/message_reactions"
                                    + "?message_id=eq." + messageId
                                    + "&user_id=eq." + user.userId
                                    + "&emoji=" + Uri.encode(emoji),
                            user.accessToken,
                            null
                    );
                }
                cb.success(true);
            } catch (Exception error) {
                cb.error(error);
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

                String fileName = safeFileName(name);
                temp = cache.copy(source, fileName);

                String path = u.userId
                        + "/"
                        + UUID.randomUUID()
                        + "_"
                        + fileName;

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

                Message sent = insertMessage(
                        u,
                        id,
                        "",
                        mime,
                        stored.path,
                        name,
                        stored.sizeBytes
                );

                keepLocalCopy(temp, sent.attachment);
                cb.success(sent);

            } catch (Exception e) {
                cb.error(e);
            } finally {
                cache.delete(temp);
            }
        });
    }

    @Override
    public void downloadAttachment(
            Attachment attachment,
            Callback<File> cb
    ) {
        downloads.execute(() -> {
            try {
                if (attachment == null
                        || attachment.storagePath == null
                        || attachment.storagePath.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "invalid_attachment"
                    );
                }

                File target = attachmentFile(attachment);

                Object lock = downloadLocks.computeIfAbsent(
                        target.getAbsolutePath(),
                        key -> new Object()
                );

                synchronized (lock) {
                    if (!isComplete(target, attachment.sizeBytes)) {
                        mediaStorage.download(
                                required().accessToken,
                                attachment.storagePath,
                                target
                        );
                    }
                }

                cb.success(target);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    private File attachmentFile(Attachment attachment) {
        String key = attachment.id == null || attachment.id.isEmpty()
                ? attachment.storagePath
                : attachment.id;

        File folder = new File(
                new File(appContext.getCacheDir(), "attachments"),
                key.replaceAll("[^A-Za-z0-9-]", "_")
        );

        return new File(folder, safeFileName(attachment.name));
    }

    private boolean isComplete(File file, long expectedSize) {
        return file.isFile()
                && file.length() > 0
                && (expectedSize <= 0 || file.length() == expectedSize);
    }

    /** Keeps the sender's copy so it opens without downloading. */
    private void keepLocalCopy(File source, Attachment attachment) {
        if (source == null || attachment == null) {
            return;
        }

        File target = attachmentFile(attachment);
        File folder = target.getParentFile();

        if (folder != null && (folder.isDirectory() || folder.mkdirs())) {
            // A failed rename only means the file is downloaded later.
            source.renameTo(target);
        }
    }

    private String safeFileName(String name) {
        String safe = name == null
                ? ""
                : name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F\\x7F]", "_")
                        .trim();

        // Keep the end of long names so the extension survives.
        if (safe.length() > MAX_FILE_NAME_LENGTH) {
            safe = safe.substring(safe.length() - MAX_FILE_NAME_LENGTH);
        }

        return safe.isEmpty() || safe.equals(".") || safe.equals("..")
                ? "attachment"
                : safe;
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
                    .put("mime_type", type)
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

    /** Records the read position through mark_conversation_read. */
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

    /** True only for network failures, when cached data is safe to show. */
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
