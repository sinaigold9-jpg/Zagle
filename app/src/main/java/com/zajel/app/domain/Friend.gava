package com.zajel.app.domain;

public final class Friend {

    public final String id;
    public final String displayName;
    public final String username;

    public Friend(
            String id,
            String displayName,
            String username
    ) {
        this.id = id == null ? "" : id;

        this.displayName =
                displayName == null || displayName.trim().isEmpty()
                        ? "مستخدم زاجل"
                        : displayName.trim();

        this.username = username == null ? "" : username.trim();
    }
}
