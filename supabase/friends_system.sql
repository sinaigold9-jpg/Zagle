-- Zajel Friends System
-- File: supabase/friends_system.sql
-- Requires: supabase/friend_requests.sql

begin;

-- 1. Table for blocked users
create table if not exists public.user_blocks (
    blocker_id uuid not null references auth.users(id) on delete cascade,
    blocked_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now(),

    constraint user_blocks_pkey
        primary key (blocker_id, blocked_id),

    constraint user_blocks_no_self
        check (blocker_id <> blocked_id)
);

create index if not exists user_blocks_blocked_id_idx
    on public.user_blocks (blocked_id);

alter table public.user_blocks enable row level security;

drop policy if exists user_blocks_select_own
    on public.user_blocks;

create policy user_blocks_select_own
    on public.user_blocks
    for select to authenticated
    using (blocker_id = (select auth.uid()));

drop policy if exists user_blocks_insert_own
    on public.user_blocks;

create policy user_blocks_insert_own
    on public.user_blocks
    for insert to authenticated
    with check (
        blocker_id = (select auth.uid())
        and blocked_id <> (select auth.uid())
    );

drop policy if exists user_blocks_delete_own
    on public.user_blocks;

create policy user_blocks_delete_own
    on public.user_blocks
    for delete to authenticated
    using (blocker_id = (select auth.uid()));

grant select, insert, delete
    on public.user_blocks to authenticated;


-- 2. Reject friend requests between blocked users
create or replace function public.prevent_blocked_friend_request()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    if exists (
        select 1
        from public.user_blocks b
        where
            (
                b.blocker_id = new.sender_id
                and b.blocked_id = new.receiver_id
            )
            or
            (
                b.blocker_id = new.receiver_id
                and b.blocked_id = new.sender_id
            )
    ) then
        raise exception
            'Friend requests are not allowed between blocked accounts';
    end if;

    return new;
end;
$$;

drop trigger if exists prevent_blocked_friend_request_trigger
    on public.friend_requests;

create trigger prevent_blocked_friend_request_trigger
    before insert or update of status
    on public.friend_requests
    for each row
    execute function public.prevent_blocked_friend_request();


-- 3. Remove existing requests/friendship after blocking
create or replace function public.cleanup_friendship_after_block()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    delete from public.friend_requests
    where
        (
            sender_id = new.blocker_id
            and receiver_id = new.blocked_id
        )
        or
        (
            sender_id = new.blocked_id
            and receiver_id = new.blocker_id
        );

    return new;
end;
$$;

drop trigger if exists cleanup_friendship_after_block_trigger
    on public.user_blocks;

create trigger cleanup_friendship_after_block_trigger
    after insert on public.user_blocks
    for each row
    execute function public.cleanup_friendship_after_block();


-- 4. Friends list based on accepted friend requests
create or replace view public.friends
with (security_invoker = true)
as
select
    fr.sender_id as user_id,
    fr.receiver_id as friend_id,
    fr.updated_at as friends_since
from public.friend_requests fr
where fr.status = 'accepted'
  and fr.sender_id = (select auth.uid())

union all

select
    fr.receiver_id as user_id,
    fr.sender_id as friend_id,
    fr.updated_at as friends_since
from public.friend_requests fr
where fr.status = 'accepted'
  and fr.receiver_id = (select auth.uid());

grant select on public.friends to authenticated;


-- 5. Remove an accepted friendship securely
create or replace function public.remove_friend(
    p_friend_id uuid
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
    current_user_id uuid;
    deleted_count integer;
begin
    current_user_id := auth.uid();

    if current_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_friend_id is null
       or p_friend_id = current_user_id then
        raise exception 'Invalid friend ID';
    end if;

    delete from public.friend_requests
    where status = 'accepted'
      and (
          (
              sender_id = current_user_id
              and receiver_id = p_friend_id
          )
          or
          (
              sender_id = p_friend_id
              and receiver_id = current_user_id
          )
      );

    get diagnostics deleted_count = row_count;

    return deleted_count > 0;
end;
$$;

revoke all on function public.remove_friend(uuid)
    from public;

revoke all on function public.remove_friend(uuid)
    from anon;

grant execute on function public.remove_friend(uuid)
    to authenticated;


-- Restrict trigger functions from direct client invocation
revoke all on function public.prevent_blocked_friend_request()
    from public, anon, authenticated;

revoke all on function public.cleanup_friendship_after_block()
    from public, anon, authenticated;

commit;
