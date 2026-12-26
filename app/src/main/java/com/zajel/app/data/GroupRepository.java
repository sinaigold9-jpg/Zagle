package com.zajel.app.data;

import com.zajel.app.domain.Group;
import com.zajel.app.domain.GroupMember;

import org.json.JSONObject;

import java.util.List;

public interface GroupRepository {

    void myGroups(Callback<List<Group>> cb);

    void createGroup(
            String title,
            String description,
            String avatarUrl,
            boolean isPrivate,
            Callback<Group> cb
    );

    void members(
            String groupId,
            Callback<List<GroupMember>> cb
    );

    void addMember(
            String groupId,
            String userId,
            String role,
            Callback<GroupMember> cb
    );

    /**
     * Load the actual group settings from Supabase.
     *
     * Expected JSON fields:
     * is_private
     * admin_only_messages
     * members_can_invite
     * members_can_edit_info
     */
    void getGroupSettings(
            String groupId,
            Callback<JSONObject> cb
    );

    /**
     * Save group settings through a backend RPC.
     * The backend must verify that the caller is authorized.
     */
    void updateGroupSettings(
            String groupId,
            boolean isPrivate,
            boolean adminsOnlyMessages,
            boolean membersCanInvite,
            boolean membersCanEditInfo,
            Callback<String> cb
    );

    /**
     * Save the group description through a secured Supabase RPC.
     * Only the group owner is authorized to edit the description.
     */
    void updateGroupDescription(
            String groupId,
            String description,
            Callback<String> cb
    );

    /**
     * Change a group's member role.
     * The backend enforces owner/admin permissions.
     */
    void changeMemberRole(
            String groupId,
            String memberUserId,
            String newRole,
            Callback<String> cb
    );

    /**
     * Remove a member from the group and its linked conversation.
     * The backend enforces owner/admin permissions.
     */
    void removeMember(
            String groupId,
            String memberUserId,
            Callback<String> cb
    );

    void leave(
            String groupId,
            Callback<String> cb
    );

    void setMuted(
            String groupId,
            boolean muted,
            Callback<String> cb
    );

    void joinRequests(
            String groupId,
            Callback<List<JoinRequest>> cb
    );

    void reviewJoinRequest(
            String requestId,
            boolean approve,
            Callback<String> cb
    );

    void groupConversationId(
            String groupId,
            Callback<String> cb
    );

    final class JoinRequest {
        public final String id;
        public final String userId;
        public final String createdAt;

        public JoinRequest(
                String id,
                String userId,
                String createdAt
        ) {
            this.id = id;
            this.userId = userId;
            this.createdAt = createdAt;
        }
    }

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
