package com.zajel.app.data;

import com.zajel.app.core.AppExecutors;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.PrivacySettings;
import com.zajel.app.domain.SessionDevice;
import com.zajel.app.domain.UserSession;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Privacy settings data source.
 *
 * The settings are enforced by the database
 * (supabase/privacy_enforcement.sql), not only by the screens.
 *
 * Device sessions are not supported: the app never recorded real
 * sessions, and a flag in a table cannot end a Supabase Auth session.
 * The session methods therefore return nothing instead of showing
 * data that does not exist.
 */
public final class SupabaseSecurityRepository
        implements SecurityRepository {

    private static final String COLUMNS =
            "profile_visible,last_seen_visible,read_receipts,"
                    + "contacts_invites,allow_group_invites";

    private final SupabaseClient api;
    private final SecureSessionStore sessionStore;

    public SupabaseSecurityRepository(
            SupabaseClient api,
            SecureSessionStore sessionStore
    ) {
        this.api = api;
        this.sessionStore = sessionStore;
    }

    @Override
    public void privacySettings(Callback<PrivacySettings> callback) {
        AppExecutors.network().execute(() -> {
            try {
                callback.success(fetch(required()));
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void updatePrivacySettings(
            PrivacySettings settings,
            Callback<Void> callback
    ) {
        AppExecutors.network().execute(() -> {
            try {
                UserSession user = required();

                JSONObject payload = new JSONObject()
                        .put("user_id", user.userId)
                        .put("profile_visible", settings.profileVisible)
                        .put("last_seen_visible", settings.lastSeenVisible)
                        .put("read_receipts", settings.readReceipts)
                        .put("contacts_invites", settings.contactsInvites)
                        .put("allow_group_invites",
                                settings.allowGroupInvites);

                api.request(
                        "POST",
                        "/rest/v1/privacy_settings?on_conflict=user_id",
                        user.accessToken,
                        payload
                );

                // Read the row back so success means it is really saved.
                PrivacySettings saved = fetch(user);

                if (saved.profileVisible != settings.profileVisible
                        || saved.readReceipts != settings.readReceipts
                        || saved.allowGroupInvites
                                != settings.allowGroupInvites
                        || saved.lastSeenVisible
                                != settings.lastSeenVisible
                        || saved.contactsInvites
                                != settings.contactsInvites) {
                    throw new IllegalStateException(
                            "لم تُحفظ الإعدادات في قاعدة البيانات.");
                }

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void sessions(Callback<List<SessionDevice>> callback) {
        callback.success(new ArrayList<SessionDevice>());
    }

    @Override
    public void revokeSession(
            String sessionId,
            Callback<Void> callback
    ) {
        callback.error(new UnsupportedOperationException(
                "إدارة الأجهزة المتصلة غير متاحة."));
    }

    @Override
    public void currentSession(Callback<SessionDevice> callback) {
        callback.success(null);
    }

    private PrivacySettings fetch(UserSession user) throws Exception {
        JSONObject response = api.request(
                "GET",
                "/rest/v1/privacy_settings?user_id=eq." + user.userId
                        + "&select=" + COLUMNS
                        + "&limit=1",
                user.accessToken,
                null
        );

        JSONArray rows = rows(response);

        if (rows.length() == 0) {
            return new PrivacySettings(true, true, true, true, true);
        }

        JSONObject row = rows.optJSONObject(0);

        if (row == null) {
            return new PrivacySettings(true, true, true, true, true);
        }

        return new PrivacySettings(
                row.optBoolean("profile_visible", true),
                row.optBoolean("last_seen_visible", true),
                row.optBoolean("read_receipts", true),
                row.optBoolean("contacts_invites", true),
                row.optBoolean("allow_group_invites", true)
        );
    }

    private UserSession required() {
        UserSession user = sessionStore.read();

        if (user == null) {
            throw new IllegalStateException("Not signed in");
        }

        return user;
    }

    private JSONArray rows(JSONObject response) {
        if (response == null) {
            return new JSONArray();
        }

        JSONArray result = response.optJSONArray("rows");

        if (result != null) {
            return result;
        }

        result = response.optJSONArray("data");
        return result == null ? new JSONArray() : result;
    }
            }
