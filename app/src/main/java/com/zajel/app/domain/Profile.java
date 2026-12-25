package com.zajel.app.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Profile {

    public final String id;
    public final String username;
    public final String displayName;
    public final String avatarUrl;

    // وقت آخر تغيير (ISO-8601) أو "" إن لم يتغير من قبل.
    public final String displayNameChangedAt;
    public final String usernameChangedAt;

    public final List<String> additionalEmails;
    public final List<String> additionalPhones;
    public final String birthDate;
    public final String gender;
    public final String bio;

    public Profile(String i, String u, String d, String a) {
        this(i, u, d, a, "", "", Collections.emptyList(),
                Collections.emptyList(), "", "", "");
    }

    // الإبقاء على المُنشئ القديم للتوافق مع بقية ملفات المشروع.
    public Profile(
            String id,
            String username,
            String displayName,
            String avatarUrl,
            String displayNameChangedAt,
            String usernameChangedAt,
            List<String> additionalEmails,
            List<String> additionalPhones,
            String birthDate,
            String bio
    ) {
        this(id, username, displayName, avatarUrl,
                displayNameChangedAt, usernameChangedAt,
                additionalEmails, additionalPhones,
                birthDate, "", bio);
    }

    public Profile(
            String id,
            String username,
            String displayName,
            String avatarUrl,
            String displayNameChangedAt,
            String usernameChangedAt,
            List<String> additionalEmails,
            List<String> additionalPhones,
            String birthDate,
            String gender,
            String bio
    ) {
        this.id = nz(id);
        this.username = nz(username);
        this.displayName = nz(displayName);
        this.avatarUrl = nz(avatarUrl);
        this.displayNameChangedAt = nz(displayNameChangedAt);
        this.usernameChangedAt = nz(usernameChangedAt);
        this.additionalEmails = immutableCopy(additionalEmails);
        this.additionalPhones = immutableCopy(additionalPhones);
        this.birthDate = nz(birthDate);
        this.gender = nz(gender);
        this.bio = nz(bio);
    }

    private static List<String> immutableCopy(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> copy = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                copy.add(value.trim());
            }
        }
        return Collections.unmodifiableList(copy);
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
}
