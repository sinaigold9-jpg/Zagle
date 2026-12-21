begin;

alter table channels
  add column if not exists avatar_url text,
  add column if not exists updated_at timestamptz default now();

alter table channel_members
  add column if not exists updated_at timestamptz default now();

alter table channel_members
  drop constraint if exists channel_members_role_check,
  add constraint channel_members_role_check
    check (role in ('owner', 'admin', 'subscriber'));

alter table channel_posts
  add column if not exists post_type text not null default 'text'
    check (post_type in ('text', 'media', 'file', 'poll')),
  add column if not exists pinned_at timestamptz,
  add column if not exists updated_at timestamptz default now();

create table if not exists channel_post_attachments (
  id uuid primary key default uuid_generate_v4(),
  post_id uuid not null references channel_posts(id) on delete cascade,
  channel_id uuid not null references channels(id) on delete cascade,
  media_id text not null,
  name text not null,
  mime_type text,
  size_bytes bigint not null default 0 check (size_bytes >= 0),
  created_at timestamptz default now(),
  unique(post_id, media_id)
);

create table if not exists channel_polls (
  id uuid primary key default uuid_generate_v4(),
  post_id uuid not null unique references channel_posts(id) on delete cascade,
  channel_id uuid not null references channels(id) on delete cascade,
  question text not null check (char_length(question) between 1 and 500),
  allow_change boolean not null default false,
  ends_at timestamptz,
  created_at timestamptz default now()
);

create table if not exists channel_poll_options (
  id uuid primary key default uuid_generate_v4(),
  poll_id uuid not null references channel_polls(id) on delete cascade,
  text text not null check (char_length(text) between 1 and 200),
  position integer not null default 0,
  unique(poll_id, position)
);

