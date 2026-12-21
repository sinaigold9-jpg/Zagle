package com.zajel.app.data;

import android.net.Uri;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Attachment;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.MessageStatus;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** يعرض اسم وصورة الطرف الآخر بدل العنوان المخزن للمحادثة المباشرة. */
public final class PeerChatRepository implements ChatRepository {

    private final ChatRepository base;
    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    public PeerChatRepository(ChatRepository base, SupabaseClient api,
                              SecureSessionStore sessions) {
        this.base = base;
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void conversations(Callback<List<Conversation>> cb) {
        base.conversations(new Callback<List<Conversation>>() {
            @Override
            public void success(List<Conversation> rows) {
                cb.success(withPeers(rows));
            }

            @Override
            public void error(Exception error) {
                cb.error(error);
            }
        });
    }

    private List<Conversation> withPeers(List<Conversation> rows) {
        try {
            UserSession user = sessions.read();
            JSONArray peers = api.request("POST",
                    "/rest/v1/rpc/list_direct_peers",
                    user.accessToken, new JSONObject()).optJSONArray("rows");

            Map<String, JSONObject> byId = new HashMap<>();

            for (int i = 0; peers != null && i < peers.length(); i++) {
                JSONObject peer = peers.getJSONObject(i);
                byId.put(peer.getString("conversation_id"), peer);
            }

            List<Conversation> result = new ArrayList<>();

            for (Conversation c : rows) {
                JSONObject peer = byId.get(c.id);

                result.add(peer == null ? c : new Conversation(
                        c.id, peer.optString("peer_name", c.title), c.direct,
                        c.lastMessage, c.lastMessageAt, c.lastMessageType,
                        peer.optString("peer_id"),
                        peer.optString("peer_avatar")));
            }

            return result;
        } catch (Exception error) {
            return rows;
        }
    }

    @Override
    public void ensureSelfConversation(Callback<Conversation> cb) {
        base.ensureSelfConversation(cb);
    }

    @Override
    public void openDirectConversation(String userId, Callback<Conversation> cb) {
        base.openDirectConversation(userId, cb);
    }

    @Override
    public void messages(String id, Callback<List<Message>> cb) {
        base.messages(id, cb);
    }

    @Override
    public void sendText(String id, String body, Callback<Message> cb) {
        base.sendText(id, body, cb);
    }

    @Override
    public void sendAttachment(String id, Uri source, String name,
                               String mime, Callback<Message> cb) {
        base.sendAttachment(id, source, name, mime, cb);
    }

    @Override
    public void downloadAttachment(Attachment attachment, Callback<File> cb) {
        base.downloadAttachment(attachment, cb);
    }

    @Override
    public void updateStatus(String id, MessageStatus status,
                             Callback<Boolean> cb) {
        base.updateStatus(id, status, cb);
    }

    @Override
    public void markConversationRead(String id, Callback<Boolean> cb) {
        base.markConversationRead(id, cb);
    }
}
