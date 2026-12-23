-- Zajel: per-viewer conversation info, public profile, channel membership.
-- Safe to re-run.
begin;

create or replace function public.my_conversation_directory()
returns table (
    conversation_id uuid,
    is_group boolean,
    group_id uuid,
    peer_id uuid,
    peer_name text,
    peer_avatar text
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        c.id,
        (g.id is not null or c.is_direct is false),
        g.id,
        p.id,
        coalesce(
            nullif(btrim(p.display_name), ''),
            nullif(btrim(concat_ws(' ', p.first_name, p.last_name)), ''),
            nullif(btrim(p.username), '')
        ),
        case when p.is_discoverable then p.avatar_url end
    from public.conversation_members me
    join public.conversations c on c.id = me.conversation_id
    left join public.groups g on g.conversation_id = c.id
    left join lateral (
        select cm.user_id
        from public.conversation_members cm
        where c.is_direct
          and g.id is null
          and cm.conversation_id = c.id
          and cm.user_id <> me.user_id
        limit 1
    ) other on true
    left join public.profiles p on p.id = other.user_id
    where me.user_id = auth.uid();
$$;

-- Email and phone are never returned.
create or replace function public.get_public_profile(p_user_id uuid)
returns table (
    display_name text,
    username text,
    bio text,
    avatar_url text
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        coalesce(
            nullif(btrim(p.display_name), ''),
            nullif(btrim(concat_ws(' ', p.first_name, p.last_name)), '')
        ),
        case when p.is_discoverable then p.username end,
        case when p.is_discoverable then p.bio end,
        case when p.is_discoverable then p.avatar_url end
    from public.profiles p
    where p.id = p_user_id
      and auth.uid() is not null
      and not exists (
          select 1 from public.user_blocks b
          where (b.blocker_id = auth.uid() and b.blocked_id = p.id)
             or (b.blocker_id = p.id and b.blocked_id = auth.uid())
      )
      and (
          p.is_discoverable
          or exists (
              select 1
              from public.conversation_members a
              join public.conversation_members b
                on b.conversation_id = a.conversation_id
              where a.user_id = auth.uid() and b.user_id = p.id
          )
      );
$$;

create or replace function public.my_channel_role(p_channel_id uuid)
returns text
language sql
stable
security definer
set search_path = ''
as $$
    select case
        when c.owner_id = auth.uid() then 'owner'
        else (
            select m.role from public.channel_members m
            where m.channel_id = c.id and m.user_id = auth.uid()
        )
    end
    from public.channels c
    where c.id = p_channel_id;
$$;

create or replace function public.leave_channel(p_channel_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'Authentication required';
    end if;

    if exists (
        select 1 from public.channels c
        where c.id = p_channel_id and c.owner_id = auth.uid()
    ) then
        raise exception 'owner_cannot_leave';
    end if;

    delete from public.channel_members
    where channel_id = p_channel_id and user_id = auth.uid();
end;
$$;

drop policy if exists channel_members_select_own on public.channel_members;
create policy channel_members_select_own on public.channel_members
    for select to authenticated
    using (user_id = auth.uid());

-- Only the channel owner may grant a role other than subscriber.
drop policy if exists "channel_members_self_or_owner" on public.channel_members;
create policy "channel_members_self_or_owner" on public.channel_members
    for insert to authenticated
    with check (
        (user_id = auth.uid() and role = 'subscriber')
        or exists (
            select 1 from public.channels c
            where c.id = channel_id and c.owner_id = auth.uid()
        )
    );

revoke all on function public.my_conversation_directory() from public, anon;
revoke all on function public.get_public_profile(uuid) from public, anon;
revoke all on function public.my_channel_role(uuid) from public, anon;
revoke all on function public.leave_channel(uuid) from public, anon;

grant execute on function public.my_conversation_directory() to authenticated;
grant execute on function public.get_public_profile(uuid) to authenticated;
grant execute on function public.my_channel_role(uuid) to authenticated;
grant execute on function public.leave_channel(uuid) to authenticated;

commit;

notify pgrst, 'reload schema';
