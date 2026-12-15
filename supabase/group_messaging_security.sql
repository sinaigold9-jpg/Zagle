-- Zajel Group Messaging - Database Security
-- File: supabase/group_messaging_security.sql
--
-- Requires the existing schema and group messaging SQL files.
--
-- Enforces group membership write restrictions,
-- conversation membership write restrictions,
-- atomic group creation, and admin-only messaging.
--
-- Membership changes must use trusted SECURITY DEFINER functions.
-- Application repositories must call the corresponding RPC functions.

begin;

-- 1. Prevent clients from directly adding, modifying,
-- or removing group memberships.
drop policy if exists group_members_insert_own_or_admin
    on public.group_members;

revoke insert, update, delete
    on table public.group_members
    from public, anon, authenticated;


-- 2. Prevent clients from directly adding, modifying,
-- or removing conversation memberships.
-- Trusted database functions must maintain these memberships.
revoke insert, update, delete
    on table public.conversation_members
    from public, anon, authenticated;


-- 3. Prevent clients from bypassing the atomic group-creation RPC.
revoke insert
    on table public.groups
    from public, anon, authenticated;


-- 4. Join requests may be read and submitted through the
-- authorized policies, but clients cannot approve, reject,
-- or delete requests through direct table access.
revoke update, delete
    on table public.group_join_requests
    from public, anon, authenticated;


-- 5. Replace the message insertion policy.
-- The sender must be authenticated and belong to the conversation.
-- If the conversation belongs to a group with admin-only messaging,
-- only the owner or an administrator may send messages.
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
              and g.admin_only_messages is true
              and g.owner_id is distinct from (select auth.uid())
              and not exists (
                  select 1
                  from public.group_members gm
                  where gm.group_id = g.id
                    and gm.user_id = (select auth.uid())
                    and gm.role in ('owner', 'admin')
              )
        )
    );


commit;
