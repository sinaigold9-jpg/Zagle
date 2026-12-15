-- Zajel Group Messaging - RLS Recursion and Privacy Fix
-- File: supabase/group_messaging_rls_fix.sql
--
-- Prevents recursive group_members policies and prevents
-- helper functions from revealing another user's membership.
-- Does not modify rooms, channels, or communities.

begin;

-- 1. Check membership only for the currently authenticated user.
-- Keep the existing signature for compatibility, but reject
-- requests that try to inspect another user's membership.
create or replace function public.is_group_member(
    p_group_id uuid,
    p_user_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        p_group_id is not null
        and auth.uid() is not null
        and p_user_id = auth.uid()
        and exists (
            select 1
            from public.group_members gm
            where gm.group_id = p_group_id
              and gm.user_id = auth.uid()
        );
$$;


-- 2. Check administrator status only for the current user.
-- The group owner is also treated as an administrator.
create or replace function public.is_group_admin(
    p_group_id uuid,
    p_user_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select
        p_group_id is not null
        and auth.uid() is not null
        and p_user_id = auth.uid()
        and (
            exists (
                select 1
                from public.group_members gm
                where gm.group_id = p_group_id
                  and gm.user_id = auth.uid()
                  and gm.role in ('owner', 'admin')
            )
            or exists (
                select 1
                from public.groups g
                where g.id = p_group_id
                  and g.owner_id = auth.uid()
            )
        );
$$;


-- 3. Restrict helper execution to authenticated users.
revoke all on function public.is_group_member(uuid, uuid)
    from public, anon;

revoke all on function public.is_group_admin(uuid, uuid)
    from public, anon;

grant execute on function public.is_group_member(uuid, uuid)
    to authenticated;

grant execute on function public.is_group_admin(uuid, uuid)
    to authenticated;


-- 4. Replace the group membership SELECT policy.
-- Public-group membership rows are visible to authenticated users.
-- Private-group membership rows are visible only to members/owner.
drop policy if exists group_members_select_member
    on public.group_members;

create policy group_members_select_member
    on public.group_members
    for select
    to authenticated
    using (
        exists (
            select 1
            from public.groups g
            where g.id = group_members.group_id
              and (
                  not g.is_private
                  or public.is_group_member(
                      g.id,
                      (select auth.uid())
                  )
                  or g.owner_id = (select auth.uid())
              )
        )
    );


-- 5. Replace the group visibility policy.
-- Owners and members can see their groups.
-- Public groups are discoverable.
-- Private groups appear in discovery only when show_in_search is true.
drop policy if exists groups_select_member
    on public.groups;

create policy groups_select_member
    on public.groups
    for select
    to authenticated
    using (
        owner_id = (select auth.uid())
        or public.is_group_member(
            id,
            (select auth.uid())
        )
        or not is_private
        or show_in_search
    );

commit;
