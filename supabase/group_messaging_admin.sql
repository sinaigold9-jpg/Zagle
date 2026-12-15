-- Zajel Group Messaging - Administration
-- File: supabase/group_messaging_admin.sql
--
-- Requires:
--   group_messaging_schema.sql
--   group_messaging_create.sql
--   group_messaging_membership.sql
--   group_messaging_security.sql
--   group_messaging_rls_fix.sql
--
-- All membership changes are performed atomically through RPCs.

begin;

-- 1. Owner changes a member's role.
-- Only "member" and "admin" can be assigned here.
-- Ownership must be transferred using transfer_group_ownership.

create or replace function public.set_group_member_role(
    p_group_id uuid,
    p_target_user_id uuid,
    p_new_role text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_owner_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null
       or p_target_user_id is null
       or p_new_role not in ('member', 'admin') then
        raise exception 'Invalid group, member, or role';
    end if;

    select g.owner_id
      into v_owner_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_owner_id <> v_user_id then
        raise exception 'Only the group owner can change administrator roles';
    end if;

    if p_target_user_id = v_owner_id then
        raise exception 'Transfer ownership instead of changing the owner role';
    end if;

    update public.group_members
    set role = p_new_role
    where group_id = p_group_id
      and user_id = p_target_user_id;

    if not found then
        raise exception 'Target user is not a group member';
    end if;

    update public.conversation_members cm
    set role = p_new_role
    from public.groups g
    where g.id = p_group_id
      and cm.conversation_id = g.conversation_id
      and cm.user_id = p_target_user_id;

    return p_group_id;
end;
$$;


-- 2. Transfer ownership to an existing group member.
-- Both membership tables and the group owner are updated together.

create or replace function public.transfer_group_ownership(
    p_group_id uuid,
    p_new_owner_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_owner_id uuid;
    v_conversation_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null
       or p_new_owner_id is null
       or p_new_owner_id = v_user_id then
        raise exception 'Invalid new owner';
    end if;

    select g.owner_id, g.conversation_id
      into v_owner_id, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_owner_id <> v_user_id then
        raise exception 'Only the current owner can transfer ownership';
    end if;

    if not exists (
        select 1
        from public.group_members gm
        where gm.group_id = p_group_id
          and gm.user_id = p_new_owner_id
    ) then
        raise exception 'New owner must already be a group member';
    end if;

    if v_conversation_id is null then
        raise exception 'Group conversation is not configured';
    end if;

    update public.groups
    set owner_id = p_new_owner_id
    where id = p_group_id;

    update public.group_members
    set role = case
        when user_id = p_new_owner_id then 'owner'
        when user_id = v_user_id then 'admin'
        else role
    end
    where group_id = p_group_id
      and user_id in (v_user_id, p_new_owner_id);

    update public.conversation_members
    set role = case
        when user_id = p_new_owner_id then 'owner'
        when user_id = v_user_id then 'admin'
        else role
    end
    where conversation_id = v_conversation_id
      and user_id in (v_user_id, p_new_owner_id);

    return p_group_id;
end;
$$;


-- 3. Remove a member.
-- Owners can remove members and admins.
-- Admins can remove regular members only.
-- The owner cannot be removed through this function.

create or replace function public.remove_group_member(
    p_group_id uuid,
    p_target_user_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_owner_id uuid;
    v_conversation_id uuid;
    v_target_role text;
    v_actor_role text;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null
       or p_target_user_id is null then
        raise exception 'Group and target member are required';
    end if;

    select g.owner_id, g.conversation_id
      into v_owner_id, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if p_target_user_id = v_owner_id then
        raise exception 'The owner cannot be removed; transfer ownership first';
    end if;

    select gm.role
      into v_actor_role
    from public.group_members gm
    where gm.group_id = p_group_id
      and gm.user_id = v_user_id;

    if v_owner_id <> v_user_id
       and v_actor_role <> 'admin' then
        raise exception 'Only the owner or an administrator can remove members';
    end if;

    select gm.role
      into v_target_role
    from public.group_members gm
    where gm.group_id = p_group_id
      and gm.user_id = p_target_user_id;

    if not found then
        raise exception 'Target user is not a group member';
    end if;

    if v_owner_id <> v_user_id
       and v_target_role <> 'member' then
        raise exception 'Administrators can remove regular members only';
    end if;

    delete from public.group_members
    where group_id = p_group_id
      and user_id = p_target_user_id;

    if v_conversation_id is not null then
        delete from public.conversation_members
        where conversation_id = v_conversation_id
          and user_id = p_target_user_id;
    end if;

    return p_group_id;
end;
$$;


-- 4. Leave a group.
-- The current owner must transfer ownership before leaving.

create or replace function public.leave_group(
    p_group_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_owner_id uuid;
    v_conversation_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null then
        raise exception 'Group ID is required';
    end if;

    select g.owner_id, g.conversation_id
      into v_owner_id, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_owner_id = v_user_id then
        raise exception 'Transfer ownership before leaving the group';
    end if;

    delete from public.group_members
    where group_id = p_group_id
      and user_id = v_user_id;

    if not found then
        raise exception 'You are not a member of this group';
    end if;

    if v_conversation_id is not null then
        delete from public.conversation_members
        where conversation_id = v_conversation_id
          and user_id = v_user_id;
    end if;

    return p_group_id;
end;
$$;


-- 5. Only authenticated users may call these functions.

revoke all on function public.set_group_member_role(uuid, uuid, text)
    from public, anon;
revoke all on function public.transfer_group_ownership(uuid, uuid)
    from public, anon;
revoke all on function public.remove_group_member(uuid, uuid)
    from public, anon;
revoke all on function public.leave_group(uuid)
    from public, anon;

grant execute on function public.set_group_member_role(uuid, uuid, text)
    to authenticated;
grant execute on function public.transfer_group_ownership(uuid, uuid)
    to authenticated;
grant execute on function public.remove_group_member(uuid, uuid)
    to authenticated;
grant execute on function public.leave_group(uuid)
    to authenticated;

commit;
