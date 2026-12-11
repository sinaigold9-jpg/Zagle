-- Zajel friend requests and accepted friendships.
-- Run in Supabase SQL Editor.
-- Existing profiles and auth.users are reused.

create table if not exists public.friend_requests (
    id uuid primary key default gen_random_uuid(),
    sender_id uuid not null references auth.users(id) on delete cascade,
    receiver_id uuid not null references auth.users(id) on delete cascade,
    status text not null default 'pending'
        check (status in ('pending', 'accepted', 'rejected')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint friend_requests_no_self
        check (sender_id <> receiver_id)
);

-- Prevent duplicate pending requests or duplicate accepted friendships
-- regardless of which account initiated the request.
create unique index if not exists friend_requests_active_pair_unique
on public.friend_requests (
    least(sender_id, receiver_id),
    greatest(sender_id, receiver_id)
)
where status in ('pending', 'accepted');

create index if not exists friend_requests_receiver_status_idx
on public.friend_requests (receiver_id, status, created_at desc);

create index if not exists friend_requests_sender_status_idx
on public.friend_requests (sender_id, status, created_at desc);

alter table public.friend_requests enable row level security;

drop policy if exists friend_requests_select_participant
on public.friend_requests;

create policy friend_requests_select_participant
on public.friend_requests
for select
to authenticated
using (
    auth.uid() = sender_id
    or auth.uid() = receiver_id
);

drop policy if exists friend_requests_insert_sender
on public.friend_requests;

create policy friend_requests_insert_sender
on public.friend_requests
for insert
to authenticated
with check (
    auth.uid() = sender_id
    and sender_id <> receiver_id
    and status = 'pending'
);

drop policy if exists friend_requests_update_receiver
on public.friend_requests;

create policy friend_requests_update_receiver
on public.friend_requests
for update
to authenticated
using (
    auth.uid() = receiver_id
    and status = 'pending'
)
with check (
    auth.uid() = receiver_id
    and status in ('accepted', 'rejected')
);

-- Keep request participants immutable and restrict status transitions.
create or replace function public.guard_friend_request_update()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if new.sender_id is distinct from old.sender_id
       or new.receiver_id is distinct from old.receiver_id
       or new.id is distinct from old.id
       or new.created_at is distinct from old.created_at then
        raise exception 'Friend request participants cannot be changed';
    end if;

    if old.status <> 'pending'
       or new.status not in ('accepted', 'rejected') then
        raise exception 'Invalid friend request status transition';
    end if;

    new.updated_at := now();
    return new;
end;
$$;

drop trigger if exists guard_friend_request_update_trigger
on public.friend_requests;

create trigger guard_friend_request_update_trigger
before update on public.friend_requests
for each row
execute function public.guard_friend_request_update();

grant select, insert, update
on public.friend_requests to authenticated;

