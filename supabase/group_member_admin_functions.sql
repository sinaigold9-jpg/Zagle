-- Zagle: Secure Group Member Administration
-- File: supabase/group_member_admin_functions.sql
--
-- Requires the existing group messaging schema and membership tables.
-- Updates group_members and conversation_members atomically.

begin;

-- 1. Change a member's role.
-- Only the owner can promote members to admin or change an admin role.
-- The owner cannot be demoted through this function.

create or replace function public.manage_group_member_role(
    p_group_id uuid,
    p_member_user_id uuid,
    p_new_role text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $role$
declare
    v_user_id uuid;
    v_owner_id uuid;
    v_conversation_id uuid;
    v_current_role text;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null
       or p_member_user_id is null
       or p_new_role is null then
        raise exception 'Group, member, and new role are required';
    end if;

    if p_new_role not in ('member', 'admin') then
        raise exception 'The requested role is not allowed';
    end if;

    select g.owner_id, g.conversation_id
      into v_owner_id, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_owner_id is distinct from v_user_id
       and not exists (
            select 1
            from public.group_members gm
            where gm.group_id = p_group_id
              and gm.user_id = v_user_id
              and gm.role = 'admin'
       ) then
        raise exception
            'Only the owner or an administrator can manage members';
    end if;

    select gm.role
      into v_current_role
    from public.group_members gm
    where gm.group_id = p_group_id
      and gm.user_id = p_member_user_id
    for update;

    if not found then
        raise exception 'Group member not found';
    end if;

    if p_member_user_id = v_owner_id
       or v_current_role = 'owner' then
        raise exception 'The group owner role cannot be changed here';
    end if;


    -- Administrators may demote themselves only.
    -- They cannot promote themselves or change another
    -- administrator's role.
    if v_owner_id is distinct from v_user_id then
        if p_member_user_id = v_user_id
           and v_current_role = 'admin'
           and p_new_role = 'member' then
            -- Authorized self-demotion.
            null;
        elsif v_current_role <> 'member'
           or p_new_role <> 'member' then
            raise exception
                'Administrators can manage regular members only';
        end if;
    end if;


    update public.group_members
       set role = p_new_role
     where group_id = p_group_id
       and user_id = p_member_user_id;

    if v_conversation_id is not null then
        update public.conversation_members
           set role = p_new_role
         where conversation_id = v_conversation_id
           and user_id = p_member_user_id;
    end if;

    return p_group_id;
end;
$role$;


-- 2. Remove a member from the group and its conversation.
-- IMPORTANT: Keep p_target_user_id as the second parameter name.
-- The existing database function uses this name, and PostgreSQL
-- does not allow renaming its input parameter with CREATE OR REPLACE.
--
-- Administrators can remove regular members.
-- Only the owner can remove an administrator.
-- The owner and the acting user cannot be removed here.

create or replace function public.remove_group_member(
    p_group_id uuid,
    p_target_user_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $remove$
declare
    v_user_id uuid;
    v_owner_id uuid;
    v_conversation_id uuid;
    v_target_role text;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null or p_target_user_id is null then
        raise exception 'Group and member are required';
    end if;

    if p_target_user_id = v_user_id then
        raise exception
            'Use the leave-group action to remove yourself';
    end if;

    select g.owner_id, g.conversation_id
      into v_owner_id, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_owner_id is distinct from v_user_id
       and not exists (
            select 1
            from public.group_members gm
            where gm.group_id = p_group_id
              and gm.user_id = v_user_id
              and gm.role = 'admin'
       ) then
        raise exception
            'Only the owner or an administrator can remove members';
    end if;

    select gm.role
      into v_target_role
    from public.group_members gm
    where gm.group_id = p_group_id
      and gm.user_id = p_target_user_id
    for update;

    if not found then
        raise exception 'Group member not found';
    end if;

    if p_target_user_id = v_owner_id
       or v_target_role = 'owner' then
        raise exception 'The group owner cannot be removed';
    end if;

    if v_owner_id is distinct from v_user_id
       and v_target_role = 'admin' then
        raise exception
            'Only the group owner can remove an administrator';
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
$remove$;


-- 3. Restrict execution to authenticated users.

revoke all on function
    public.manage_group_member_role(uuid, uuid, text)
    from public, anon;

revoke all on function
    public.remove_group_member(uuid, uuid)
    from public, anon;

grant execute on function
    public.manage_group_member_role(uuid, uuid, text)
    to authenticated;

grant execute on function
    public.remove_group_member(uuid, uuid)
    to authenticated;

commit;
