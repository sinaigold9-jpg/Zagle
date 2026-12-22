-- Zagle: fix channel and community creation and listing.
-- Run after phase6_phase7.sql. Safe to re-run.

begin;

-- The app selects this column, but the table never had it.
alter table public.channels
  add column if not exists invite_token text;

-- Helper functions avoid recursion between RLS policies.
create or replace function public.zagle_is_channel_owner(p_id uuid)
returns boolean language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.channels c
    where c.id = p_id and c.owner_id = auth.uid()
  );
$$;

create or replace function public.zagle_is_channel_member(p_id uuid)
returns boolean language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.channel_members m
    where m.channel_id = p_id and m.user_id = auth.uid()
  );
$$;

create or replace function public.zagle_is_channel_public(p_id uuid)
returns boolean language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.channels c
    where c.id = p_id and coalesce(c.is_private, false) = false
  );
$$;

create or replace function public.zagle_is_community_owner(p_id uuid)
returns boolean language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.communities c
    where c.id = p_id and c.owner_id = auth.uid()
  );
$$;

create or replace function public.zagle_is_community_member(p_id uuid)
returns boolean language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.community_members m
    where m.community_id = p_id and m.user_id = auth.uid()
  );
$$;

-- Channels
drop policy if exists "channels_public_or_member" on public.channels;
create policy "channels_public_or_member" on public.channels
  for select to authenticated
  using (
    coalesce(is_private, false) = false
    or owner_id = auth.uid()
    or public.zagle_is_channel_member(id)
  );

drop policy if exists "channel_members_select" on public.channel_members;
create policy "channel_members_select" on public.channel_members
  for select to authenticated
  using (
    user_id = auth.uid()
    or public.zagle_is_channel_owner(channel_id)
  );

drop policy if exists "channel_members_self_or_owner" on public.channel_members;
create policy "channel_members_self_or_owner" on public.channel_members
  for insert to authenticated
  with check (
    (public.zagle_is_channel_owner(channel_id)
      and (user_id = auth.uid() or role <> 'owner'))
    or (user_id = auth.uid()
      and role = 'subscriber'
      and public.zagle_is_channel_public(channel_id))
  );

-- Communities
drop policy if exists "communities_member_select" on public.communities;
create policy "communities_member_select" on public.communities
  for select to authenticated
  using (
    owner_id = auth.uid()
    or public.zagle_is_community_member(id)
  );

drop policy if exists "community_members_select" on public.community_members;
create policy "community_members_select" on public.community_members
  for select to authenticated
  using (
    user_id = auth.uid()
    or public.zagle_is_community_owner(community_id)
  );

drop policy if exists "community_members_self" on public.community_members;
create policy "community_members_self" on public.community_members
  for insert to authenticated
  with check (public.zagle_is_community_owner(community_id));

-- Community links
drop policy if exists "community_groups_select" on public.community_groups;
create policy "community_groups_select" on public.community_groups
  for select to authenticated
  using (public.zagle_is_community_member(community_id));

drop policy if exists "community_groups_insert" on public.community_groups;
create policy "community_groups_insert" on public.community_groups
  for insert to authenticated
  with check (public.zagle_is_community_owner(community_id));

drop policy if exists "community_channels_select" on public.community_channels;
create policy "community_channels_select" on public.community_channels
  for select to authenticated
  using (public.zagle_is_community_member(community_id));

drop policy if exists "community_channels_insert" on public.community_channels;
create policy "community_channels_insert" on public.community_channels
  for insert to authenticated
  with check (public.zagle_is_community_owner(community_id));

grant select, insert on
  public.channels, public.channel_members, public.channel_posts,
  public.communities, public.community_members,
  public.community_groups, public.community_channels
  to authenticated;

-- Repair rows left behind by earlier failed attempts.
insert into public.channel_members (channel_id, user_id, role)
select c.id, c.owner_id, 'owner'
from public.channels c
where c.owner_id is not null
on conflict (channel_id, user_id) do nothing;

insert into public.community_members (community_id, user_id, role)
select c.id, c.owner_id, 'owner'
from public.communities c
where c.owner_id is not null
on conflict (community_id, user_id) do nothing;

commit;

notify pgrst, 'reload schema';
