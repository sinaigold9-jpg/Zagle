package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Group;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

public final class SupabaseGroupRepository implements GroupRepository {

    private final SupabaseClient api;
    private final SecureSessionStore sessions;

    public SupabaseGroupRepository(
            SupabaseClient api,
            SecureSessionStore sessions
    ) {
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void myGroups(Callback<List<Group>> cb) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();

                String path =
                        "/rest/v1/group_members?user_id=eq."
                                + user.userId
                                + "&select=group_id,"
                                + "groups(id,title,description,"
                                + "avatar_url,is_private,owner_id)";

                JSONObject response = api.request(
                        "GET", path, user.accessToken, null);

                JSONArray rows = response.optJSONArray("rows");
                List<Group> result = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row == null) {
                            continue;
                        }

                        JSONObject groupObj =
                                row.optJSONObject("groups");

                        if (groupObj == null) {
                            continue;
                        }

                        result.add(toGroup(groupObj));
                    }
                }

                cb.success(result);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void createGroup(
            String title,
            String description,
            String avatarUrl,
            boolean isPrivate,
            Callback<Group> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();

                if (title == null || title.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "اسم المجموعة مطلوب.");
                }

                JSONObject payload = new JSONObject()
                        .put("p_title", title.trim())
                        .put("p_description", description)
                        .put("p_avatar_url", avatarUrl)
                        .put("p_is_private", isPrivate)
                        .put("p_show_in_search", false)
                        .put("p_member_ids", new JSONArray());

                JSONObject rpcResponse = api.request(
                        "POST",
                        "/rest/v1/rpc/create_group_with_conversation",
                        user.accessToken,
                        payload
                );

                JSONArray rows =
                        rpcResponse.optJSONArray("rows");

                if (rows == null || rows.length() == 0) {
                    throw new IllegalStateException(
                            "لم تُرجع خدمة إنشاء المجموعة معرّف المجموعة.");
                }

                JSONObject created = rows.optJSONObject(0);

                if (created == null) {
                    throw new IllegalStateException(
                            "استجابة إنشاء المجموعة غير صالحة.");
                }

                String groupId = created.optString("group_id", "");

                if (groupId.isEmpty()
                        || "null".equals(groupId)) {
                    throw new IllegalStateException(
                            "لم يتم استلام معرّف المجموعة.");
                }

                String path =
                        "/rest/v1/groups?id=eq."
                                + groupId
                                + "&select=id,title,description,"
                                + "avatar_url,is_private,owner_id";

                JSONObject groupResponse = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

                JSONArray groupRows =
                        groupResponse.optJSONArray("rows");

                if (groupRows == null || groupRows.length() == 0) {
                    throw new IllegalStateException(
                            "تم إنشاء المجموعة لكن تعذّر تحميل بياناتها.");
                }

                JSONObject groupObj = groupRows.optJSONObject(0);

                if (groupObj == null) {
                    throw new IllegalStateException(
                            "بيانات المجموعة المسترجعة غير صالحة.");
                }

                cb.success(toGroup(groupObj));

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void members(
            String groupId,
            Callback<List<GroupMember>> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();

                String path =
                        "/rest/v1/group_members?group_id=eq."
                                + groupId
                                + "&select=id,group_id,user_id,role";

                JSONObject response = api.request(
                        "GET", path, user.accessToken, null);

                JSONArray rows = response.optJSONArray("rows");
                List<GroupMember> result = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row == null) {
                            continue;
                        }

                        result.add(new GroupMember(
                                row.optString("id"),
                                row.optString("group_id"),
                                row.optString("user_id"),
                                row.optString("role")
                        ));
                    }
                }

                cb.success(result);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void addMember(
            String groupId,
            String userId,
            String role,
            Callback<GroupMember> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            cb.error(new UnsupportedOperationException(
                    "إضافة الأعضاء المباشرة غير مفعّلة بأمان بعد. "
                            + "يجب ربطها بخدمة تضيف العضو إلى المجموعة "
                            + "والمحادثة المرتبطة معًا."
            ));
        });
    }

    private UserSession required() {
        UserSession current = sessions.read();

        if (current == null) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولًا.");
        }

        return current;
    }

    private Group toGroup(JSONObject row) {
        return new Group(
                row.optString("id"),
                row.optString("title"),
                row.optString("description"),
                row.optString("avatar_url"),
                row.optString("owner_id"),
                row.optBoolean("is_private")
        );
    }
    }
                             
