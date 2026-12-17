package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.PublicAd;
import com.zajel.app.domain.PublicSuggestion;
import com.zajel.app.domain.UserSession;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Public discovery repository.
 * Internal IDs are used for relationships only, never as display names.
 */
public final class SupabaseExploreRepository implements ExploreRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseExploreRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void search(
            String query,
            Callback<List<ExploreItem>> callback
    ) {
        executor.execute(() -> {
            try {
                String normalized = query == null
                        ? ""
                        : query.trim();

                // A leading @ means the user explicitly wants a username search.
                boolean usernameSearch = normalized.startsWith("@");

                // Accept @username, @@username, and plain usernames.
                while (normalized.startsWith("@")) {
                    normalized = normalized.substring(1).trim();
                }

                if (normalized.isEmpty()) {
                    callback.success(new ArrayList<>());
                    return;
                }

                UserSession user = required();
                String term = encode(normalized);

                List<ExploreItem> result = new ArrayList<>();

                // @username searches target profiles only, not groups or rooms.
                if (!usernameSearch) {
                    String groupsPath =
                            "/rest/v1/groups"
                            + "?is_private=eq.false"
                            + "&or=(title.ilike.*" + term
                            + "*,description.ilike.*" + term + "*)"
                            + "&select=id,title,description,owner_id"
                            + "&limit=25";

                    // Group search errors must not block user discovery.
                    try {
                        addGroups(
                                result,
                                api.request(
                                        "GET",
                                        groupsPath,
                                        user.accessToken,
                                        null
                                )
                        );
                    } catch (Exception ignored) {
                        // Continue with rooms and profiles.
                    }

                    String roomsPath =
                            "/rest/v1/rooms"
                            + "?is_private=eq.false"
                            + "&or=(title.ilike.*" + term
                            + "*,description.ilike.*" + term + "*)"
                            + "&select=id,title,description,owner_id"
                            + "&limit=25";

                    // Room search errors must not block user discovery.
                    try {
                        addRooms(
                                result,
                                api.request(
                                        "GET",
                                        roomsPath,
                                        user.accessToken,
                                        null
                                )
                        );
                    } catch (Exception ignored) {
                        // Continue with profiles.
                    }
                }

                String botsPath =
                        "/rest/v1/bots"
                        + "?is_public=eq.true"
                        + "&or=(name.ilike.*" + term
                        + "*,username.ilike.*" + term
                        + "*,description.ilike.*" + term + "*)"
                        + "&select=id,name,username,description"
                        + "&limit=25";

                // Keep profile discovery available if the bot schema has not
                // yet been installed in an existing Supabase project.
                try {
                    addBots(
                            result,
                            api.request(
                                    "GET",
                                    botsPath,
                                    user.accessToken,
                                    null
                            )
                    );
                } catch (Exception ignored) {
                    // Continue with profile search.
                }

                String profilesPath =
                        "/rest/v1/profiles"
                        + "?is_discoverable=eq.true"
                        + "&id=neq." + encode(user.userId)
                        + (usernameSearch
                                ? "&username=ilike.*" + term + "*"
                                : "&or=(username.ilike.*" + term
                                        + "*,display_name.ilike.*" + term
                                        + "*,first_name.ilike.*" + term
                                        + "*,last_name.ilike.*" + term + "*)")
                        + "&select=id,username,display_name,"
                        + "first_name,last_name,avatar_url"
                        + "&limit=50";

                JSONObject profilesResponse = api.request(
                        "GET",
                        profilesPath,
                        user.accessToken,
                        null
                );

                JSONArray profiles = rows(profilesResponse);

                Map<String, String> relationships = new HashMap<>();

                // Relationship loading is supplementary. A permissions or
                // friend_requests error must not prevent profile discovery.
                try {
                    relationships = loadRelationships(user);
                } catch (Exception ignored) {
                    relationships.clear();
                }

                for (int i = 0; i < profiles.length(); i++) {
                    JSONObject profile = profiles.optJSONObject(i);

                    if (profile == null) {
                        continue;
                    }

                    String id = profile.optString("id", "").trim();

                    if (id.isEmpty() || id.equals(user.userId)) {
                        continue;
                    }

                    String username =
                            clean(profile.optString("username", ""));

                    String displayName =
                            clean(profile.optString("display_name", ""));

                    String firstName =
                            clean(profile.optString("first_name", ""));

                    String lastName =
                            clean(profile.optString("last_name", ""));

                    String avatar =
                            clean(profile.optString("avatar_url", ""));

                    String fullName = (firstName + " " + lastName).trim();

                    String title = !displayName.isEmpty()
                            ? displayName
                            : !fullName.isEmpty()
                                    ? fullName
                                    : !username.isEmpty()
                                            ? "@" + removeAt(username)
                                            : "مستخدم زاجل";

                    String subtitle = username.isEmpty()
                            ? ""
                            : "@" + removeAt(username);

                    String relationship =
                            relationships.containsKey(id)
                                    ? relationships.get(id)
                                    : "none";

                    result.add(new ExploreItem(
                            id,
                            "user",
                            title,
                            subtitle,
                            id,
                            relationship,
                            avatar
                    ));
                }

                callback.success(result);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Loads relationship records visible to the authenticated user.
     *
     * Status values:
     * friend, request_sent, request_received, none
     */
    private Map<String, String> loadRelationships(
            UserSession user
    ) throws Exception {
        Map<String, String> result = new HashMap<>();

        String path =
                "/rest/v1/friend_requests"
                + "?or=(sender_id.eq." + encode(user.userId)
                + ",receiver_id.eq." + encode(user.userId) + ")"
                + "&status=in.(pending,accepted)"
                + "&select=sender_id,receiver_id,status"
                + "&limit=500";

        JSONObject response = api.request(
                "GET",
                path,
                user.accessToken,
                null
        );

        JSONArray records = rows(response);

        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.optJSONObject(i);

            if (record == null) {
                continue;
            }

            String sender = record.optString("sender_id", "");
            String receiver = record.optString("receiver_id", "");
            String status = record.optString("status", "");

            String otherId;

            if (user.userId.equals(sender)) {
                otherId = receiver;
            } else if (user.userId.equals(receiver)) {
                otherId = sender;
            } else {
                continue;
            }

            if (otherId.isEmpty()) {
                continue;
            }

            if ("accepted".equalsIgnoreCase(status)) {
                result.put(otherId, "friend");
            } else if ("pending".equalsIgnoreCase(status)) {
                String relationship = user.userId.equals(sender)
                        ? "request_sent"
                        : "request_received";

                // An accepted friendship must never be overwritten.
                if (!"friend".equals(result.get(otherId))) {
                    result.put(otherId, relationship);
                }
            }
        }

        return result;
                       }
    
    @Override
    public void suggestions(
            Callback<List<PublicSuggestion>> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONArray data = rows(api.request(
                        "GET",
                        "/rest/v1/explore_suggestions"
                                + "?enabled=eq.true"
                                + "&select=id,type,title,reason"
                                + "&order=rank.asc&limit=20",
                        user.accessToken,
                        null
                ));

                List<PublicSuggestion> result = new ArrayList<>();

                for (int i = 0; i < data.length(); i++) {
                    JSONObject row = data.optJSONObject(i);

                    if (row != null) {
                        result.add(new PublicSuggestion(
                                row.optString("id"),
                                row.optString("type"),
                                row.optString("title"),
                                row.optString("reason")
                        ));
                    }
                }

                callback.success(result);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void publicAds(
            Callback<List<PublicAd>> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();

                JSONArray data = rows(api.request(
                        "GET",
                        "/rest/v1/public_ads"
                                + "?enabled=eq.true"
                                + "&select=id,title,body,target_url"
                                + "&order=priority.desc&limit=5",
                        user.accessToken,
                        null
                ));

                List<PublicAd> result = new ArrayList<>();

                for (int i = 0; i < data.length(); i++) {
                    JSONObject row = data.optJSONObject(i);

                    if (row != null) {
                        result.add(new PublicAd(
                                row.optString("id"),
                                row.optString("title"),
                                row.optString("body"),
                                row.optString("target_url")
                        ));
                    }
                }

                callback.success(result);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    private void addGroups(
            List<ExploreItem> output,
            JSONObject response
    ) {
        addPublicRows(
                output,
                response,
                "group",
                "title",
                "description"
        );
    }

    private void addRooms(
            List<ExploreItem> output,
            JSONObject response
    ) {
        addPublicRows(
                output,
                response,
                "room",
                "title",
                "description"
        );
    }

    private void addBots(
            List<ExploreItem> output,
            JSONObject response
    ) {
        JSONArray data = rows(response);
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);
            if (row == null) {
                continue;
            }

            String username = clean(row.optString("username", ""));
            output.add(new ExploreItem(
                    row.optString("id"),
                    "bot",
                    row.optString("name"),
                    username.isEmpty() ? "" : "@" + username,
                    ""
            ));
        }
    }

    private void addPublicRows(
            List<ExploreItem> output,
            JSONObject response,
            String type,
            String titleKey,
            String descriptionKey
    ) {
        JSONArray data = rows(response);

        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);

            if (row != null) {
                output.add(new ExploreItem(
                        row.optString("id"),
                        type,
                        row.optString(titleKey),
                        row.optString(descriptionKey),
                        row.optString("owner_id")
                ));
            }
        }
    }

    private JSONArray rows(JSONObject response) {
        if (response == null) {
            return new JSONArray();
        }

        JSONArray data = response.optJSONArray("rows");

        if (data == null) {
            data = response.optJSONArray("data");
        }

        return data == null ? new JSONArray() : data;
    }

    private String clean(String value) {
        if (value == null || "null".equalsIgnoreCase(value.trim())) {
            return "";
        }

        return value.trim();
    }

    private String removeAt(String username) {
        String value = username == null ? "" : username.trim();

        while (value.startsWith("@")) {
            value = value.substring(1);
        }

        return value;
    }

    private String encode(String value) throws Exception {
        return URLEncoder.encode(
                value == null ? "" : value,
                StandardCharsets.UTF_8.name()
        );
    }

    private UserSession required() {
        UserSession user = sessions.read();

        if (user == null
                || user.userId == null
                || user.userId.isEmpty()
                || user.accessToken == null
                || user.accessToken.isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }

        return user;
    }
                    }
