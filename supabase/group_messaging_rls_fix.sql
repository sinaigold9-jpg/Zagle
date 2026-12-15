-- Zajel Group Messaging - RLS Recursion Fix
-- File: supabase/group_messaging_rls_fix.sql
--
-- Fixes recursive group_members policies using SECURITY DEFINER
-- helper functions. Does not modify rooms or communities.

begin;

-- 1. Safe helper: check membership without recursively invoking
-- the group_members SELECT policy.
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
    select exists (
        select 1
        from public.group_members gm
        where gm.group_id = p_group_id
          and gm.user_id = p_user_id
    );
$$;

-- 2. Safe helper: check whether a user is owner/admin.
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
    select exists (
        select 1
        from public.group_members gm
        where gm.group_id = p_group_id
          and gm.user_id = p_user_id
          and gm.role in ('owner', 'admin')
    )
    or exists (
        select 1
        from public.groups g
        where g.id = p_group_id
          and g.owner_id = p_user_id
    );
$$;

revoke all on function public.is_group_member(uuid, uuid)
    from public, anon;
revoke all on function public.is_group_admin(uuid, uuid)
    from public, anon;

grant execute on function public.is_group_member(uuid, uuid)
    to authenticated;
grant execute on function public.is_group_admin(uuid, uuid)
    to authenticated;

-- 3. Replace the recursive group membership SELECT policy.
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
                  or public.is_group_member(g.id, (select auth.uid()))
                  or g.owner_id = (select auth.uid())
              )
        )
    );

-- 4. Replace group visibility policy.
-- Private groups are visible only to members/owner, except that
-- a private group explicitly marked show_in_search may be discoverable.
drop policy if exists groups_select_member
    on public.groups;

create policy groups_select_member
    on public.groups
    for select
    to authenticated
    using (
        owner_id = (select auth.uid())
        or public.is_group_member(id, (select auth.uid()))
        or not is_private
        or show_in_search
    );

commit;
