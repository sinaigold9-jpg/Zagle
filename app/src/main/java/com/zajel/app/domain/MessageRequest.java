package com.zajel.app.domain;

/** رسالة واردة من شخص ليس ضمن الأصدقاء، بانتظار القبول أو الرفض. */
public final class MessageRequest {

    public final String id;
    public final String conversationId;
    public final String senderId;
    public final String senderName;

    // معرّف صورة المرسل أو "".
    public final String avatarUrl;

    // آخر رسالة من المرسل ونوعها (قد تكون النص فارغًا إذا كانت مرفقًا).
    public final String lastMessage;
    public final String lastMessageType;

    public final int messageCount;
    public final String createdAt;
    public final String lastMessageAt;

    public MessageRequest(
            String id,
            String conversationId,
            String senderId,
            String senderName,
            String avatarUrl,
            String lastMessage,
            String lastMessageType,
            int messageCount,
            String createdAt,
            String lastMessageAt
    ) {
        this.id = nz(id);
        this.conversationId = nz(conversationId);
        this.senderId = nz(senderId);

        String name = nz(senderName).trim();
        this.senderName = name.isEmpty() ? "مستخدم زاجل" : name;

        this.avatarUrl = nz(avatarUrl).trim();
        this.lastMessage = nz(lastMessage);
        this.lastMessageType = nz(lastMessageType);
        this.messageCount = Math.max(0, messageCount);
        this.createdAt = nz(createdAt);
        this.lastMessageAt = nz(lastMessageAt);
    }

    private static String nz(String value) {
        return value == null || "null".equalsIgnoreCase(value)
                ? ""
                : value;
    }
                                }
