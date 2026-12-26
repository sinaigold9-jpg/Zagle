Zajel Groups Development Plan

1. Objective

Complete the existing group-management system in Zajel by modifying the nine designated Java files in five controlled batches. Preserve existing functionality outside the scope of this plan.

2. Core Requirements

Group Information

- Tapping a group's name or avatar opens the same group information screen as the existing "Group Information" menu item.
- Preserve the existing profile-opening behavior for individual conversations.
- Display the group name, avatar, description, and member list.
- Allow the owner and authorized administrators to add or edit the group description.
- Save description changes to Supabase and display the updated description to all members.

Member Management

- Display each member's name, avatar, and role instead of exposing UUIDs as the primary display name.
- Allow opening a member's profile through the existing profile-navigation mechanism.
- Display a three-dot menu next to members only when the current user's role permits the relevant action.
- Allow the owner to assign or remove administrators, subject to the established role hierarchy.
- Allow authorized administrators to remove ordinary members and manage permitted actions.
- Prevent administrators from changing the owner's role, changing another administrator's role, or promoting themselves.
- Allow an administrator to relinquish their own administrator role when supported by the existing backend.

Join Requests and Privacy

- Display pending join requests to the owner and authorized administrators when the group's joining policy requires approval.
- Support accepting and rejecting requests through the existing repository and Supabase functions.
- Respect the group's privacy, invitation, and joining settings.
- Reuse existing invitation and sharing systems instead of creating duplicate mechanisms.

Group Menu

The main group conversation menu must contain:

1. Group Information
2. Mute / Unmute
3. Share Group
4. Leave Group

Remove the separate "Manage Group" entry from the main conversation menu. Group description editing, member management, and join-request management must be accessible through the appropriate group-information or related screens.

3. Role Rules

- "owner": Full group-management permissions.
- "admin": Only the administrative permissions explicitly allowed by the existing role rules and backend.
- "member": No administrative actions.

Do not introduce a new "moderator" role. Preserve compatibility with existing stored role values and backend authorization.

Client-side visibility restrictions are not a substitute for backend authorization. Verify that sensitive actions remain protected by Supabase functions, database policies, and existing permission checks.

4. Implementation Batches

Modify and review the following files in the listed order. Work on two files per batch, except for the final batch, which contains one file.

Batch 1 — Group Header and Main Menu

File 1: "app/src/main/java/com/zajel/app/ui/ChatHeader.java"

Tasks:

- Open group information when the group name or avatar is tapped.
- Preserve individual-chat profile navigation.
- Reuse the existing group-information navigation mechanism.

File 2: "app/src/main/java/com/zajel/app/ui/GroupMenu.java"

Tasks:

- Keep only Group Information, Mute/Unmute, Share Group, and Leave Group in the main menu.
- Remove duplicate management entries.
- Preserve existing mute, sharing, and leave-group behavior.

Batch 2 — Group Information and Conversation Integration

File 3: "app/src/main/java/com/zajel/app/GroupDetailsActivity.java"

Tasks:

- Display group information and description.
- Show member names, avatars, and roles.
- Provide description editing only to authorized roles.
- Provide access to member-management and join-request screens according to permissions.
- Ensure updates refresh the displayed information.

File 4: "app/src/main/java/com/zajel/app/ChatActivity.java"

Tasks:

- Integrate the group header and main menu with the group-information screen.
- Remove duplicate group-management menus.
- Preserve existing message sending, receiving, and conversation behavior.
- Keep individual-conversation behavior unchanged.

Batch 3 — Member Management and Settings

File 5: "app/src/main/java/com/zajel/app/GroupManagementActivity.java"

Tasks:

- Display member names and avatars.
- Support profile navigation.
- Apply role-based visibility and authorization for removal and administrator assignment.
- Prevent unauthorized role changes and removal actions.

File 6: "app/src/main/java/com/zajel/app/GroupSettingsActivity.java"

Tasks:

- Support adding or editing the description.
- Validate the description using existing backend constraints.
- Save through the existing repository method.
- Display user-friendly errors without exposing internal technical details.
- Preserve existing privacy and invitation settings.

Batch 4 — Join Requests and Repository Contract

File 7: "app/src/main/java/com/zajel/app/GroupJoinRequestsActivity.java"

Tasks:

- Display pending join requests.
- Support accepting and rejecting requests for authorized roles.
- Refresh the request list after successful actions.
- Handle errors and empty states appropriately.

File 8: "app/src/main/java/com/zajel/app/data/GroupRepository.java"

Tasks:

- Review existing description, member-management, and join-request contracts.
- Reuse existing methods where possible.
- Add or correct only methods required by the approved functionality.
- Preserve callback conventions and compatibility with existing callers.

Batch 5 — Supabase Repository Implementation

File 9: "app/src/main/java/com/zajel/app/data/SupabaseGroupRepository.java"

Tasks:

- Verify the implementation of the repository contracts.
- Reuse existing Supabase RPC functions and queries.
- Handle database errors consistently.
- Ensure that successful updates are reflected in the UI.
- Do not duplicate backend functions or invent database fields without verifying the existing schema.

5. Supporting Files to Review When Necessary

These files are outside the nine-file count and must only be changed if inspection proves a change is necessary:

- "app/src/main/java/com/zajel/app/domain/GroupMember.java"
- "app/src/main/java/com/zajel/app/GroupInviteActivity.java"
- "app/src/main/java/com/zajel/app/GroupPermissionsActivity.java"
- "app/src/main/java/com/zajel/app/data/ShareLinks.java"
- "app/src/main/java/com/zajel/app/data/ShareRepository.java"

Relevant existing SQL files to inspect before changing backend behavior:

- "supabase/group_settings_and_invites.sql"
- "supabase/group_member_admin_functions.sql"
- "supabase/group_messaging_membership.sql"
- "supabase/group_messaging_security.sql"
- "supabase/share_links.sql"

Do not create duplicate SQL functions, tables, or policies without checking the current definitions and schema.

6. Mandatory Workflow

For every batch:

1. Fetch the latest version of the relevant files from the "main" branch.
2. Inspect current implementations and call sites before proposing changes.
3. Identify the exact lines or code blocks to replace.
4. Provide the direct GitHub edit link for each file.
5. Provide the corrected code and precise replacement instructions.
6. Keep changes limited to the approved batch.
7. Review related repository contracts, database functions, and permissions where necessary.
8. After the user applies the changes, fetch the updated files again before starting the next batch.
9. Do not claim a change was applied, tested, or built unless there is evidence confirming it.

7. Acceptance Criteria

The implementation is complete when:

- Tapping the group name or avatar opens group information.
- Individual-chat profile navigation remains unchanged.
- Group descriptions can be added or edited by authorized roles and are persisted in Supabase.
- All members can see the current description.
- Member names, avatars, and roles are displayed correctly.
- Profile navigation works for group members.
- Member removal and administrator assignment obey the role hierarchy.
- Join requests can be reviewed and processed by authorized roles.
- Group privacy and invitation rules are respected.
- The main conversation menu contains only the four approved items.
- Existing messaging, sharing, muting, and leaving behavior remains functional.
- Backend permissions protect administrative operations.
- The final implementation compiles successfully and the relevant workflows are tested.

8. Scope Control

Do not refactor unrelated code, redesign unrelated screens, remove existing functionality outside this plan, or modify other systems without explicit approval.

Complete the batches in order and review the current repository state before every batch.
