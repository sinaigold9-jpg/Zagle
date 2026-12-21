package com.zajel.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.zajel.app.domain.Attachment;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Friend;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.MessageStatus;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Local (on-device) cache that lets chat screens open offline.
 *
 * Everything is keyed by the signed-in user id, so accounts never see
 * each other's data on the same phone. Data lives in the app's private
 * storage and is only a read cache; Supabase stays the source of truth.
 */
public final class LocalChatCache {

    private static final String PREFS_NAME = "zajel_chat_cache";
    private static final int MAX_MESSAGES_PER_CONVERSATION = 100;

    private final SharedPreferences prefs;

    public LocalChatCache(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
        );
    }

    // ───────────── conversation list ─────────────

    public synchronized void saveConversations(
            String userId,
            List<Conversation> conversations
    ) {
        if (isBlank(userId) || conversations == null) {
            return;
        }

        try {
            JSONArray array = new JSONArray();

            for (Conversation conversation : conversations) {
                if (conversation == null || isBlank(conversation.id)) {
                    continue;
                }

                array.put(new JSONObject()
                        .put("id", nz(conversation.id))
                        .put("title", nz(conversation.title))
                        .put("direct", conversation.direct)
                        .put("last_message", nz(conversation.lastMessage))
                        .put("last_message_at", nz(conversation.lastMessageAt))
                        .put("last_message_type", nz(conversation.lastMessageType))
                        .put("peer_id", nz(conversation.peerId))
                        .put("peer_avatar_url", nz(conversation.peerAvatarUrl)));
            }

            prefs.edit()
                    .putString(conversationsKey(userId), array.toString())
                    .apply();
        } catch (Exception ignored) {
            // Cache writes must never block chat usage.
        }
    }

    public synchronized List<Conversation> loadConversations(String userId) {
        if (isBlank(userId)) {
            return null;
        }

        String raw = prefs.getString(conversationsKey(userId), null);

        if (raw == null) {
            return null;
        }

        try {
            JSONArray array = new JSONArray(raw);
            List<Conversation> result = new ArrayList<>();

            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }

                result.add(new Conversation(
                        item.optString("id"),
                        item.optString("title"),
                        item.optBoolean("direct", false),
                        item.optString("last_message", null),
                        item.optString("last_message_at", null),
                        item.optString("last_message_type", null),
                        item.optString("peer_id", ""),
                        item.optString("peer_avatar_url", "")
                ));
            }

            return result;
        } catch (Exception error) {
            return null;
        }
    }

    // ───────────── direct conversation per friend ─────────────

    public synchronized void saveDirectConversation(
            String userId,
            String friendId,
            String conversationId,
            String title
    ) {
        if (isBlank(userId) || isBlank(friendId)
                || isBlank(conversationId)) {
            return;
        }

        try {
            JSONObject value = new JSONObject()
                    .put("id", conversationId)
                    .put("title", title == null ? "" : title);

            prefs.edit()
                    .putString(dmKey(userId, friendId), value.toString())
                    .apply();
        } catch (Exception ignored) {
            // The cache is optional; never break the app because of it.
        }
    }

    /** Returns the cached direct conversation, or null if none. */
    public synchronized Conversation loadDirectConversation(
            String userId,
            String friendId
    ) {
        if (isBlank(userId) || isBlank(friendId)) {
            return null;
        }

        String raw = prefs.getString(dmKey(userId, friendId), null);

        if (raw == null) {
            return null;
        }

        try {
            JSONObject value = new JSONObject(raw);
            String id = value.optString("id", "");

            if (id.isEmpty()) {
                return null;
            }

            return new Conversation(
                    id,
                    value.optString("title", ""),
                    true
            );
        } catch (Exception error) {
            return null;
        }
    }

    // ───────────── messages ─────────────

    public synchronized void saveMessages(
            String userId,
            String conversationId,
            List<Message> messages
    ) {
        if (isBlank(userId) || isBlank(conversationId)
                || messages == null) {
            return;
        }

        try {
            JSONArray array = new JSONArray();

            int start = Math.max(
                    0,
                    messages.size() - MAX_MESSAGES_PER_CONVERSATION
            );

            for (int i = start; i < messages.size(); i++) {
                Message message = messages.get(i);

                if (message == null) {
                    continue;
                }

                JSONObject item = new JSONObject()
                        .put("id", nz(message.id))
                        .put("conversation_id", nz(message.conversationId))
                        .put("sender_id", nz(message.senderId))
                        .put("body", nz(message.body))
                        .put("created_at", nz(message.createdAt))
                        .put(
                                "status",
                                message.status == null
                                        ? MessageStatus.SENT.name()
                                        : message.status.name()
                        );

                Attachment attachment = message.attachment;

                if (attachment != null) {
                    item.put("attachment", new JSONObject()
                            .put("id", nz(attachment.id))
                            .put("message_id", nz(attachment.messageId))
                            .put("name", nz(attachment.name))
                            .put("mime_type", nz(attachment.mimeType))
                            .put("storage_path", nz(attachment.storagePath))
                            .put("size_bytes", attachment.sizeBytes));
                }

                array.put(item);
            }

            prefs.edit()
                    .putString(
                            messagesKey(userId, conversationId),
                            array.toString()
                    )
                    .apply();
        } catch (Exception ignored) {
            // The cache is optional; never break the app because of it.
        }
    }

    /** Returns cached messages, or null if this conversation was never cached. */
    public synchronized List<Message> loadMessages(
            String userId,
            String conversationId
    ) {
        if (isBlank(userId) || isBlank(conversationId)) {
            return null;
        }

        String raw = prefs.getString(
                messagesKey(userId, conversationId),
                null
        );

        if (raw == null) {
            return null;
        }

        try {
            JSONArray array = new JSONArray(raw);
            List<Message> result = new ArrayList<>();

            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);

                if (item == null) {
                    continue;
                }

                MessageStatus status;

                try {
                    status = MessageStatus.valueOf(
                            item.optString("status", "SENT")
                    );
                } catch (Exception error) {
                    status = MessageStatus.SENT;
                }

                Attachment attachment = null;
                JSONObject a = item.optJSONObject("attachment");

                if (a != null) {
                    attachment = new Attachment(
                            a.optString("id"),
                            a.optString("message_id"),
                            a.optString("name"),
                            a.optString("mime_type"),
                            a.optString("storage_path"),
                            a.optLong("size_bytes")
                    );
                }

                result.add(new Message(
                        item.optString("id"),
                        item.optString("conversation_id"),
                        item.optString("sender_id"),
                        item.optString("body"),
                        item.optString("created_at"),
                        status,
                        attachment
                ));
            }

            return result;
        } catch (Exception error) {
            return null;
        }
        }
    
    // ───────────── friends list ─────────────

    public synchronized void saveFriends(
            String userId,
            List<Friend> friends
    ) {
        if (isBlank(userId) || friends == null) {
            return;
        }

        try {
            JSONArray array = new JSONArray();

            for (Friend friend : friends) {
                if (friend == null || isBlank(friend.id)) {
                    continue;
                }

                array.put(new JSONObject()
                        .put("id", friend.id)
                        .put("display_name", nz(friend.displayName))
                        .put("username", nz(friend.username))
                        .put("avatar_url", nz(friend.avatarUrl)));
            }

            prefs.edit()
                    .putString(friendsKey(userId), array.toString())
                    .apply();
        } catch (Exception ignored) {
            // The cache is optional; never break the app because of it.
        }
    }

    /** Returns the cached friends, or null if never cached. */
    public synchronized List<Friend> loadFriends(String userId) {
        if (isBlank(userId)) {
            return null;
        }

        String raw = prefs.getString(friendsKey(userId), null);

        if (raw == null) {
            return null;
        }

        try {
            JSONArray array = new JSONArray(raw);
            List<Friend> result = new ArrayList<>();

            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);

                if (item == null) {
                    continue;
                }

                result.add(new Friend(
                        item.optString("id"),
                        item.optString("display_name"),
                        item.optString("username"),
                        item.optString("avatar_url", "")
                ));
            }

            return result;
        } catch (Exception error) {
            return null;
        }
    }

    // ───────────── helpers ─────────────

    private static String dmKey(String userId, String friendId) {
        return "dm:" + userId + ":" + friendId;
    }

    private static String conversationsKey(String userId) {
        return "conversations:" + userId;
    }

    private static String messagesKey(String userId, String conversationId) {
        return "msgs:" + userId + ":" + conversationId;
    }

    private static String friendsKey(String userId) {
        return "friends:" + userId;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
                    }
