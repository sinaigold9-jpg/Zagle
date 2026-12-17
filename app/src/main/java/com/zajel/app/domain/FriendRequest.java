package com.zajel.app.domain;

public final class FriendRequest {

    public final String id;
    public final String senderId;
    public final String senderName;
    public final String createdAt;

    // معرّف صورة المرسل أو "".
    public final String avatarUrl;

    public FriendRequest(
            String id,
            String senderId,
            String senderName,
            String createdAt
    ) {
        this(id, senderId, senderName, createdAt, "");
    }

    public FriendRequest(
            String id,
            String senderId,
            String senderName,
            String createdAt,
            String avatarUrl
    ) {
        this.id = id == null ? "" : id;
        this.senderId = senderId == null ? "" : senderId;

        this.senderName =
                senderName == null || senderName.trim().isEmpty()
                        ? "مستخدم زاجل"
                        : senderName.trim();

        this.createdAt = createdAt == null ? "" : createdAt;
        this.avatarUrl = avatarUrl == null ? "" : avatarUrl.trim();
    }
}
