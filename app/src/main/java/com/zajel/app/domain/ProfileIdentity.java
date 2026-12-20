package com.zajel.app.domain;

/** Stable identity checks for self and other-user profile screens. */
public final class ProfileIdentity {

    private ProfileIdentity() { }

    public static boolean isOwnProfile(
            String currentUserId,
            String profileUserId
    ) {
        if (profileUserId == null || profileUserId.trim().isEmpty()) {
            return true;
        }

        return currentUserId != null
                && profileUserId.trim().equals(currentUserId.trim());
    }
}
