package com.zajel.app.data;

import android.net.Uri;

import com.zajel.app.domain.Profile;

import java.io.File;
import java.util.List;

public interface ProfileRepository {

    /**
     * Loads the profile from Supabase. When the phone is offline,
     * the copy saved on this device is returned instead.
     */
    void get(Callback<Profile> cb);

    /** Loads another user's public profile by its stable account id. */
    void getById(String userId, Callback<Profile> cb);

    void update(
            String username,
            String displayName,
            String avatarUrl,
            Callback<Profile> cb
    );

    /**
     * Updates only the fields that are not null.
     * Pass null to keep a field unchanged, "" to clear it.
     * The database enforces the 45-day (name) and 14-day
     * (username) limits and rejects invalid values.
     */
    void updateIdentity(
            String displayName,
            String username,
            Callback<Profile> cb
    );

    void updateAccountDetails(
            List<String> additionalEmails,
            List<String> additionalPhones,
            String birthDate,
            Callback<Profile> cb
    );
    
    /** Updates the optional gender field for the current profile. */
    void updateGender(String gender, Callback<Profile> cb);
    void updateBio(String bio, Callback<Profile> cb);

    /** The profile saved on this device, or null. Safe on the UI thread. */
    Profile cached();

    /** A cached profile for a specific account id. */
    default Profile cached(String userId) {
        return null;
    }

    /** The local avatar image, or null if none is saved. */
    File cachedAvatarFile();

    /** Local avatar copy for a profile account, or null if none is cached. */
    default File cachedAvatarFile(String userId) {
        return null;
    }

    /**
     * Makes sure the current avatar is on the device (downloads it from
     * Backblaze when needed). Returns null in the callback if the
     * profile has no avatar.
     */
    void loadAvatar(Callback<File> cb);

    /** Downloads or resolves the avatar for a specific profile. */
    default void loadAvatar(
            String userId,
            String mediaId,
            Callback<File> cb
    ) {
        cb.error(
                new UnsupportedOperationException(
                        "Loading another user's avatar is not implemented."));
    }

    /** Resizes the picked image, uploads it to Backblaze and saves its ID. */
    void updateAvatar(Uri source, Callback<Profile> cb);

    void removeAvatar(Callback<Profile> cb);

    interface Callback<T> {
        void success(T v);

        void error(Exception e);
    }
}
