package com.zajel.app.domain;

public final class ExploreItem {

    public final String id;
    public final String type;
    public final String title;
    public final String description;
    public final String ownerId;

    // Relationship state for user search results.
    public final String relationshipStatus;

    // Preserve compatibility with existing five-argument calls.
    public ExploreItem(
            String id,
            String type,
            String title,
            String description,
            String ownerId
    ) {
        this(
                id,
                type,
                title,
                description,
                ownerId,
                "none"
        );
    }

    // Used when the search repository knows the relationship state.
    public ExploreItem(
            String id,
            String type,
            String title,
            String description,
            String ownerId,
            String relationshipStatus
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
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
