-- Zajel: direct messaging without friendship or message-request limits.
-- Keeps the existing open_direct_conversation RPC signature.
-- Blocking is still enforced.
-- Safe to re-run.

begin;

-- Remove the old three-message restriction.
drop trigger if exists enforce_message_request_rules_trigger
    on public.messages;

-- The old trigger functions are no longer used by direct messaging.
revoke all on function public.enforce_message_request_rules()
    from public, anon, authenticated;

-- Keep this helper independent of the friendship system.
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

revoke all on function public.users_are_blocked(uuid, uuid)
    from public, anon, authenticated;

-- Every authenticated user can open a direct chat with any
-- existing, unblocked user. Both participants are added immediately.
-- request_state remains in the return schema for client compatibility.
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
declare
    v_me uuid;
    v_conv uuid;
    v_title text;
begin
    v_me := auth.uid();

    if v_me is null then
        raise exception 'Authentication required';
    end if;

    if p_user_id is null or p_user_id = v_me then
        raise exception 'Invalid user ID';
    end if;

    if not exists (
        select 1
        from public.profiles p
        where p.id = p_user_id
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

    -- Serialize simultaneous attempts to create the same conversation.
    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(
            least(v_me::text, p_user_id::text)
            || ':'
            || greatest(v_me::text, p_user_id::text),
            0
        )
    );

    -- Reuse the existing direct conversation for this pair.
    select c.id
      into v_conv
    from public.conversations c
    where c.is_direct = true
      and exists (
          select 1
          from public.conversation_members cm
          where cm.conversation_id = c.id
            and cm.user_id = v_me
      )
      and exists (
          select 1
          from public.conversation_members cm
          where cm.conversation_id = c.id
            and cm.user_id = p_user_id
      )
      and (
          select count(*)
          from public.conversation_members cm
          where cm.conversation_id = c.id
      ) = 2
    order by c.created_at desc
    limit 1;

    if v_conv is null then
        insert into public.conversations (title, is_direct)
        values (v_title, true)
        returning id into v_conv;
    end if;

    -- Ensure both users are members, including legacy conversations
    -- that were created as pending message requests.
    insert into public.conversation_members (
        conversation_id, user_id, role
    )
    values
        (v_conv, v_me, 'member'),
        (v_conv, p_user_id, 'member')
    on conflict (conversation_id, user_id) do nothing;

    -- Retire any pending request for this pair if the legacy table exists.
    -- The table is retained for compatibility with older installations.
    update public.message_requests r
    set status = 'accepted',
        updated_at = pg_catalog.now()
    where r.status = 'pending'
      and (
          (r.sender_id = v_me and r.receiver_id = p_user_id)
          or
          (r.sender_id = p_user_id and r.receiver_id = v_me)
      );

    return query
    select v_conv, v_title, 'open'::text;
end;
$$;

-- Retire request inbox RPC behavior without breaking older clients.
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
language sql
stable
security definer
set search_path = ''
as $$
    select
        null::uuid,
        null::uuid,
        null::uuid,
        null::text,
        null::text,
        null::text,
        null::text,
        null::integer,
        null::timestamptz,
        null::timestamptz
    where false;
$$;

create or replace function public.count_message_requests()
returns table (total integer)
language sql
stable
security definer
set search_path = ''
as $$
    select 0::integer;
$$;

-- Legacy clients may still call this RPC. It no longer controls access
-- to direct messaging; opening the chat is handled by the function above.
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
begin
    raise exception 'message_requests_disabled_use_direct_chat';
end;
$$;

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
