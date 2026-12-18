-- Zajel: user blocking system only.
-- Friendship and friend-request features are retired.

begin;

create table if not exists public.user_blocks (
    blocker_id uuid not null references auth.users(id) on delete cascade,
    blocked_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now(),
    constraint user_blocks_pkey primary key (blocker_id, blocked_id),
    constraint user_blocks_no_self check (blocker_id <> blocked_id)
);

create index if not exists user_blocks_blocked_id_idx
    on public.user_blocks (blocked_id);

alter table public.user_blocks enable row level security;

drop policy if exists user_blocks_select_own on public.user_blocks;
create policy user_blocks_select_own
    on public.user_blocks
    for select to authenticated
    using (blocker_id = (select auth.uid()));

drop policy if exists user_blocks_insert_own on public.user_blocks;
create policy user_blocks_insert_own
    on public.user_blocks
    for insert to authenticated
    with check (
        blocker_id = (select auth.uid())
        and blocked_id <> (select auth.uid())
    );

drop policy if exists user_blocks_delete_own on public.user_blocks;
create policy user_blocks_delete_own
    on public.user_blocks
    for delete to authenticated
    using (blocker_id = (select auth.uid()));

grant select, insert, delete
    on public.user_blocks to authenticated;

-- Blocking also removes an existing direct conversation membership
-- only if your product explicitly chooses that behavior.
-- This script deliberately preserves conversation history.

commit;
