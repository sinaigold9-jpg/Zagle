package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

public final class SupabaseProfileRepository
        implements ProfileRepository {

    private final SupabaseClient api;
    private final SecureSessionStore store;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseProfileRepository(
            SupabaseClient api,
            SecureSessionStore store
    ) {
        this.api = api;
        this.store = store;
    }

    @Override
    public void get(Callback<Profile> callback) {
        run(false, null, null, null, callback);
    }

    @Override
    public void update(
            String username,
            String displayName,
            String avatarUrl,
            Callback<Profile> callback
    ) {
        run(true, username, displayName, avatarUrl, callback);
    }

    private void run(
            boolean write,
            String username,
            String displayName,
            String avatarUrl,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = store.read();

                if (session == null
                        || session.userId == null
                        || session.userId.trim().isEmpty()
                        || session.accessToken == null
                        || session.accessToken.trim().isEmpty()) {
                    throw new IllegalStateException(
                            "يجب تسجيل الدخول أولاً."
                    );
                }

                String path = "/rest/v1/profiles?id=eq."
                        + session.userId;

                if (write) {
                    String normalizedUsername =
                            normalizeUsername(username);

                    JSONObject body = new JSONObject();

                    if (normalizedUsername.isEmpty()) {
                        body.put("username", JSONObject.NULL);
                    } else {
                        body.put("username", normalizedUsername);
                    }

                    body.put(
                            "display_name",
                            displayName == null
                                    ? JSONObject.NULL
                                    : displayName
                    );

                    body.put(
                            "avatar_url",
                            avatarUrl == null
                                    ? JSONObject.NULL
                                    : avatarUrl
                    );

                    // Write the new values to Supabase.
                    api.request(
                            "PATCH",
                            path,
                            session.accessToken,
                            body
                    );
                }

                // Always read the database back. PATCH may return
                // an empty response when PostgREST uses minimal return.
                JSONObject response = api.request(
                        "GET",
                        path + "&select=id,username,display_name,avatar_url"
                                + "&limit=1",
                        session.accessToken,
                        null
                );

                JSONArray rows = response.optJSONArray("rows");

                JSONObject row = rows == null
                        ? null
                        : rows.optJSONObject(0);

                if (row == null) {
                    throw new IllegalStateException(
                            "لم يتم العثور على بيانات الملف الشخصي "
                                    + "في قاعدة البيانات."
                    );
                }

                String savedUsername =
                        nullableString(row, "username");

                String savedDisplayName =
                        nullableString(row, "display_name");

                String savedAvatarUrl =
                        nullableString(row, "avatar_url");

                if (write) {
                    String expected = normalizeUsername(username);

                    String actual = normalizeUsername(savedUsername);

                    if (!expected.equalsIgnoreCase(actual)) {
                        throw new IllegalStateException(
                                "لم تتطابق قيمة اسم المستخدم مع القيمة "
                                        + "المحفوظة في قاعدة البيانات."
                        );
                    }
                }

                callback.success(new Profile(
                        session.userId,
                        savedUsername,
                        savedDisplayName,
                        savedAvatarUrl
                ));

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private String normalizeUsername(String value) {
        String result = value == null ? "" : value.trim();

        while (result.startsWith("@")) {
            result = result.substring(1).trim();
        }

        return result;
    }

    private String nullableString(
            JSONObject row,
            String key
    ) {
        if (row == null || row.isNull(key)) {
            return "";
        }

        String value = row.optString(key, "");
        return "null".equalsIgnoreCase(value) ? "" : value.trim();
    }
                        }
