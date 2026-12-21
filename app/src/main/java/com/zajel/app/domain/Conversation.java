package com.zajel.app.domain;

public final class Conversation {

    public final String id;
    public final String title;
    public final boolean direct;
    public final String peerId;
    public final String peerAvatarUrl;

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
        this(id, title, direct, null, null, null, "", "");
    }

    public Conversation(
            String id,
            String title,
            boolean direct,
            String lastMessage,
            String lastMessageAt,
            String lastMessageType
    ) {
        this(id, title, direct, lastMessage, lastMessageAt,
                lastMessageType, "", "");
    }

    public Conversation(
            String id,
            String title,
            boolean direct,
            String lastMessage,
            String lastMessageAt,
            String lastMessageType,
            String peerId,
            String peerAvatarUrl
    ) {
        this.id = id;
        this.title = title;
        this.direct = direct;
        this.lastMessage = lastMessage;
        this.lastMessageAt = lastMessageAt;
        this.lastMessageType = lastMessageType;
        this.peerId = peerId == null ? "" : peerId;
        this.peerAvatarUrl =
                peerAvatarUrl == null ? "" : peerAvatarUrl.trim();
    }
}
