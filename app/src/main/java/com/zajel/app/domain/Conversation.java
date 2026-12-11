package com.zajel.app.domain;

public final class Conversation {

    public final String id;
    public final String title;
    public final boolean direct;

    // آخر رسالة فعلية ووقت إرسالها، عند توفرهما.
    public final String lastMessage;
    public final String lastMessageAt;
    public final String lastMessageType;

    // للحفاظ على توافق الملفات الحالية.
    public Conversation(
            String id,
            String title,
            boolean direct
    ) {
        this(id, title, direct, null, null, null);
    }

    public Conversation(
            String id,
            String title,
            boolean direct,
            String lastMessage,
            String lastMessageAt,
            String lastMessageType
    ) {
        this.id = id;
        this.title = title;
        this.direct = direct;
        this.lastMessage = lastMessage;
        this.lastMessageAt = lastMessageAt;
        this.lastMessageType = lastMessageType;
    }
}
