package com.zajel.app.data;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Group;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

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
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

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

                        if (groupObj != null) {
                            result.add(toGroup(groupObj));
                        }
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
                            "اسم المجموعة مطلوب."
                    );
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

                JSONArray rows = rpcResponse.optJSONArray("rows");

                if (rows == null || rows.length() == 0) {
                    throw new IllegalStateException(
                            "لم تُرجع خدمة إنشاء المجموعة معرّف المجموعة."
                    );
                }

                JSONObject created = rows.optJSONObject(0);

                if (created == null) {
                    throw new IllegalStateException(
                            "استجابة إنشاء المجموعة غير صالحة."
                    );
                }

                String groupId = created.optString("group_id", "");

                if (isInvalidRpcValue(groupId)) {
                    throw new IllegalStateException(
                            "لم يتم استلام معرّف المجموعة."
                    );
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
                            "تم إنشاء المجموعة لكن تعذّر تحميل بياناتها."
                    );
                }

                JSONObject groupObj = groupRows.optJSONObject(0);

                if (groupObj == null) {
                    throw new IllegalStateException(
                            "بيانات المجموعة المسترجعة غير صالحة."
                    );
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
                requireId(groupId, "معرّف المجموعة");

                String path =
                        "/rest/v1/group_members?group_id=eq."
                                + groupId
                                + "&select=id,group_id,user_id,role";

                JSONObject response = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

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
    public void getGroupSettings(
            String groupId,
            Callback<JSONObject> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/get_group_settings",
                        user.accessToken,
                        payload
                );

                if (response == null) {
                    throw new IllegalStateException(
                            "لم تصل استجابة إعدادات المجموعة."
                    );
                }

                JSONArray rows = response.optJSONArray("rows");
                JSONObject settings = null;

                if (rows != null && rows.length() > 0) {
                    settings = rows.optJSONObject(0);
                } else if (response.has("group_id")
                        || response.has("is_private")
                        || response.has("admin_only_messages")) {
                    settings = response;
                }

                if (settings == null) {
                    throw new IllegalStateException(
                            "لم تُرجع قاعدة البيانات إعدادات المجموعة. "
                                    + "تحقق من دالة get_group_settings."
                    );
                }

                cb.success(settings);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void updateGroupSettings(
            String groupId,
            boolean isPrivate,
            boolean adminsOnlyMessages,
            boolean membersCanInvite,
            boolean membersCanEditInfo,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId)
                        .put("p_is_private", isPrivate)
                        .put(
                                "p_admin_only_messages",
                                adminsOnlyMessages
                        )
                        .put(
                                "p_members_can_invite",
                                membersCanInvite
                        )
                        .put(
                                "p_members_can_edit_info",
                                membersCanEditInfo
                        );

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/update_group_settings",
                        user.accessToken,
                        payload
                );

                if (response == null) {
                    throw new IllegalStateException(
                            "لم تصل استجابة تأكيد حفظ الإعدادات."
                    );
                }

                cb.success("تم إرسال إعدادات المجموعة وحفظها.");

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void updateGroupDescription(
            String groupId,
            String description,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                if (description != null
                        && description.length() > 2000) {
                    throw new IllegalArgumentException(
                            "النبذة يجب ألا تتجاوز 2000 حرف."
                    );
                }

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId)
                        .put("p_description", description);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/update_group_description",
                        user.accessToken,
                        payload
                );

                String result = rpcUuid(
                        response,
                        "update_group_description"
                );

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
            try {
                UserSession user = required();

                requireId(groupId, "معرّف المجموعة");
                requireId(userId, "معرّف العضو");

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId)
                        .put("p_member_user_id", userId);

                JSONObject rpcResponse = api.request(
                        "POST",
                        "/rest/v1/rpc/add_group_member",
                        user.accessToken,
                        payload
                );

                if (rpcResponse == null) {
                    throw new IllegalStateException(
                            "لم تصل استجابة من خدمة إضافة العضو."
                    );
                }

                String path =
                        "/rest/v1/group_members"
                                + "?group_id=eq." + groupId
                                + "&user_id=eq." + userId
                                + "&select=id,group_id,user_id,role";

                JSONObject memberResponse = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

                JSONArray rows =
                        memberResponse.optJSONArray("rows");

                if (rows == null || rows.length() == 0) {
                    throw new IllegalStateException(
                            "استجابت خدمة الإضافة، لكن تعذّر تحميل "
                                    + "بيانات العضو من المجموعة."
                    );
                }

                JSONObject row = rows.optJSONObject(0);

                if (row == null) {
                    throw new IllegalStateException(
                            "بيانات العضو المسترجعة غير صالحة."
                    );
                }

                cb.success(new GroupMember(
                        row.optString("id", ""),
                        row.optString("group_id", ""),
                        row.optString("user_id", ""),
                        row.optString("role", "member")
                ));

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void changeMemberRole(
            String groupId,
            String memberUserId,
            String newRole,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();

                requireId(groupId, "معرّف المجموعة");
                requireId(memberUserId, "معرّف العضو");

                if (newRole == null
                        || (!"member".equals(newRole)
                        && !"admin".equals(newRole))) {
                    throw new IllegalArgumentException(
                            "الدور الجديد يجب أن يكون عضوًا أو مسؤولًا."
                    );
                }

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId)
                        .put("p_member_user_id", memberUserId)
                        .put("p_new_role", newRole);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/manage_group_member_role",
                        user.accessToken,
                        payload
                );

                String result = rpcUuid(
                        response,
                        "manage_group_member_role"
                );

                cb.success(result);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void removeMember(
            String groupId,
            String memberUserId,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();

                requireId(groupId, "معرّف المجموعة");
                requireId(memberUserId, "معرّف العضو");

                JSONObject payload = new JSONObject()
                        .put("p_group_id", groupId)
                        .put("p_target_user_id", memberUserId);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/remove_group_member",
                        user.accessToken,
                        payload
                );

                String result = rpcUuid(
                        response,
                        "remove_group_member"
                );

                cb.success(result);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void leave(
            String groupId,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/leave_group",
                        user.accessToken,
                        new JSONObject().put("p_group_id", groupId)
                );

                cb.success(rpcUuid(response, "leave_group"));
            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void setMuted(
            String groupId,
            boolean muted,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                api.request(
                        "POST",
                        "/rest/v1/rpc/set_conversation_mute",
                        user.accessToken,
                        new JSONObject()
                                .put("p_entity_type", "group")
                                .put("p_entity_id", groupId)
                                .put("p_muted", muted)
                );

                cb.success(muted ? "muted" : "unmuted");
            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void joinRequests(
            String groupId,
            Callback<List<JoinRequest>> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                String path =
                        "/rest/v1/group_join_requests"
                                + "?group_id=eq." + groupId
                                + "&status=eq.pending"
                                + "&select=id,user_id,created_at"
                                + "&order=created_at.desc";

                JSONObject response = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

                JSONArray rows = response.optJSONArray("rows");
                List<JoinRequest> result = new ArrayList<>();

                if (rows != null) {
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.optJSONObject(i);

                        if (row == null) {
                            continue;
                        }

                        result.add(new JoinRequest(
                                row.optString("id", ""),
                                row.optString("user_id", ""),
                                row.optString("created_at", "")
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
    public void reviewJoinRequest(
            String requestId,
            boolean approve,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(requestId, "معرّف طلب الانضمام");

                JSONObject payload = new JSONObject()
                        .put("p_request_id", requestId)
                        .put("p_approve", approve);

                JSONObject response = api.request(
                        "POST",
                        "/rest/v1/rpc/review_private_group_join",
                        user.accessToken,
                        payload
                );

                String result = rpcResult(
                        response,
                        "review_private_group_join"
                );

                cb.success(result);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    @Override
    public void groupConversationId(
            String groupId,
            Callback<String> cb
    ) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                UserSession user = required();
                requireId(groupId, "معرّف المجموعة");

                String path =
                        "/rest/v1/groups?id=eq."
                                + groupId
                                + "&select=conversation_id";

                JSONObject response = api.request(
                        "GET",
                        path,
                        user.accessToken,
                        null
                );

                JSONArray rows = response.optJSONArray("rows");

                if (rows == null || rows.length() == 0) {
                    throw new IllegalStateException(
                            "لم يتم العثور على المجموعة."
                    );
                }

                JSONObject row = rows.optJSONObject(0);

                if (row == null) {
                    throw new IllegalStateException(
                            "تعذّر قراءة بيانات المجموعة."
                    );
                }

                String conversationId =
                        row.optString("conversation_id", "");

                if (isInvalidRpcValue(conversationId)) {
                    throw new IllegalStateException(
                            "لا توجد محادثة مرتبطة بهذه المجموعة."
                    );
                }

                cb.success(conversationId);

            } catch (Exception e) {
                cb.error(e);
            }
        });
    }

    private String rpcUuid(
            JSONObject response,
            String functionName
    ) throws Exception {
        String value = rpcResult(response, functionName);

        if (isInvalidRpcValue(value)) {
            throw new IllegalStateException(
                    "لم تُرجع خدمة "
                            + functionName
                            + " معرّفًا صالحًا."
            );
        }

        return value;
    }
    
    private String rpcResult(
            JSONObject response,
            String functionName
    ) throws Exception {

        if (response == null) {
            throw new IllegalStateException(
                    "لم تصل استجابة من خدمة المجموعة."
            );
        }

        String value = response.optString("value", "");

        if (isInvalidRpcValue(value)) {
            value = response.optString(functionName, "");
        }
        
        if (isInvalidRpcValue(value)) {
            JSONArray rows = response.optJSONArray("rows");

            if (rows != null && rows.length() > 0) {
                JSONObject row = rows.optJSONObject(0);

                if (row != null) {
                    value = row.optString(functionName, "");

                    if (isInvalidRpcValue(value)
                            && row.length() == 1) {
                        java.util.Iterator<String> keys =
                                row.keys();

                        if (keys.hasNext()) {
                            value = row.optString(
                                    keys.next(),
                                    ""
                            );
                        }
                    }
                }
            }
        }
        
        return value;
    }

    private boolean isInvalidRpcValue(String value) {
        return value == null
                || value.trim().isEmpty()
                || "null".equalsIgnoreCase(value.trim());
    }
    
    private UserSession required() {
        UserSession current = sessions.read();

        if (current == null
                || current.userId == null
                || current.userId.trim().isEmpty()
                || current.accessToken == null
                || current.accessToken.trim().isEmpty()) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولًا."
            );
        }

        return current;
    }
    
    private void requireId(String value, String label) {
        if (value == null
                || value.trim().isEmpty()
                || "null".equalsIgnoreCase(value.trim())) {
            throw new IllegalArgumentException(
                    label + " مطلوب."
            );
        }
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
