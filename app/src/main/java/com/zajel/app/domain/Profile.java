package com.zajel.app.domain;

public final class Profile {

    public final String id;
    public final String username;
    public final String displayName;
    public final String avatarUrl;

    // وقت آخر تغيير (ISO-8601) أو "" إن لم يتغير من قبل.
    public final String displayNameChangedAt;
    public final String usernameChangedAt;

    public final String backupEmail;
    public final String backupPhone;
    public final String bio;

    // للحفاظ على توافق الملفات الحالية.
    public Profile(String i, String u, String d, String a) {
        this(i, u, d, a, "", "", "", "", "");
    }

    public Profile(
            String id,
            String username,
            String displayName,
            String avatarUrl,
            String displayNameChangedAt,
            String usernameChangedAt,
            String backupEmail,
            String backupPhone,
            String bio
    ) {
        this.id = nz(id);
        this.username = nz(username);
        this.displayName = nz(displayName);
        this.avatarUrl = nz(avatarUrl);
        this.displayNameChangedAt = nz(displayNameChangedAt);
        this.usernameChangedAt = nz(usernameChangedAt);
        this.backupEmail = nz(backupEmail);
        this.backupPhone = nz(backupPhone);
        this.bio = nz(bio);
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
}
