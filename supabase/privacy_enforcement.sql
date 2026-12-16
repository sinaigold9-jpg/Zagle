-- Zajel: server-side enforcement of privacy settings.
-- File: supabase/privacy_enforcement.sql
-- Run after phase15_phase18.sql, friend_requests.sql,
-- 20261211_conversation_read_state.sql and group_messaging_*.sql.
-- Safe to re-run.

begin;

-- 1. profile_visible controls discoverability in search.
-- The existing search already filters on profiles.is_discoverable,
-- so the setting is copied to that column by the database itself.
create or replace function public.sync_profile_visibility()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.profiles
    set is_discoverable = new.profile_visible
    where id = new.user_id
      and is_discoverable is distinct from new.profile_visible;

    return new;
end;
$$;

drop trigger if exists sync_profile_visibility_trigger
    on public.privacy_settings;

create trigger sync_profile_visibility_trigger
    after insert or update of profile_visible
    on public.privacy_settings
    for each row
    execute function public.sync_profile_visibility();

revoke all on function public.sync_profile_visibility()
    from public, anon, authenticated;

-- Apply the settings that were already saved.
update public.profiles p
set is_discoverable = ps.profile_visible
from public.privacy_settings ps
where ps.user_id = p.id
  and p.is_discoverable is distinct from ps.profile_visible;


-- 2. A hidden profile stays visible to accepted friends
-- (name and picture), like WhatsApp / Telegram.
drop policy if exists profiles_select_friends
    on public.profiles;

create policy profiles_select_friends
    on public.profiles
    for select
    to authenticated
    using (
        exists (
            select 1
            from public.friend_requests fr
            where fr.status = 'accepted'
              and (
                  (fr.sender_id = (select auth.uid())
                   and fr.receiver_id = profiles.id)
                  or
                  (fr.receiver_id = (select auth.uid())
                   and fr.sender_id = profiles.id)
              )
        )
    );


-- 3. Read receipts.
-- mark_conversation_read still records each user's own position.
-- Other members can only learn it through this function, which
-- hides users who turned receipts off, and returns nothing to a
-- caller who turned them off (the rule is mutual).
create or replace function public.get_conversation_read_receipts(
    p_conversation_id uuid
)
returns table (
    reader_id uuid,
    read_at timestamptz
)
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'authentication_required';
    end if;

    if not exists (
        select 1
        from public.conversation_members cm
        where cm.conversation_id = p_conversation_id
          and cm.user_id = v_user_id
    ) then
        raise exception 'conversation_access_denied';
    end if;

    if not coalesce((
        select ps.read_receipts
        from public.privacy_settings ps
        where ps.user_id = v_user_id
    ), true) then
        return;
    end if;

    return query
    select r.user_id, r.last_read_at
    from public.conversation_reads r
    where r.conversation_id = p_conversation_id
      and r.user_id <> v_user_id
      and coalesce((
          select ps.read_receipts
          from public.privacy_settings ps
          where ps.user_id = r.user_id
      ), true);
end;
$$;

revoke all on function public.get_conversation_read_receipts(uuid)
    from public, anon;

grant execute on function public.get_conversation_read_receipts(uuid)
    to authenticated;


-- 4. allow_group_invites.
-- Nobody can add a user to a group (including through
-- create_group_with_conversation) if that user turned invites off.
-- Joining by yourself, and approved join requests, are not affected.
create or replace function public.enforce_group_invite_privacy()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_actor uuid;
begin
    v_actor := auth.uid();

    if v_actor is null
       or new.user_id = v_actor
       or new.role is distinct from 'member' then
        return new;
    end if;

    if exists (
        select 1
        from public.group_join_requests r
        where r.group_id = new.group_id
          and r.user_id = new.user_id
          and r.status = 'approved'
    ) then
        return new;
    end if;

    if exists (
        select 1
        from public.privacy_settings ps
        where ps.user_id = new.user_id
          and ps.allow_group_invites = false
    ) then
        raise exception 'user_disallows_group_invites';
    end if;

    return new;
end;
$$;

drop trigger if exists enforce_group_invite_privacy_trigger
    on public.group_members;

create trigger enforce_group_invite_privacy_trigger
    before insert on public.group_members
    for each row
    execute function public.enforce_group_invite_privacy();

revoke all on function public.enforce_group_invite_privacy()
    from public, anon, authenticated;

commit;
