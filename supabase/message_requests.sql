-- Zajel: messages from non-friends ("message requests").
-- File: supabase/message_requests.sql
-- Run after: schema.sql, friend_requests.sql, friends_system.sql,
-- direct_friend_chat.sql, phase15_phase18.sql. Safe to re-run.
--
-- How it works
--   * Friend: a direct chat opens exactly as before.
--   * Not a friend: a conversation is created with the sender only,
--     plus a pending row in message_requests. While it is pending the
--     sender may send up to 3 messages.
--   * The receiver sees the request (with a preview) in a dedicated
--     page. Accepting adds the receiver to the conversation;
--     declining stops the sender from sending more.
--   * Blocked users can never send or receive requests.
--   * Users can turn requests off with
--     privacy_settings.allow_message_requests.

begin;

-- 1. Privacy switch (default: requests allowed).
alter table public.privacy_settings
    add column if not exists allow_message_requests
        boolean not null default true;


-- 2. Requests table. One row per pair of users, ever, so a declined
-- sender cannot create new requests again.
create table if not exists public.message_requests (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null unique
        references public.conversations(id) on delete cascade,
    sender_id uuid not null
        references auth.users(id) on delete cascade,
    receiver_id uuid not null
        references auth.users(id) on delete cascade,
    status text not null default 'pending'
        check (status in ('pending', 'accepted', 'declined')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint message_requests_no_self
        check (sender_id <> receiver_id)
);

create unique index if not exists message_requests_pair_unique
    on public.message_requests (
        least(sender_id, receiver_id),
        greatest(sender_id, receiver_id)
    );

create index if not exists message_requests_receiver_status_idx
    on public.message_requests (receiver_id, status, created_at desc);

alter table public.message_requests enable row level security;

drop policy if exists message_requests_select_participant
    on public.message_requests;

create policy message_requests_select_participant
    on public.message_requests
    for select to authenticated
    using (
        sender_id = (select auth.uid())
        or receiver_id = (select auth.uid())
    );

-- Clients can only read. All changes go through the functions below.
revoke all on public.message_requests
    from public, anon, authenticated;

grant select on public.message_requests to authenticated;


-- 3. Internal helpers (not callable from the app).
create or replace function public.users_are_blocked(
    p_a uuid,
    p_b uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.user_blocks b
        where (b.blocker_id = p_a and b.blocked_id = p_b)
           or (b.blocker_id = p_b and b.blocked_id = p_a)
    );
$$;

create or replace function public.users_are_friends(
    p_a uuid,
    p_b uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.friend_requests fr
        where fr.status = 'accepted'
          and (
              (fr.sender_id = p_a and fr.receiver_id = p_b)
              or (fr.sender_id = p_b and fr.receiver_id = p_a)
          )
    );
$$;

revoke all on function public.users_are_blocked(uuid, uuid)
    from public, anon, authenticated;

revoke all on function public.users_are_friends(uuid, uuid)
    from public, anon, authenticated;


-- 4. Open a direct conversation with ANY user.
-- request_state:
--   open    -> the conversation is usable by both sides
--   pending -> a message request was sent and is waiting
create or replace function public.open_direct_conversation(
    p_user_id uuid
)
returns table (
    conversation_id uuid,
    conversation_title text,
    request_state text
)
language plpgsql
security definer
set search_path = ''
as $$
#variable_conflict use_column
declare
    v_me uuid;
    v_conv uuid;
    v_title text;
    v_friends boolean;
    v_req public.message_requests%rowtype;
begin
    v_me := auth.uid();

    if v_me is null then
        raise exception 'Authentication required';
    end if;

    if p_user_id is null or p_user_id = v_me then
        raise exception 'Invalid user ID';
    end if;

    if not exists (
        select 1 from public.profiles p where p.id = p_user_id
    ) then
        raise exception 'User not found';
    end if;

    if public.users_are_blocked(v_me, p_user_id) then
        raise exception 'This conversation is not allowed';
    end if;

    select coalesce(
        nullif(pg_catalog.btrim(p.display_name), ''),
        nullif(pg_catalog.btrim(
            pg_catalog.concat_ws(' ', p.first_name, p.last_name)
        ), ''),
        nullif(pg_catalog.btrim(p.username), ''),
        'مستخدم زاجل'
    )
    into v_title
    from public.profiles p
    where p.id = p_user_id;

    v_title := coalesce(v_title, 'مستخدم زاجل');

    -- Serialize requests for this pair to prevent duplicate chats.
    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(
            least(v_me::text, p_user_id::text)
            || ':'
            || greatest(v_me::text, p_user_id::text),
            0
        )
    );

    v_friends := public.users_are_friends(v_me, p_user_id);

    -- A. An existing direct conversation with both users as members.
    select c.id
      into v_conv
    from public.conversations c
    where c.is_direct = true
      and exists (
          select 1 from public.conversation_members cm
          where cm.conversation_id = c.id and cm.user_id = v_me
      )
      and exists (
          select 1 from public.conversation_members cm
          where cm.conversation_id = c.id and cm.user_id = p_user_id
      )
      and (
          select count(*) from public.conversation_members cm
          where cm.conversation_id = c.id
      ) = 2
    order by c.created_at desc
    limit 1;

    if v_conv is not null then
        return query select v_conv, v_title, 'open'::text;
        return;
    end if;

    -- B. An existing message request between the two users.
    select r.*
      into v_req
    from public.message_requests r
    where least(r.sender_id, r.receiver_id) = least(v_me, p_user_id)
      and greatest(r.sender_id, r.receiver_id)
          = greatest(v_me, p_user_id)
    limit 1;

    if found then
        -- The receiver replying (or the two becoming friends)
        -- accepts the request.
        if v_req.status <> 'accepted'
           and (v_req.receiver_id = v_me or v_friends) then

            update public.message_requests r
            set status = 'accepted',
                updated_at = pg_catalog.now()
            where r.id = v_req.id;

            insert into public.conversation_members (
                conversation_id, user_id, role
            )
            values (v_req.conversation_id, v_req.receiver_id, 'member')
            on conflict (conversation_id, user_id) do nothing;

            return query
            select v_req.conversation_id, v_title, 'open'::text;
            return;
        end if;

        if v_req.status = 'declined' then
            raise exception 'message_request_declined';
        end if;

        return query
        select v_req.conversation_id,
               v_title,
               (case when v_req.status = 'pending'
                     then 'pending' else 'open' end)::text;
        return;
    end if;

    -- C. Nothing exists yet.
    if v_friends then
        insert into public.conversations (title, is_direct)
        values (v_title, true)
        returning id into v_conv;

        insert into public.conversation_members (
            conversation_id, user_id, role
        )
        values
            (v_conv, v_me, 'member'),
            (v_conv, p_user_id, 'member');

        return query select v_conv, v_title, 'open'::text;
        return;
    end if;

    if exists (
        select 1
        from public.privacy_settings ps
        where ps.user_id = p_user_id
          and ps.allow_message_requests = false
    ) then
        raise exception 'user_disallows_message_requests';
    end if;

    insert into public.conversations (title, is_direct)
    values (v_title, true)
    returning id into v_conv;

    -- Only the sender is a member until the receiver accepts.
    insert into public.conversation_members (
        conversation_id, user_id, role
    )
    values (v_conv, v_me, 'member');

    insert into public.message_requests (
        conversation_id, sender_id, receiver_id
    )
    values (v_conv, v_me, p_user_id);

    return query select v_conv, v_title, 'pending'::text;
