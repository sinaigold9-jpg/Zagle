package com.zajel.app.domain;

public final class FriendRequest {

    public final String id;
    public final String senderId;
    public final String senderName;
    public final String createdAt;

    public FriendRequest(
            String id,
            String senderId,
            String senderName,
            String createdAt
    ) {
        this.id = id == null ? "" : id;
        this.senderId = senderId == null ? "" : senderId;

        this.senderName =
                senderName == null || senderName.trim().isEmpty()
                        ? "مستخدم زاجل"
                        : senderName.trim();

        this.createdAt = createdAt == null ? "" : createdAt;
    }
}
