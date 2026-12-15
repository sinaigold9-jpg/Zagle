-- Zajel Group Messaging - Database Security
-- File: supabase/group_messaging_security.sql
--
-- Requires the existing schema and group messaging SQL files.
--
-- Enforces conversation membership and admin-only group messaging.
-- Membership writes must go through trusted database functions.
-- Application repositories will need to use those functions.

begin;

-- 1. Prevent clients from directly adding group members.
drop policy if exists group_members_insert_own_or_admin
    on public.group_members;

revoke insert, update, delete
    on public.group_members
    from anon, authenticated;

-- 2. Prevent clients from directly adding conversation members.
-- Direct-chat and group-membership RPC functions use SECURITY DEFINER.
drop policy if exists member_conversations_insert
    on public.conversation_members;

revoke insert, update, delete
    on public.conversation_members
    from anon, authenticated;

-- 3. Prevent direct group creation that bypasses the atomic RPC.
revoke insert
    on public.groups
    from anon, authenticated;

-- 4. Replace the old message policy.
-- A sender must be authenticated and belong to the conversation.
-- For group conversations, admin_only_messages is enforced here.
drop policy if exists messages_insert_own
    on public.messages;

create policy messages_insert_own
    on public.messages
    for insert
    to authenticated
    with check (
        sender_id = (select auth.uid())
        and exists (
            select 1
            from public.conversation_members cm
            where cm.conversation_id = messages.conversation_id
              and cm.user_id = (select auth.uid())
        )
        and not exists (
            select 1
            from public.groups g
            where g.conversation_id = messages.conversation_id
              and g.admin_only_messages = true
              and not (
                  g.owner_id = (select auth.uid())
                  or exists (
                      select 1
                      from public.group_members gm
                      where gm.group_id = g.id
                        and gm.user_id = (select auth.uid())
                        and gm.role in ('owner', 'admin')
                  )
              )
        )
    );

commit;