end;
$$;


-- 5. Requests waiting for the current user.
create or replace function public.list_message_requests()
returns table (
    request_id uuid,
    conversation_id uuid,
    sender_id uuid,
    sender_name text,
    sender_avatar text,
    last_message text,
    last_message_type text,
    message_count integer,
    created_at timestamptz,
    last_message_at timestamptz
)
language plpgsql
stable
security definer
set search_path = ''
as $$
#variable_conflict use_column
declare
    v_me uuid;
begin
    v_me := auth.uid();

    if v_me is null then
        raise exception 'Authentication required';
    end if;

    return query
    select
        r.id,
        r.conversation_id,
        r.sender_id,
        coalesce(
            nullif(pg_catalog.btrim(p.display_name), ''),
            nullif(pg_catalog.btrim(
                pg_catalog.concat_ws(' ', p.first_name, p.last_name)
            ), ''),
            nullif(pg_catalog.btrim(p.username), ''),
            'مستخدم زاجل'
        ),
        coalesce(p.avatar_url, ''),
        coalesce(lm.body, ''),
        coalesce(lm.message_type, 'text'),
        coalesce(mc.total, 0)::integer,
        r.created_at,
        coalesce(lm.created_at, r.created_at)
    from public.message_requests r
    left join public.profiles p
        on p.id = r.sender_id
    left join lateral (
        select m.body, m.message_type, m.created_at
        from public.messages m
        where m.conversation_id = r.conversation_id
          and m.sender_id = r.sender_id
        order by m.created_at desc
        limit 1
    ) lm on true
    left join lateral (
        select count(*) as total
        from public.messages m
        where m.conversation_id = r.conversation_id
          and m.sender_id = r.sender_id
    ) mc on true
    where r.receiver_id = v_me
      and r.status = 'pending'
      and not public.users_are_blocked(v_me, r.sender_id)
    order by coalesce(lm.created_at, r.created_at) desc
    limit 100;
end;
$$;


-- 6. Number of pending requests (for a badge).
create or replace function public.count_message_requests()
returns table (total integer)
language plpgsql
stable
security definer
set search_path = ''
as $$
#variable_conflict use_column
declare
    v_me uuid;
