package com.zajel.app.domain;

public final class Friend {

    public final String id;
    public final String displayName;
    public final String username;

    // معرّف صورة الملف الشخصي (media id) أو "" إن لم توجد.
    public final String avatarUrl;

    // للحفاظ على توافق الملفات الحالية.
    public Friend(
            String id,
            String displayName,
            String username
    ) {
        this(id, displayName, username, "");
    }

    public Friend(
            String id,
            String displayName,
            String username,
            String avatarUrl
    ) {
        this.id = id == null ? "" : id;

        this.displayName =
                displayName == null || displayName.trim().isEmpty()
                        ? "مستخدم زاجل"
                        : displayName.trim();

        this.username = username == null ? "" : username.trim();

        this.avatarUrl = avatarUrl == null ? "" : avatarUrl.trim();
    }
}
