package com.zajel.app.data;

import com.zajel.app.domain.CallInfo;
import com.zajel.app.domain.CallSignal;

import java.util.List;

/** عمليات المكالمات: حالة المكالمة وتبادل إشارات WebRTC. */
public interface CallRepository {

    /** يبدأ مكالمة في محادثة مباشرة. type: voice أو video. */
    void start(
            String conversationId,
            String type,
            Callback<CallInfo> cb
    );

    /** الطرف الآخر يرد على مكالمة ترن. */
    void answer(String callId, Callback<CallInfo> cb);

    /**
     * إنهاء أو إلغاء أو رفض، حسب الحالة ودور المستخدم.
     * reason مثل: hangup أو timeout.
     */
    void end(String callId, String reason, Callback<CallInfo> cb);

    /** الحالة الحالية لمكالمة. */
    void get(String callId, Callback<CallInfo> cb);

    /** أحدث مكالمة واردة ترن الآن، أو null إن لم توجد. */
    void incoming(Callback<CallInfo> cb);

    /** يرسل offer أو answer أو candidate ويعيد رقم الإشارة. */
    void sendSignal(
            String callId,
            String type,
            String payload,
            Callback<Long> cb
    );

    /** إشارات الطرف الآخر التي رقمها أكبر من afterId. */
    void signalsAfter(
            String callId,
            long afterId,
            Callback<List<CallSignal>> cb
    );

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
