package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.CallInfo;
import com.zajel.app.domain.CallSignal;
import com.zajel.app.domain.UserSession;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

/** يطبّق المكالمات فوق دوال Supabase في supabase/calls.sql. */
public final class SupabaseCallRepository implements CallRepository {

    private static final int RING_WINDOW_SECONDS = 60;
    private static final int SIGNAL_PAGE_SIZE = 100;

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    // خيوط مستقلة حتى لا يزاحم استعلام الإشارات المتكرر بقية الشبكة.
    private final ExecutorService executor =
            Executors.newFixedThreadPool(2);

    public SupabaseCallRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        if (api == null || sessions == null) {
            throw new IllegalArgumentException(
                    "Call repository dependencies must not be null"
            );
        }

        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void start(
            String conversationId,
            String type,
            Callback<CallInfo> cb
    ) {
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("p_conversation_id", clean(conversationId))
                        .put("p_call_type", clean(type));

                cb.success(requireCall(rpc("start_call", payload)));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void answer(String callId, Callback<CallInfo> cb) {
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("p_call_id", clean(callId));

                cb.success(requireCall(rpc("answer_call", payload)));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void end(
            String callId,
            String reason,
            Callback<CallInfo> cb
    ) {
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("p_call_id", clean(callId))
                        .put("p_reason", reason == null || reason.isEmpty()
                                ? "hangup"
                                : reason);

                cb.success(requireCall(rpc("end_call", payload)));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void get(String callId, Callback<CallInfo> cb) {
        executor.execute(() -> {
            try {
                UserSession u = required();

                JSONObject result = api.request(
                        "GET",
                        "/rest/v1/calls?id=eq." + clean(callId)
                                + "&select=*&limit=1",
                        u.accessToken,
                        null
                );

                cb.success(requireCall(result));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void incoming(Callback<CallInfo> cb) {
        executor.execute(() -> {
            try {
                UserSession u = required();

                String since = Instant.now()
                        .minusSeconds(RING_WINDOW_SECONDS)
                        .toString();

                // RLS يحصر النتائج في محادثات المستخدم.
                JSONObject result = api.request(
                        "GET",
                        "/rest/v1/calls?status=eq.ringing"
                                + "&caller_id=neq." + u.userId
                                + "&created_at=gt." + since
                                + "&order=created_at.desc&limit=1"
                                + "&select=*",
                        u.accessToken,
                        null
                );

                cb.success(parseCall(result));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void sendSignal(
            String callId,
            String type,
            String payload,
            Callback<Long> cb
    ) {
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("p_call_id", clean(callId))
                        .put("p_signal_type", clean(type))
                        .put("p_payload", payload == null ? "" : payload);

                JSONObject result = rpc("send_call_signal", body);

                cb.success(result.optLong("value", 0L));
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    @Override
    public void signalsAfter(
            String callId,
            long afterId,
            Callback<List<CallSignal>> cb
    ) {
        executor.execute(() -> {
            try {
                UserSession u = required();

                // إشارات الطرف الآخر فقط.
                JSONObject result = api.request(
                        "GET",
                        "/rest/v1/call_signals?call_id=eq." + clean(callId)
                                + "&id=gt." + Math.max(0L, afterId)
                                + "&sender_id=neq." + u.userId
                                + "&order=id.asc&limit=" + SIGNAL_PAGE_SIZE
                                + "&select=id,sender_id,signal_type,payload",
                        u.accessToken,
                        null
                );

                List<CallSignal> signals = new ArrayList<>();
                JSONArray rows = result.optJSONArray("rows");

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row == null) {
                            continue;
                        }

                        String type = row.optString("signal_type");

                        if (!CallSignal.isValidType(type)) {
                            continue;
                        }

                        signals.add(new CallSignal(
                                row.optLong("id"),
                                row.optString("sender_id"),
                                type,
                                row.optString("payload")
                        ));
                    }
                }

                cb.success(signals);
            } catch (Exception e) {
                cb.error(friendly(e));
            }
        });
    }

    private JSONObject rpc(String name, JSONObject payload)
            throws Exception {

        return api.request(
                "POST",
                "/rest/v1/rpc/" + name,
                required().accessToken,
                payload
        );
    }

    private static CallInfo requireCall(JSONObject json) {
        CallInfo call = parseCall(json);

        if (call == null) {
            throw new IllegalStateException("Call not found");
        }

        return call;
    }

    /** يقبل كائنًا مباشرًا أو مصفوفة rows، ويعيد null إن لم توجد مكالمة. */
    private static CallInfo parseCall(JSONObject json) {
        if (json == null) {
            return null;
        }

        JSONObject row = json;
        JSONArray rows = json.optJSONArray("rows");

        if (rows != null) {
            if (rows.length() == 0) {
                return null;
            }

            row = rows.optJSONObject(0);
        }

        if (row == null || row.optString("id").isEmpty()) {
            return null;
        }

        return new CallInfo(
                row.optString("id"),
                row.optString("conversation_id"),
                row.optString("caller_id"),
                row.optString("callee_id"),
                row.optString("call_type"),
                row.optString("status"),
                row.optString("end_reason"),
                row.optString("created_at"),
                row.optString("answered_at"),
                row.optString("ended_at")
        );
    }

    /** يحوّل أخطاء الخادم المعروفة إلى رسائل عربية مفهومة. */
    private static Exception friendly(Exception error) {
        String message = error.getMessage() == null
                ? ""
                : error.getMessage();

        if (message.contains("Group calls are not supported")) {
            return new IllegalStateException(
                    "المكالمات الجماعية غير متاحة بعد.", error);
        }

        if (message.contains("already in progress")) {
            return new IllegalStateException(
                    "هناك مكالمة جارية بالفعل في هذه المحادثة.", error);
        }

        if (message.contains("no longer available")
                || message.contains("Call has ended")) {
            return new IllegalStateException(
                    "انتهت هذه المكالمة.", error);
        }

        return error;
    }

    private UserSession required() {
        UserSession u = sessions.read();

        if (u == null) {
            throw new IllegalStateException("Not signed in");
        }

        return u;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
      }
