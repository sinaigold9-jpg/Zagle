-- Zajel: fix the Message button (open_direct_conversation).
-- The old version failed with "column reference conversation_id is ambiguous"
-- because the OUT column names clash with table columns inside the function.
-- Run this once in the Supabase SQL Editor. Safe to re-run.

begin;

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

    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(
            least(v_me::text, p_user_id::text)
            || ':'
            || greatest(v_me::text, p_user_id::text),
            0
        )
    );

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

    if v_conv is null then
        insert into public.conversations (title, is_direct)
        values (v_title, true)
        returning id into v_conv;
    end if;

    insert into public.conversation_members (conversation_id, user_id, role)
    select v_conv, x.uid, 'member'
    from (values (v_me), (p_user_id)) as x(uid)
    where not exists (
        select 1 from public.conversation_members m
        where m.conversation_id = v_conv and m.user_id = x.uid
    );

    -- Retire legacy pending requests if that old table still exists.
    begin
        update public.message_requests r
        set status = 'accepted'
        where r.status = 'pending'
          and (
              (r.sender_id = v_me and r.receiver_id = p_user_id)
              or (r.sender_id = p_user_id and r.receiver_id = v_me)
          );
    exception when others then
        null;
    end;

    return query select v_conv, v_title, 'open'::text;
end;
$$;

revoke all on function public.open_direct_conversation(uuid) from public, anon;
grant execute on function public.open_direct_conversation(uuid) to authenticated;

commit;
