-- Zagle: voice / video calls, signaling only (WebRTC runs peer-to-peer).
-- File: supabase/calls.sql
-- Safe to apply more than once.
-- Direct (1-to-1) conversations only; group calls are not supported yet.

begin;

create table if not exists public.calls (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null
        references public.conversations(id) on delete cascade,
    caller_id uuid not null
        references auth.users(id) on delete cascade,
    callee_id uuid
        references auth.users(id) on delete set null,
    call_type text not null
        check (call_type in ('voice', 'video')),
    status text not null default 'ringing'
        check (status in (
            'ringing', 'active', 'ended',
            'rejected', 'missed', 'cancelled'
        )),
    end_reason text,
    created_at timestamptz not null default now(),
    answered_at timestamptz,
    ended_at timestamptz
);

create index if not exists calls_conversation_status_idx
    on public.calls (conversation_id, status, created_at desc);

create index if not exists calls_caller_created_idx
    on public.calls (caller_id, created_at desc);

create table if not exists public.call_signals (
    id bigint generated always as identity primary key,
    call_id uuid not null
        references public.calls(id) on delete cascade,
    sender_id uuid not null
        references auth.users(id) on delete cascade,
    signal_type text not null
        check (signal_type in ('offer', 'answer', 'candidate')),
    payload text not null
        check (length(payload) between 1 and 16384),
    created_at timestamptz not null default now()
);

create index if not exists call_signals_call_idx
    on public.call_signals (call_id, id);

alter table public.calls enable row level security;
alter table public.call_signals enable row level security;

-- Membership check usable from policies and functions.
create or replace function public.is_call_member(p_conversation_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1
        from public.conversation_members cm
        where cm.conversation_id = p_conversation_id
          and cm.user_id = auth.uid()
    );
$$;

revoke all on function public.is_call_member(uuid) from public, anon;
grant execute on function public.is_call_member(uuid) to authenticated;

-- Members read calls and signals. All writes go through the functions below.
drop policy if exists calls_select_member on public.calls;
create policy calls_select_member on public.calls
    for select to authenticated
    using (public.is_call_member(conversation_id));

drop policy if exists call_signals_select_member on public.call_signals;
create policy call_signals_select_member on public.call_signals
    for select to authenticated
    using (
        exists (
            select 1
            from public.calls c
            where c.id = call_signals.call_id
              and public.is_call_member(c.conversation_id)
        )
    );

revoke all on public.calls from anon, authenticated;
revoke all on public.call_signals from anon, authenticated;
grant select on public.calls to authenticated;
grant select on public.call_signals to authenticated;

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

    -- Housekeeping: unanswered calls, abandoned calls, old signals.
    update public.calls
    set status = 'missed', end_reason = 'timeout', ended_at = now()
    where conversation_id = p_conversation_id
      and status = 'ringing'
      and created_at < now() - interval '60 seconds';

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

-- The other member answers a ringing call.
create or replace function public.answer_call(p_call_id uuid)
returns public.calls
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_call public.calls;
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

    if v_call.caller_id = v_user then
        raise exception 'The caller cannot answer the call';
    end if;

    if v_call.status <> 'ringing'
       or v_call.created_at < now() - interval '70 seconds' then
        raise exception 'Call is no longer available';
    end if;

    update public.calls
    set status = 'active', callee_id = v_user, answered_at = now()
    where id = p_call_id
    returning * into v_call;

    return v_call;
end;
$$;

-- Hang up, cancel, reject or time out, depending on who calls and when.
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

    return v_call;
end;
$$;

-- Send one WebRTC signaling message (offer, answer or ICE candidate).
create or replace function public.send_call_signal(
    p_call_id uuid,
    p_signal_type text,
    p_payload text
)
returns bigint
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_call public.calls;
    v_id bigint;
begin
    if v_user is null then
        raise exception 'Authentication required';
    end if;

    if p_signal_type is null
       or p_signal_type not in ('offer', 'answer', 'candidate') then
        raise exception 'Invalid signal type';
    end if;

    if p_payload is null
       or length(p_payload) = 0
       or length(p_payload) > 16384 then
        raise exception 'Invalid signal payload';
    end if;

    select * into v_call
    from public.calls
    where id = p_call_id;

    if not found then
        raise exception 'Call not found';
    end if;

    if not public.is_call_member(v_call.conversation_id) then
        raise exception 'Not a conversation member';
    end if;

    if v_call.status not in ('ringing', 'active') then
        raise exception 'Call has ended';
    end if;

    insert into public.call_signals (call_id, sender_id, signal_type, payload)
    values (p_call_id, v_user, p_signal_type, p_payload)
    returning id into v_id;

    return v_id;
end;
$$;

revoke all on function public.start_call(uuid, text) from public, anon;
revoke all on function public.answer_call(uuid) from public, anon;
revoke all on function public.end_call(uuid, text) from public, anon;
revoke all on function public.send_call_signal(uuid, text, text)
    from public, anon;

grant execute on function public.start_call(uuid, text) to authenticated;
grant execute on function public.answer_call(uuid) to authenticated;
grant execute on function public.end_call(uuid, text) to authenticated;
grant execute on function public.send_call_signal(uuid, text, text)
    to authenticated;

commit;
