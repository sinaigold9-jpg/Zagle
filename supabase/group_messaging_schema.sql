-- Zajel Group Messaging - Foundation
-- File: supabase/group_messaging_schema.sql
-- Run after the existing supabase/schema.sql.
-- This file does not modify channels, rooms, or communities.
-- Safe to re-run.

begin;

-- 1. Group messaging settings.
-- The permanent group link will use the group ID.
-- No invitation expiry, rotation, or revocation is implemented.

alter table public.groups
  add column if not exists conversation_id uuid
    references public.conversations(id) on delete set null;

alter table public.groups
  add column if not exists show_in_search boolean
    not null default false;

alter table public.groups
  add column if not exists admin_only_messages boolean
    not null default false;

-- One conversation must not be assigned to multiple groups.
create unique index if not exists groups_conversation_id_unique_idx
  on public.groups(conversation_id)
  where conversation_id is not null;

-- 2. Private-group join requests.
-- Approving a request and adding the member will be implemented
-- later through a database function that performs both atomically.

create table if not exists public.group_join_requests (
  id uuid primary key default gen_random_uuid(),

  group_id uuid not null
    references public.groups(id) on delete cascade,

  user_id uuid not null
    references auth.users(id) on delete cascade,

  status text not null default 'pending'
    check (status in ('pending', 'approved', 'rejected')),

  created_at timestamptz not null default now(),

  reviewed_at timestamptz,

  reviewed_by uuid
    references auth.users(id) on delete set null
);

-- Prevent duplicate pending requests while allowing a user
-- to request again after a previous request has been reviewed.
create unique index if not exists group_join_requests_pending_unique_idx
  on public.group_join_requests(group_id, user_id)
  where status = 'pending';

create index if not exists group_join_requests_group_status_idx
  on public.group_join_requests(group_id, status, created_at desc);

create index if not exists group_join_requests_user_created_idx
  on public.group_join_requests(user_id, created_at desc);

-- 3. Row-level security for join requests.
alter table public.group_join_requests enable row level security;

drop policy if exists group_join_requests_select_authorized
  on public.group_join_requests;

create policy group_join_requests_select_authorized
  on public.group_join_requests
  for select
  to authenticated
  using (
    user_id = auth.uid()
    or exists (
      select 1
      from public.groups g
      where g.id = group_join_requests.group_id
        and (
          g.owner_id = auth.uid()
          or exists (
            select 1
            from public.group_members gm
            where gm.group_id = g.id
              and gm.user_id = auth.uid()
              and gm.role in ('owner', 'admin')
          )
        )
    )
  );

drop policy if exists group_join_requests_insert_private
  on public.group_join_requests;

create policy group_join_requests_insert_private
  on public.group_join_requests
  for insert
  to authenticated
  with check (
    user_id = auth.uid()
    and status = 'pending'
    and reviewed_at is null
    and reviewed_by is null
    and exists (
      select 1
      from public.groups g
      where g.id = group_join_requests.group_id
        and g.is_private = true
        and not exists (
          select 1
          from public.group_members gm
          where gm.group_id = g.id
            and gm.user_id = auth.uid()
        )
    )
  );

-- Clients may read and submit requests, but cannot directly
-- approve, reject, or delete requests using table access.
-- Those actions will be implemented through secured RPC functions.
grant select, insert
  on public.group_join_requests
  to authenticated;

commit;
