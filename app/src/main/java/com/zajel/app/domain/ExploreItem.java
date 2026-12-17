package com.zajel.app.domain;

public final class ExploreItem {

    public final String id;
    public final String type;
    public final String title;
    public final String description;
    public final String ownerId;

    // Relationship state for user search results.
    public final String relationshipStatus;

    // معرّف صورة المستخدم في نتائج البحث، أو "".
    public final String avatarUrl;

    // Preserve compatibility with existing five-argument calls.
    public ExploreItem(
            String id,
            String type,
            String title,
            String description,
            String ownerId
    ) {
        this(id, type, title, description, ownerId, "none", "");
    }

    // Preserve compatibility with existing six-argument calls.
    public ExploreItem(
            String id,
            String type,
            String title,
            String description,
            String ownerId,
            String relationshipStatus
    ) {
        this(id, type, title, description, ownerId,
                relationshipStatus, "");
    }

    public ExploreItem(
            String id,
            String type,
            String title,
            String description,
            String ownerId,
            String relationshipStatus,
            String avatarUrl
    ) {
        this.id = safe(id);
        this.type = safe(type);
        this.title = safe(title);
        this.description = safe(description);
        this.ownerId = safe(ownerId);

        String status = safe(relationshipStatus);

        this.relationshipStatus = status.isEmpty()
                ? "none"
                : status;

        this.avatarUrl = safe(avatarUrl).trim();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
