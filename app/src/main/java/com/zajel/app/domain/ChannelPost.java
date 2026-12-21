package com.zajel.app.domain;

public final class ChannelPost {
    public final String id, channelId, authorId, body, createdAt, postType;
    public final boolean pinned;
    public final String pinnedAt;
    public ChannelPost(String id, String channelId, String authorId, String body, String createdAt) {
        this(id, channelId, authorId, body, createdAt, "text", false, null);
    }
    public ChannelPost(String id, String channelId, String authorId, String body,
                       String createdAt, String postType, boolean pinned, String pinnedAt) {
        this.id = id;
        this.channelId = channelId;
        this.authorId = authorId;
        this.body = body;
        this.createdAt = createdAt;
        this.postType = postType == null ? "text" : postType;
        this.pinned = pinned;
        this.pinnedAt = pinnedAt;
    }
}