begin
    v_me := auth.uid();

    if v_me is null then
        raise exception 'Authentication required';
    end if;

    return query
    select count(*)::integer
    from public.message_requests r
    where r.receiver_id = v_me
      and r.status = 'pending'
      and not public.users_are_blocked(v_me, r.sender_id);
end;
$$;


-- 7. Accept or decline a request (receiver only).
create or replace function public.respond_message_request(
    p_request_id uuid,
    p_accept boolean
)
returns table (
    conversation_id uuid,
    conversation_title text,
    request_state text
)
language plpgsql
security definer
set search_path = ''
as $$
#variable_conflict use_column
declare
    v_me uuid;
    v_req public.message_requests%rowtype;
    v_title text;
begin
    v_me := auth.uid();

    if v_me is null then
        raise exception 'Authentication required';
    end if;

    select r.*
      into v_req
    from public.message_requests r
    where r.id = p_request_id
    for update;

    if not found or v_req.receiver_id <> v_me then
        raise exception 'Request not found';
    end if;

    if v_req.status <> 'pending' then
        raise exception 'Request already handled';
    end if;

    if public.users_are_blocked(v_me, v_req.sender_id) then
        raise exception 'This conversation is not allowed';
    end if;

    if coalesce(p_accept, false) then
        insert into public.conversation_members (
            conversation_id, user_id, role
        )
        values (v_req.conversation_id, v_me, 'member')
        on conflict (conversation_id, user_id) do nothing;

        update public.message_requests r
        set status = 'accepted',
            updated_at = pg_catalog.now()
        where r.id = v_req.id;

        select coalesce(
            nullif(pg_catalog.btrim(p.display_name), ''),
            nullif(pg_catalog.btrim(
                pg_catalog.concat_ws(' ', p.first_name, p.last_name)
            ), ''),
            nullif(pg_catalog.btrim(p.username), ''),
            'مستخدم زاجل'
        )
        into v_title
        from public.profiles p
        where p.id = v_req.sender_id;

        return query
        select v_req.conversation_id,
               coalesce(v_title, 'مستخدم زاجل'),
               'open'::text;
    else
        update public.message_requests r
        set status = 'declined',
            updated_at = pg_catalog.now()
        where r.id = v_req.id;

        return query
        select v_req.conversation_id, ''::text, 'declined'::text;
    end if;
end;
$$;


-- 8. While a request is pending/declined, limit the sender.
create or replace function public.enforce_message_request_rules()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_req public.message_requests%rowtype;
    v_sent integer;
begin
    select r.*
      into v_req
    from public.message_requests r
    where r.conversation_id = new.conversation_id;

    if not found or v_req.status = 'accepted' then
        return new;
    end if;

    if new.sender_id is distinct from v_req.sender_id then
        return new;
    end if;

    if v_req.status = 'declined' then
        raise exception 'message_request_declined';
    end if;

    if public.users_are_blocked(v_req.sender_id, v_req.receiver_id) then
        raise exception 'This conversation is not allowed';
    end if;

    select count(*)
      into v_sent
    from public.messages m
    where m.conversation_id = new.conversation_id
      and m.sender_id = new.sender_id;

    if v_sent >= 3 then
        raise exception 'message_request_limit_reached';
    end if;

    return new;
end;
$$;

drop trigger if exists enforce_message_request_rules_trigger
    on public.messages;

create trigger enforce_message_request_rules_trigger
    before insert on public.messages
    for each row
    execute function public.enforce_message_request_rules();


-- 9. Blocking declines any pending request between the two users.
create or replace function public.decline_message_requests_after_block()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.message_requests r
    set status = 'declined',
        updated_at = pg_catalog.now()
    where r.status = 'pending'
      and (
          (r.sender_id = new.blocker_id
           and r.receiver_id = new.blocked_id)
          or
          (r.sender_id = new.blocked_id
           and r.receiver_id = new.blocker_id)
      );

    return new;
end;
$$;

drop trigger if exists decline_message_requests_after_block_trigger
    on public.user_blocks;

create trigger decline_message_requests_after_block_trigger
    after insert on public.user_blocks
    for each row
    execute function public.decline_message_requests_after_block();


-- 10. Permissions.
revoke all on function public.enforce_message_request_rules()
    from public, anon, authenticated;

revoke all on function public.decline_message_requests_after_block()
    from public, anon, authenticated;

revoke all on function public.open_direct_conversation(uuid)
    from public, anon;
revoke all on function public.list_message_requests()
    from public, anon;
revoke all on function public.count_message_requests()
    from public, anon;
revoke all on function public.respond_message_request(uuid, boolean)
    from public, anon;

grant execute on function public.open_direct_conversation(uuid)
    to authenticated;
grant execute on function public.list_message_requests()
    to authenticated;
grant execute on function public.count_message_requests()
    to authenticated;
grant execute on function public.respond_message_request(uuid, boolean)
    to authenticated;

commit;
