package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.MessageRequest;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * الرسائل الواردة من غير الأصدقاء.
 * كل العمليات تمر عبر دوال Supabase (supabase/message_requests.sql)،
 * والتحقق من الصلاحيات يتم في الخادم وليس في الواجهة.
 */
public final class SupabaseMessageRequestRepository {

    public interface Callback<T> {
        void success(T result);

        void error(Exception error);
    }

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseMessageRequestRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    /** الطلبات المعلقة الموجهة للمستخدم الحالي (الأحدث أولًا). */
    public void list(Callback<List<MessageRequest>> callback) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONArray data = rows(api.request(
                        "POST",
                        "/rest/v1/rpc/list_message_requests",
                        user.accessToken,
                        new JSONObject()
                ));

                List<MessageRequest> result = new ArrayList<>();

                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);

                    if (item == null) {
                        continue;
                    }

                    result.add(new MessageRequest(
                            item.optString("request_id", ""),
                            item.optString("conversation_id", ""),
                            item.optString("sender_id", ""),
                            item.optString("sender_name", ""),
                            item.optString("sender_avatar", ""),
                            item.optString("last_message", ""),
                            item.optString("last_message_type", ""),
                            item.optInt("message_count", 0),
                            item.optString("created_at", ""),
                            item.optString("last_message_at", "")
                    ));
                }

                callback.success(result);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /** عدد الطلبات المعلقة (للشارة في القائمة الجانبية). */
    public void count(Callback<Integer> callback) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONArray data = rows(api.request(
                        "POST",
                        "/rest/v1/rpc/count_message_requests",
                        user.accessToken,
                        new JSONObject()
                ));

                JSONObject first = data.optJSONObject(0);

                callback.success(
                        first == null ? 0 : first.optInt("total", 0)
                );

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /** يقبل الطلب ويعيد المحادثة لفتحها. */
    public void accept(
            String requestId,
            Callback<Conversation> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONObject row = respond(user, requestId, true);

                String conversationId =
                        row.optString("conversation_id", "");

                if (conversationId.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "لم تُرجع قاعدة البيانات محادثة صالحة."
                    );
                }

                callback.success(new Conversation(
                        conversationId,
                        row.optString("conversation_title", ""),
                        true
                ));

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /** يرفض الطلب؛ لا يستطيع المرسل إرسال المزيد بعدها. */
    public void decline(
            String requestId,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                respond(user, requestId, false);

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * رسالة عربية مفهومة لأخطاء المراسلة القادمة من الخادم.
     * تُستخدم أيضًا عند فتح محادثة مع غير صديق.
     */
    public static String describeError(Exception error) {
        String text = error == null || error.getMessage() == null
                ? ""
                : error.getMessage();

        if (text.contains("message_request_declined")) {
            return "رفض هذا المستخدم رسالتك السابقة، "
                    + "ولا يمكنك مراسلته حاليًا.";
        }

        if (text.contains("message_request_limit_reached")) {
            return "وصلت إلى الحد الأقصى للرسائل "
                    + "قبل أن يقبل المستخدم طلبك.";
        }

        if (text.contains("user_disallows_message_requests")) {
            return "هذا المستخدم لا يستقبل رسائل "
                    + "من غير أصدقائه.";
        }

        if (text.contains("This conversation is not allowed")) {
            return "لا يمكن مراسلة هذا المستخدم.";
        }

        if (text.contains("Request already handled")) {
            return "تم التعامل مع هذه الرسالة من قبل.";
        }

        if (text.contains("Request not found")) {
            return "لم يعد هذا الطلب موجودًا.";
        }

        return "تعذر تنفيذ العملية. تحقق من الاتصال ثم حاول مجددًا.";
    }

    private JSONObject respond(
            UserSession user,
            String requestId,
            boolean accept
    ) throws Exception {
        if (requestId == null || requestId.trim().isEmpty()) {
            throw new IllegalArgumentException("معرّف الطلب غير صالح.");
        }

        JSONObject payload = new JSONObject()
                .put("p_request_id", requestId.trim())
                .put("p_accept", accept);

        JSONArray data = rows(api.request(
                "POST",
                "/rest/v1/rpc/respond_message_request",
                user.accessToken,
                payload
        ));

        JSONObject row = data.optJSONObject(0);

        if (row == null) {
            throw new IllegalStateException(
                    "لم تُرجع قاعدة البيانات نتيجة صالحة."
            );
        }

        return row;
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
      }
