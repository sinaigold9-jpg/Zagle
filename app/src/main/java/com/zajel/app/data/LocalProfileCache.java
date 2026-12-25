package com.zajel.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.zajel.app.domain.Profile;

import org.json.JSONObject;
import org.json.JSONArray;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Local (on-device) cache for the signed-in user's profile.
 *
 * Lets the name, username and avatar show immediately and without an
 * internet connection. Everything is keyed by user id so accounts
 * never see each other's data on the same phone.
 * Supabase stays the source of truth; the avatar image itself lives
 * in Backblaze and only a local copy is kept here.
 */
public final class LocalProfileCache {

    private static final String PREFS_NAME = "zajel_profile_cache";

    private final Context context;
    private final SharedPreferences prefs;

    public LocalProfileCache(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
        );
    }

    // ───────────── profile data ─────────────

    public synchronized void save(String userId, Profile profile) {
        if (isBlank(userId) || profile == null) {
            return;
        }

        try {
            JSONObject value = new JSONObject()
                    .put("username", nz(profile.username))
                    .put("display_name", nz(profile.displayName))
                    .put("avatar_url", nz(profile.avatarUrl))
                    .put("display_name_changed_at",
                            nz(profile.displayNameChangedAt))
                    .put("username_changed_at",
                            nz(profile.usernameChangedAt))
                    .put("additional_emails", toJson(profile.additionalEmails))
                    .put("additional_phones", toJson(profile.additionalPhones))
                    .put("birth_date", nz(profile.birthDate))
                    .put("gender", nz(profile.gender))
                    .put("bio", nz(profile.bio));

            prefs.edit()
                    .putString(profileKey(userId), value.toString())
                    .apply();
        } catch (Exception ignored) {
            // The cache is optional; never break the app because of it.
        }
    }

    /** Returns the cached profile, or null if never cached. */
    public synchronized Profile load(String userId) {
        if (isBlank(userId)) {
            return null;
        }

        String raw = prefs.getString(profileKey(userId), null);

        if (raw == null) {
            return null;
        }

        try {
            JSONObject value = new JSONObject(raw);
            List<String> emails = readArray(value, "additional_emails");
            List<String> phones = readArray(value, "additional_phones");

            String legacyEmail = value.optString("backup_email", "");
            String legacyPhone = value.optString("backup_phone", "");

            if (emails.isEmpty() && !legacyEmail.isEmpty()) {
                emails.add(legacyEmail);
            }
            if (phones.isEmpty() && !legacyPhone.isEmpty()) {
                phones.add(legacyPhone);
            }

            return new Profile(
                    userId,
                    value.optString("username", ""),
                    value.optString("display_name", ""),
                    value.optString("avatar_url", ""),
                    value.optString("display_name_changed_at", ""),
                    value.optString("username_changed_at", ""),
                    emails,
                    phones,
                    value.optString("birth_date", ""),
                    value.optString("gender", ""),
                    value.optString("bio", "")
            );
        } catch (Exception error) {
            return null;
        }
    }

    // ───────────── avatar image file ─────────────

    /** Where this user's avatar image is stored on the device. */
    public File avatarFile(String userId) {
        File folder = new File(context.getFilesDir(), "profile");

        if (!folder.isDirectory()) {
            folder.mkdirs();
        }

        return new File(folder, "avatar_" + safeId(userId) + ".img");
    }

    /** True when a usable local avatar image exists. */
    public boolean hasAvatar(String userId) {
        File file = avatarFile(userId);
        return file.isFile() && file.length() > 0;
    }

    /** Deletes the local avatar copy (used when the avatar is removed). */
    public synchronized void deleteAvatar(String userId) {
        File file = avatarFile(userId);

        if (file.exists()) {
            file.delete();
        }
    }

    // ───────────── helpers ─────────────

    private static String profileKey(String userId) {
        return "profile:" + userId;
    }

    private static String safeId(String userId) {
        return userId == null
                ? "unknown"
                : userId.replaceAll("[^A-Za-z0-9-]", "_");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static JSONArray toJson(List<String> values) {
        JSONArray array = new JSONArray();
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.trim().isEmpty()) {
                    array.put(value.trim());
                }
            }
        }
        return array;
    }

    private static List<String> readArray(JSONObject value, String key) {
        List<String> result = new ArrayList<>();
        JSONArray array = value.optJSONArray(key);
        if (array == null) {
            return result;
        }
        for (int i = 0; i < array.length(); i++) {
            String item = array.optString(i, "").trim();
            if (!item.isEmpty()) {
                result.add(item);
            }
        }
        return result;
    }
}
