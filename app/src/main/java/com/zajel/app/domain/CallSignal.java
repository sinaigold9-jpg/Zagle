package com.zajel.app.domain;

/** رسالة إشارة WebRTC قصيرة (offer أو answer أو candidate). */
public final class CallSignal {

    public static final String OFFER = "offer";
    public static final String ANSWER = "answer";
    public static final String CANDIDATE = "candidate";

    // رقم تسلسلي من الخادم، يُستخدم للسؤال عمّا بعده فقط.
    public final long id;
    public final String senderId;
    public final String type;

    // JSON نصي يحمله الـ SDP أو الـ ICE candidate.
    public final String payload;

    public CallSignal(
            long id,
            String senderId,
            String type,
            String payload
    ) {
        this.id = id;
        this.senderId = senderId == null ? "" : senderId.trim();
        this.type = type == null ? "" : type.trim();
        this.payload = payload == null ? "" : payload;
    }

    public static boolean isValidType(String value) {
        return OFFER.equals(value)
                || ANSWER.equals(value)
                || CANDIDATE.equals(value);
    }
}
