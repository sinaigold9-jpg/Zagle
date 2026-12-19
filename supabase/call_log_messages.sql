-- Zagle: log every finished call as a chat message.
-- File: supabase/call_log_messages.sql
-- Run after calls.sql. Safe to apply more than once.
-- Message body format:  call:<status>:<voice|video>:<seconds>
--   status = ended (answered) | missed | rejected | cancelled
-- The message sender is the caller, so each client knows the direction.

begin;

create or replace function public.log_call_message(p_call public.calls)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_seconds bigint := 0;
begin
    if p_call.status not in ('ended', 'missed', 'rejected', 'cancelled') then
        return;
    end if;

    if p_call.status = 'ended' then
        -- Abandoned calls cleaned up by housekeeping are not logged.
        if p_call.answered_at is null
           or p_call.end_reason = 'stale' then
            return;
        end if;

        v_seconds := greatest(
            0,
            floor(extract(epoch from (
                coalesce(p_call.ended_at, now()) - p_call.answered_at
            )))
        )::bigint;
    end if;

    insert into public.messages (
        conversation_id, sender_id, body, message_type, status
    )
    values (
        p_call.conversation_id,
        p_call.caller_id,
        'call:' || p_call.status || ':'
            || case when p_call.call_type = 'video'
                    then 'video' else 'voice' end
            || ':' || v_seconds,
        'call',
        'SENT'
    );
end;
$$;

-- Internal helper: only other database functions may call it.
revoke all on function public.log_call_message(public.calls)
    from public, anon, authenticated;

-- Start a call in a direct conversation.
create or replace function public.start_call(
    p_conversation_id uuid,
    p_call_type text
)
returns public.calls
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_direct boolean;
    v_call public.calls;
    v_row public.calls;
begin
    if v_user is null then
        raise exception 'Authentication required';
    end if;

    if p_call_type is null or p_call_type not in ('voice', 'video') then
        raise exception 'Invalid call type';
    end if;

    if not public.is_call_member(p_conversation_id) then
        raise exception 'Not a conversation member';
    end if;

    select c.is_direct into v_direct
    from public.conversations c
    where c.id = p_conversation_id;

    if v_direct is distinct from true then
        raise exception 'Group calls are not supported yet';
    end if;

    -- Unanswered calls that were never closed become missed-call messages.
    for v_row in
        update public.calls
        set status = 'missed', end_reason = 'timeout', ended_at = now()
        where conversation_id = p_conversation_id
          and status = 'ringing'
          and created_at < now() - interval '60 seconds'
        returning *
    loop
        perform public.log_call_message(v_row);
    end loop;

    update public.calls
    set status = 'ended', end_reason = 'stale', ended_at = now()
    where conversation_id = p_conversation_id
      and status = 'active'
      and answered_at < now() - interval '8 hours';

    delete from public.call_signals
    where created_at < now() - interval '1 day';

    if exists (
        select 1
        from public.calls c
        where c.conversation_id = p_conversation_id
          and c.status in ('ringing', 'active')
    ) then
        raise exception 'A call is already in progress';
    end if;

    insert into public.calls (conversation_id, caller_id, call_type)
    values (p_conversation_id, v_user, p_call_type)
    returning * into v_call;

    return v_call;
end;
$$;

-- Hang up, cancel, reject or time out, then log the result in the chat.
create or replace function public.end_call(
    p_call_id uuid,
    p_reason text default 'hangup'
)
returns public.calls
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_call public.calls;
    v_status text;
begin
    if v_user is null then
        raise exception 'Authentication required';
    end if;

    select * into v_call
    from public.calls
    where id = p_call_id
    for update;

    if not found then
        raise exception 'Call not found';
    end if;

    if not public.is_call_member(v_call.conversation_id) then
        raise exception 'Not a conversation member';
    end if;

    if v_call.status not in ('ringing', 'active') then
        return v_call;
    end if;

    if v_call.status = 'active' then
        v_status := 'ended';
    elsif v_call.caller_id = v_user then
        v_status := case
            when p_reason = 'timeout' then 'missed'
            else 'cancelled'
        end;
    else
        v_status := 'rejected';
    end if;

    update public.calls
    set status = v_status,
        end_reason = left(coalesce(nullif(p_reason, ''), 'hangup'), 40),
        ended_at = now()
    where id = p_call_id
    returning * into v_call;

    perform public.log_call_message(v_call);

    return v_call;
end;
$$;

revoke all on function public.start_call(uuid, text) from public, anon;
revoke all on function public.end_call(uuid, text) from public, anon;

grant execute on function public.start_call(uuid, text) to authenticated;
grant execute on function public.end_call(uuid, text) to authenticated;

commit;

notify pgrst, 'reload schema';
