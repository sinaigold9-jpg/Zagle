-- Zajel: persistent group settings and invitations without friendship checks.
-- Requires the existing group messaging schema.
-- Safe to re-run.

begin;

alter table public.groups
  add column if not exists members_can_invite boolean not null default false;

alter table public.groups
  add column if not exists members_can_edit_info boolean not null default false;


-- =========================================================
-- Get group settings: owner and group members
-- =========================================================

create or replace function public.get_group_settings(
  p_group_id uuid
)
returns table (
  group_id uuid,
  title text,
  description text,
  is_private boolean,
  admin_only_messages boolean,
  members_can_invite boolean,
  members_can_edit_info boolean
)
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  if p_group_id is null then
    raise exception 'Group ID is required';
  end if;

  if not exists (
    select 1
    from public.groups g
    where g.id = p_group_id
      and g.owner_id = auth.uid()
  )
  and not exists (
    select 1
    from public.group_members gm
    where gm.group_id = p_group_id
      and gm.user_id = auth.uid()
  ) then
    raise exception 'You are not a member of this group';
  end if;

  return query
  select
    g.id,
    g.title,
    g.description,
    g.is_private,
    g.admin_only_messages,
    g.members_can_invite,
    g.members_can_edit_info
  from public.groups g
  where g.id = p_group_id;
end;
$$;


-- =========================================================
-- Update group settings: owner and administrators
-- =========================================================

create or replace function public.update_group_settings(
  p_group_id uuid,
  p_is_private boolean,
  p_admin_only_messages boolean,
  p_members_can_invite boolean,
  p_members_can_edit_info boolean
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  if p_group_id is null
     or p_is_private is null
     or p_admin_only_messages is null
     or p_members_can_invite is null
     or p_members_can_edit_info is null then
    raise exception 'All group settings are required';
  end if;

  perform 1
  from public.groups g
  where g.id = p_group_id
    and (
      g.owner_id = v_user_id
      or exists (
        select 1
        from public.group_members gm
        where gm.group_id = g.id
          and gm.user_id = v_user_id
          and gm.role = 'admin'
      )
    )
  for update;

  if not found then
    raise exception
      'Only the group owner or an administrator can change settings';
  end if;

  update public.groups
  set
    is_private = p_is_private,
    admin_only_messages = p_admin_only_messages,
    members_can_invite = p_members_can_invite,
    members_can_edit_info = p_members_can_edit_info
  where id = p_group_id;

  return p_group_id;
end;
$$;


-- =========================================================
-- Update group description: owner and administrators
-- Description may be empty or contain up to 2000 characters.
-- =========================================================

create or replace function public.update_group_description(
  p_group_id uuid,
  p_description text
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  if p_group_id is null then
    raise exception 'Group ID is required';
  end if;

  if p_description is not null
     and pg_catalog.char_length(p_description) > 2000 then
    raise exception 'نبذة المجموعة طويلة جدًا. الحد الأقصى 2000 حرف. اختصرها ثم حاول مرة أخرى.';
  end if;

  perform 1
  from public.groups g
  where g.id = p_group_id
    and (
      g.owner_id = v_user_id
      or exists (
        select 1
        from public.group_members gm
        where gm.group_id = p_group_id
          and gm.user_id = v_user_id
          and gm.role = 'admin'
      )
    )
  for update;

  if not found then
    raise exception
      'Only the group owner or an administrator can edit the description';
  end if;

  update public.groups
  set description = nullif(
    pg_catalog.btrim(p_description),
    ''
  )
  where id = p_group_id;

  return p_group_id;
end;
$$;


-- =========================================================
-- Add a group member: owner, administrators, or members
-- when members_can_invite is enabled.
-- =========================================================

create or replace function public.add_group_member(
  p_group_id uuid,
  p_member_user_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
  v_owner_id uuid;
  v_conversation_id uuid;
  v_members_can_invite boolean;
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;

  if p_group_id is null or p_member_user_id is null then
    raise exception 'Group ID and member ID are required';
  end if;

  if p_member_user_id = v_user_id then
    raise exception 'You cannot invite yourself';
  end if;

  select
    g.owner_id,
    g.conversation_id,
    g.members_can_invite
  into
    v_owner_id,
    v_conversation_id,
    v_members_can_invite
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
     )
     and not (
       coalesce(v_members_can_invite, false)
       and exists (
         select 1
         from public.group_members gm
         where gm.group_id = p_group_id
           and gm.user_id = v_user_id
       )
     ) then
    raise exception 'You do not have permission to invite members';
  end if;

  if v_conversation_id is null then
    raise exception 'Group conversation is not configured';
  end if;

  if not exists (
    select 1
    from public.profiles p
    where p.id = p_member_user_id
  ) then
    raise exception 'User not found';
  end if;

  if exists (
    select 1
    from public.user_blocks b
    where (
      b.blocker_id = v_user_id
      and b.blocked_id = p_member_user_id
    )
    or (
      b.blocker_id = p_member_user_id
      and b.blocked_id = v_user_id
    )
  ) then
    raise exception 'Cannot invite a blocked account';
  end if;

  if exists (
    select 1
    from public.group_members gm
    join public.user_blocks b
      on (
        b.blocker_id = p_member_user_id
        and b.blocked_id = gm.user_id
      )
      or (
        b.blocker_id = gm.user_id
        and b.blocked_id = p_member_user_id
      )
    where gm.group_id = p_group_id
  ) then
    raise exception
      'This invitation conflicts with a block involving a group member';
  end if;

  if exists (
    select 1
    from public.privacy_settings ps
    where ps.user_id = p_member_user_id
      and ps.allow_group_invites = false
  ) then
    raise exception 'user_disallows_group_invites';
  end if;

  insert into public.group_members (
    group_id,
    user_id,
    role
  )
  values (
    p_group_id,
    p_member_user_id,
    'member'
  )
  on conflict (group_id, user_id) do nothing;

  insert into public.conversation_members (
    conversation_id,
    user_id,
    role
  )
  values (
    v_conversation_id,
    p_member_user_id,
    'member'
  )
  on conflict (conversation_id, user_id) do nothing;

  return p_group_id;
end;
$$;


-- =========================================================
-- Permissions
-- =========================================================

revoke all on function public.update_group_description(
  uuid, text
) from public, anon;

grant execute on function public.update_group_description(
  uuid, text
) to authenticated;


revoke all on function public.get_group_settings(uuid)
from public, anon;

revoke all on function public.update_group_settings(
  uuid, boolean, boolean, boolean, boolean
) from public, anon;

revoke all on function public.add_group_member(uuid, uuid)
from public, anon;


grant execute on function public.get_group_settings(uuid)
to authenticated;

grant execute on function public.update_group_settings(
  uuid, boolean, boolean, boolean, boolean
) to authenticated;

grant execute on function public.add_group_member(uuid, uuid)
to authenticated;

commit;
