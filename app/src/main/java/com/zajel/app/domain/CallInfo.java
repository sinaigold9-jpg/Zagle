package com.zajel.app.domain;

/** حالة مكالمة واحدة كما يعيدها خادم Zagle. */
public final class CallInfo {

    public static final String TYPE_VOICE = "voice";
    public static final String TYPE_VIDEO = "video";

    public static final String STATUS_RINGING = "ringing";
    public static final String STATUS_ACTIVE = "active";
    public static final String STATUS_ENDED = "ended";
    public static final String STATUS_REJECTED = "rejected";
    public static final String STATUS_MISSED = "missed";
    public static final String STATUS_CANCELLED = "cancelled";

    public final String id;
    public final String conversationId;
    public final String callerId;

    // يبقى فارغًا أثناء الرنين، ويُكتب عند ردّ الطرف الآخر.
    public final String calleeId;

    public final String type;
    public final String status;
    public final String endReason;
    public final String createdAt;
    public final String answeredAt;
    public final String endedAt;

    public CallInfo(
            String id,
            String conversationId,
            String callerId,
            String calleeId,
            String type,
            String status,
            String endReason,
            String createdAt,
            String answeredAt,
            String endedAt
    ) {
        this.id = nz(id);
        this.conversationId = nz(conversationId);
        this.callerId = nz(callerId);
        this.calleeId = nz(calleeId);
        this.type = TYPE_VIDEO.equals(type) ? TYPE_VIDEO : TYPE_VOICE;
        this.status = nz(status);
        this.endReason = nz(endReason);
        this.createdAt = nz(createdAt);
        this.answeredAt = nz(answeredAt);
        this.endedAt = nz(endedAt);
    }

    public boolean isVideo() {
        return TYPE_VIDEO.equals(type);
    }

    public boolean isRinging() {
        return STATUS_RINGING.equals(status);
    }

    public boolean isActive() {
        return STATUS_ACTIVE.equals(status);
    }

    /** True بعد أي نهاية: إنهاء أو رفض أو فوات أو إلغاء. */
    public boolean isFinished() {
        return STATUS_ENDED.equals(status)
                || STATUS_REJECTED.equals(status)
                || STATUS_MISSED.equals(status)
                || STATUS_CANCELLED.equals(status);
    }

    public boolean isCaller(String userId) {
        return !callerId.isEmpty() && callerId.equals(userId);
    }

    private static String nz(String value) {
        return value == null || "null".equalsIgnoreCase(value.trim())
                ? ""
                : value.trim();
    }
                            }