create table if not exists channel_poll_votes (
  id uuid primary key default uuid_generate_v4(),
  poll_id uuid not null references channel_polls(id) on delete cascade,
  option_id uuid not null references channel_poll_options(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz default now(),
  unique(poll_id, user_id)
);

create table if not exists channel_post_reactions (
  id uuid primary key default uuid_generate_v4(),
  post_id uuid not null references channel_posts(id) on delete cascade,
  channel_id uuid not null references channels(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  emoji text not null check (emoji in ('👍','❤️','😂','😮','😢','🎉')),
  created_at timestamptz default now(),
  unique(post_id, user_id, emoji)
);

alter table channel_invites
  add column if not exists revoked_at timestamptz;

create index if not exists idx_channel_posts_pinned
  on channel_posts(channel_id, pinned_at desc nulls last, created_at desc);
create index if not exists idx_channel_attachments_post
  on channel_post_attachments(post_id);
create index if not exists idx_channel_poll_votes_poll
  on channel_poll_votes(poll_id);
create index if not exists idx_channel_reactions_post
  on channel_post_reactions(post_id);
create index if not exists idx_channel_invites_token
  on channel_invites(token)
  where used_at is null and revoked_at is null;

alter table channel_post_attachments enable row level security;
alter table channel_polls enable row level security;
alter table channel_poll_options enable row level security;
alter table channel_poll_votes enable row level security;
alter table channel_post_reactions enable row level security;

create or replace function channel_can_view(p_channel_id uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from channels c
    where c.id = p_channel_id
      and (
        not c.is_private
        or c.owner_id = auth.uid()
        or exists (
          select 1 from channel_members m
          where m.channel_id = c.id and m.user_id = auth.uid()
        )
      )
  );
$$;

create or replace function channel_can_publish(p_channel_id uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from channel_members m
    join channels c on c.id = m.channel_id
    where m.channel_id = p_channel_id
      and m.user_id = auth.uid()
      and m.role in ('owner', 'admin')
  );
$$;

create or replace function channel_can_manage(p_channel_id uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from channel_members m
    where m.channel_id = p_channel_id
      and m.user_id = auth.uid()
      and m.role = 'owner'
  );
$$;

drop policy if exists "channel_posts_visible" on channel_posts;
create policy "channel_posts_visible" on channel_posts
  for select using (channel_can_view(channel_id));

drop policy if exists "channel_posts_owner" on channel_posts;
create policy "channel_posts_owner" on channel_posts
  for insert with check (
    author_id = auth.uid()
    and channel_can_publish(channel_id)
  );

drop policy if exists "channel_posts_update" on channel_posts;
create policy "channel_posts_update" on channel_posts
  for update using (
    author_id = auth.uid() or channel_can_manage(channel_id)
  ) with check (
    author_id = auth.uid() or channel_can_manage(channel_id)
  );

drop policy if exists "channel_posts_delete" on channel_posts;
create policy "channel_posts_delete" on channel_posts
  for delete using (
    author_id = auth.uid() or channel_can_manage(channel_id)
  );

drop policy if exists "channel_members_self_or_owner" on channel_members;
create policy "channel_members_self_or_owner" on channel_members
  for insert with check (
    (
      user_id = auth.uid()
      and exists (
        select 1 from channels c
        where c.id = channel_id and not c.is_private
      )
    )
    or exists (
      select 1 from channels c
      where c.id = channel_id and c.owner_id = auth.uid()
        and channel_members.role <> 'owner'
    )
  );

drop policy if exists "channel_members_delete_self_or_owner" on channel_members;
create policy "channel_members_delete_self_or_owner" on channel_members
  for delete using (
    (
      user_id = auth.uid()
      and role <> 'owner'
    )
    or exists (
      select 1 from channels c
      where c.id = channel_id and c.owner_id = auth.uid()
    )
  );

drop policy if exists "channel_members_owner_update" on channel_members;
create policy "channel_members_owner_update" on channel_members
  for update using (
    exists (
      select 1 from channels c
      where c.id = channel_id and c.owner_id = auth.uid()
    )
  ) with check (
    exists (
      select 1 from channels c
      where c.id = channel_id and c.owner_id = auth.uid()
    )
  );

drop policy if exists "channel_attachments_view" on channel_post_attachments;
create policy "channel_attachments_view" on channel_post_attachments
  for select using (channel_can_view(channel_id));

drop policy if exists "channel_attachments_insert" on channel_post_attachments;
create policy "channel_attachments_insert" on channel_post_attachments
  for insert with check (
    channel_can_publish(channel_id)
    and exists (
      select 1 from channel_posts p
      where p.id = post_id
        and p.channel_id = channel_post_attachments.channel_id
    )
  );

drop policy if exists "channel_polls_view" on channel_polls;
create policy "channel_polls_view" on channel_polls
  for select using (channel_can_view(channel_id));

drop policy if exists "channel_polls_insert" on channel_polls;
create policy "channel_polls_insert" on channel_polls
  for insert with check (
    channel_can_publish(channel_id)
    and exists (
      select 1 from channel_posts p
      where p.id = post_id and p.channel_id = channel_polls.channel_id
    )
  );

drop policy if exists "channel_poll_options_view" on channel_poll_options;
create policy "channel_poll_options_view" on channel_poll_options
  for select using (exists (
    select 1 from channel_polls p
    where p.id = poll_id and channel_can_view(p.channel_id)
  ));

drop policy if exists "channel_poll_options_insert" on channel_poll_options;
create policy "channel_poll_options_insert" on channel_poll_options
  for insert with check (exists (
    select 1 from channel_polls p
    where p.id = poll_id and channel_can_publish(p.channel_id)
  ));

drop policy if exists "channel_poll_votes_view" on channel_poll_votes;
create policy "channel_poll_votes_view" on channel_poll_votes
  for select using (exists (
    select 1 from channel_polls p
    where p.id = poll_id and channel_can_view(p.channel_id)
  ));

drop policy if exists "channel_poll_votes_self" on channel_poll_votes;
create policy "channel_poll_votes_self" on channel_poll_votes
  for insert with check (
    user_id = auth.uid()
    and exists (
      select 1 from channel_polls p
      where p.id = poll_id
        and channel_can_view(p.channel_id)
        and (p.ends_at is null or p.ends_at > now())
    )
  );

drop policy if exists "channel_poll_votes_change" on channel_poll_votes;
create policy "channel_poll_votes_change" on channel_poll_votes
  for update using (
    user_id = auth.uid()
  ) with check (
    user_id = auth.uid()
    and exists (
      select 1 from channel_polls p
      where p.id = poll_id
        and p.allow_change
        and channel_can_view(p.channel_id)
        and (p.ends_at is null or p.ends_at > now())
    )
  );

drop policy if exists "channel_reactions_view" on channel_post_reactions;
create policy "channel_reactions_view" on channel_post_reactions
  for select using (channel_can_view(channel_id));

drop policy if exists "channel_reactions_self" on channel_post_reactions;
create policy "channel_reactions_self" on channel_post_reactions
  for all using (user_id = auth.uid())
  with check (user_id = auth.uid() and channel_can_view(channel_id));

create or replace function create_channel(
  p_title text,
  p_description text default '',
  p_is_private boolean default false
)
returns channels language plpgsql security definer set search_path = public as $$
declare
  v_channel channels%rowtype;
begin
  if auth.uid() is null then
    raise exception 'authentication required';
  end if;
  if char_length(btrim(p_title)) < 2 or char_length(p_title) > 80 then
    raise exception 'invalid channel name';
  end if;
  if char_length(coalesce(p_description,'')) > 500 then
    raise exception 'invalid channel description';
  end if;

  insert into channels(title, description, owner_id, is_private)
  values (btrim(p_title), btrim(coalesce(p_description,'')), auth.uid(), p_is_private)
  returning * into v_channel;

  insert into channel_members(channel_id, user_id, role)
  values (v_channel.id, auth.uid(), 'owner')
  on conflict (channel_id, user_id) do update set role = 'owner';

  return v_channel;
end;
$$;

grant execute on function create_channel(text, text, boolean) to authenticated;
grant execute on function channel_can_view(uuid) to authenticated;
grant execute on function channel_can_publish(uuid) to authenticated;
grant execute on function channel_can_manage(uuid) to authenticated;

create or replace function follow_channel(p_channel_id uuid)
returns channel_members language plpgsql security definer set search_path = public as $$
declare
  v_member channel_members%rowtype;
  v_channel channels%rowtype;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  select * into v_channel from channels where id = p_channel_id;
  if v_channel.id is null then raise exception 'channel not found'; end if;
  if v_channel.is_private then raise exception 'channel requires invitation'; end if;

  insert into channel_members(channel_id, user_id, role)
  values (p_channel_id, auth.uid(), 'subscriber')
  on conflict (channel_id, user_id) do nothing
  returning * into v_member;

  if v_member.id is null then
    select * into v_member
    from channel_members
    where channel_id = p_channel_id and user_id = auth.uid();
  end if;

  return v_member;
end;
$$;

create or replace function unfollow_channel(p_channel_id uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_role text;
begin
  select role into v_role
  from channel_members
  where channel_id = p_channel_id and user_id = auth.uid();
  if v_role = 'owner' then raise exception 'owner cannot leave owned channel'; end if;
  delete from channel_members
  where channel_id = p_channel_id and user_id = auth.uid();
end;
$$;

create or replace function redeem_channel_invite(p_token text)
returns channels language plpgsql security definer set search_path = public as $$
declare
  v_invite channel_invites%rowtype;
  v_channel channels%rowtype;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  select * into v_invite
  from channel_invites
  where token = p_token
    and used_at is null
    and revoked_at is null
    and (expires_at is null or expires_at > now());
  if v_invite.id is null then raise exception 'invite invalid or expired'; end if;

  select * into v_channel from channels where id = v_invite.channel_id;
  insert into channel_members(channel_id, user_id, role)
  values (v_invite.channel_id, auth.uid(), 'subscriber')
  on conflict (channel_id, user_id) do nothing;
  update channel_invites
  set used_at = now()
  where id = v_invite.id;
  return v_channel;
end;
$$;

create or replace function create_channel_invite(p_channel_id uuid, p_expires_at timestamptz default null)
returns text language plpgsql security definer set search_path = public as $$
declare v_token text; v_private boolean;
begin
  if not channel_can_manage(p_channel_id) then raise exception 'not authorized'; end if;
  select is_private into v_private from channels where id = p_channel_id;
  if not coalesce(v_private, false) then raise exception 'invites are only for private channels'; end if;
  insert into channel_invites(channel_id, token, created_by, expires_at)
  values (p_channel_id, encode(gen_random_bytes(18), 'hex'), auth.uid(), p_expires_at)
  returning token into v_token;
  return v_token;
end;
$$;

create or replace function revoke_channel_invite(p_channel_id uuid, p_token text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not channel_can_manage(p_channel_id) then raise exception 'not authorized'; end if;
  update channel_invites
  set revoked_at = now()
  where channel_id = p_channel_id and token = p_token;
end;
$$;

create or replace function set_channel_pinned(p_post_id uuid, p_pinned boolean)
returns channel_posts language plpgsql security definer set search_path = public as $$
declare v_post channel_posts%rowtype;
begin
  select * into v_post from channel_posts where id = p_post_id;
  if v_post.id is null then raise exception 'post not found'; end if;
  if not channel_can_publish(v_post.channel_id) then raise exception 'not authorized'; end if;
  update channel_posts
  set pinned_at = case when p_pinned then coalesce(pinned_at, now()) else null end,
      updated_at = now()
  where id = p_post_id
  returning * into v_post;
  return v_post;
end;
$$;

create or replace function set_channel_member_role(
  p_channel_id uuid,
  p_user_id uuid,
  p_role text
)
returns channel_members language plpgsql security definer set search_path = public as $$
declare v_member channel_members%rowtype;
begin
  if not channel_can_manage(p_channel_id) then raise exception 'not authorized'; end if;
  if p_role not in ('admin', 'subscriber') then raise exception 'invalid role'; end if;
  if p_user_id = auth.uid() then raise exception 'cannot change owner role'; end if;
  update channel_members
  set role = p_role, updated_at = now()
  where channel_id = p_channel_id and user_id = p_user_id
  returning * into v_member;
  if v_member.id is null then raise exception 'membership not found'; end if;
  return v_member;
end;
$$;

grant execute on function follow_channel(uuid) to authenticated;
grant execute on function unfollow_channel(uuid) to authenticated;
grant execute on function redeem_channel_invite(text) to authenticated;
grant execute on function create_channel_invite(uuid, timestamptz) to authenticated;
grant execute on function revoke_channel_invite(uuid, text) to authenticated;
grant execute on function set_channel_pinned(uuid, boolean) to authenticated;
grant execute on function set_channel_member_role(uuid, uuid, text) to authenticated;

commit;
