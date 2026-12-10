package com.zajel.app.data;

import android.content.Context;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Exports the signed-in user's conversations and messages from Supabase.
 *
 * Attachments are exported as metadata only. The binary media itself
 * must be downloaded separately before a complete media backup is possible.
 */
public final class SupabaseBackupExporter {

    private static final int PAGE_SIZE = 500;
    private static final int MAX_RECORDS = 50000;

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    public SupabaseBackupExporter(Context context) {
        Context appContext = context.getApplicationContext();
        api = new SupabaseClient(appContext);
        sessions = new SecureSessionStore(appContext);
    }

    /**
     * Returns a JSON document containing the current user's conversations
     * and their messages, fetched through the app's authenticated Supabase API.
     */
    public JSONObject exportCurrentUser() throws Exception {
        UserSession session = sessions.read();

        if (session == null
                || session.accessToken == null
                || session.accessToken.trim().isEmpty()
                || session.userId == null
                || session.userId.trim().isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول إلى زاجل قبل إنشاء النسخة الاحتياطية."
            );
        }

        JSONArray conversations = new JSONArray();
        JSONArray messages = new JSONArray();

        String userId = encode(session.userId);

        int offset = 0;

        while (true) {
            String path =
                    "/rest/v1/conversation_members"
                            + "?user_id=eq." + userId
                            + "&select=conversation_id,"
                            + "conversations(id,title,is_direct)"
                            + "&order=created_at.asc"
                            + "&limit=" + PAGE_SIZE
                            + "&offset=" + offset;

            JSONArray page = rows(
                    api.request("GET", path, session.accessToken, null)
            );

            for (int i = 0; i < page.length(); i++) {
                JSONObject membership = page.optJSONObject(i);

                if (membership == null) {
                    continue;
                }

                JSONObject conversation =
                        membership.optJSONObject("conversations");

                if (conversation == null) {
                    continue;
                }

                conversations.put(new JSONObject(conversation.toString()));

                String conversationId =
                        conversation.optString("id", "");

                if (conversationId.isEmpty()) {
                    continue;
                }

                exportConversationMessages(
                        session,
                        conversationId,
                        messages
                );

                if (messages.length() > MAX_RECORDS) {
                    throw new IllegalStateException(
                            "تجاوز عدد الرسائل الحد الآمن للتصدير."
                    );
                }
            }

            if (page.length() < PAGE_SIZE) {
                break;
            }

            offset += page.length();

            if (offset > MAX_RECORDS) {
                throw new IllegalStateException(
                        "تجاوز عدد المحادثات الحد الآمن للتصدير."
                );
            }
        }

        return new JSONObject()
                .put("format", "zajel-supabase-backup-v1")
                .put("created_at", System.currentTimeMillis())
                .put("user_id", session.userId)
                .put("conversations_count", conversations.length())
                .put("messages_count", messages.length())
                .put("conversations", conversations)
                .put("messages", messages)
                .put(
                        "attachments_note",
                        "Attachment metadata only; media binary content is not included."
                );
    }

    private void exportConversationMessages(
            UserSession session,
            String conversationId,
            JSONArray output
    ) throws Exception {

        int offset = 0;
        String encodedConversationId = encode(conversationId);

        while (true) {
            String path =
                    "/rest/v1/messages"
                            + "?conversation_id=eq."
                            + encodedConversationId
                            + "&select=id,conversation_id,sender_id,body,"
                            + "created_at,status,message_type,"
                            + "attachments(id,message_id,name,mime_type,"
                            + "storage_path,size_bytes)"
                            + "&order=created_at.asc"
                            + "&limit=" + PAGE_SIZE
                            + "&offset=" + offset;

            JSONArray page = rows(
                    api.request(
                            "GET",
                            path,
                            session.accessToken,
                            null
                    )
            );

            for (int i = 0; i < page.length(); i++) {
                JSONObject message = page.optJSONObject(i);

                if (message != null) {
                    output.put(new JSONObject(message.toString()));
                }

                if (output.length() > MAX_RECORDS) {
                    throw new IllegalStateException(
                            "تجاوز عدد الرسائل الحد الآمن للتصدير."
                    );
                }
            }

            if (page.length() < PAGE_SIZE) {
                break;
            }

            offset += page.length();

            if (offset > MAX_RECORDS) {
                throw new IllegalStateException(
                        "تجاوز عدد الرسائل الحد الآدني للتصدير."
                );
            }
        }
    }

    private static JSONArray rows(JSONObject response) {
        JSONArray rows = response.optJSONArray("rows");
        return rows == null ? new JSONArray() : rows;
    }

    private static String encode(String value) throws Exception {
        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8.name()
        );
    }
            }
          
