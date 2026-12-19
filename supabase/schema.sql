-- Zajel core Supabase schema.
-- Creates core tables before applying their security policies.
-- Safe to re-run: uses IF NOT EXISTS and recreates named policies safely.

create extension if not exists "uuid-ossp";
create extension if not exists pgcrypto;

-- 1. User profiles
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text,
  display_name text,
  avatar_url text,
  first_name text,
  last_name text,
  phone text,
  auth_method text,
  bio text,
  is_discoverable boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.profiles add column if not exists username text;
alter table public.profiles add column if not exists display_name text;
alter table public.profiles add column if not exists avatar_url text;
alter table public.profiles add column if not exists first_name text;
alter table public.profiles add column if not exists last_name text;
alter table public.profiles add column if not exists phone text;
alter table public.profiles add column if not exists auth_method text;
alter table public.profiles add column if not exists bio text;
alter table public.profiles add column if not exists is_discoverable boolean not null default true;
alter table public.profiles add column if not exists created_at timestamptz not null default now();
alter table public.profiles add column if not exists updated_at timestamptz not null default now();

-- Backfill profiles for accounts that already exist in Supabase Auth.
-- Existing profile values are preserved.
insert into public.profiles
  (id, username, display_name, first_name, last_name, phone, auth_method)
select
  u.id,
  nullif(u.raw_user_meta_data ->> 'username', ''),
  nullif(u.raw_user_meta_data ->> 'full_name', ''),
  nullif(u.raw_user_meta_data ->> 'first_name', ''),
  nullif(u.raw_user_meta_data ->> 'last_name', ''),
  u.phone,
  case
    when u.email is not null then 'email'
    when u.phone is not null then 'phone'
    else null
  end
from auth.users u
on conflict (id) do nothing;

-- 2. Conversations
create table if not exists public.conversations (
  id uuid primary key default uuid_generate_v4(),
  title text not null default '',
  is_direct boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.conversation_members (
  id uuid primary key default uuid_generate_v4(),
  conversation_id uuid not null
    references public.conversations(id) on delete cascade,
  user_id uuid not null
    references auth.users(id) on delete cascade,
  role text not null default 'member',
  created_at timestamptz not null default now(),
  joined_at timestamptz not null default now(),
  unique (conversation_id, user_id)
);

-- 3. Messages and attachments
create table if not exists public.messages (
  id uuid primary key default uuid_generate_v4(),
  conversation_id uuid not null
    references public.conversations(id) on delete cascade,
  sender_id uuid not null
    references auth.users(id) on delete cascade,
  body text not null default '',
  message_type text not null default 'text',
  status text not null default 'SENT',
  created_at timestamptz not null default now()
);

create table if not exists public.attachments (
  id uuid primary key default uuid_generate_v4(),
  message_id uuid not null
    references public.messages(id) on delete cascade,
  name text not null,
  mime_type text,
  storage_path text not null,
  size_bytes bigint not null default 0 check (size_bytes >= 0),
  created_at timestamptz not null default now()
);

-- 4. Groups
create table if not exists public.groups (
  id uuid primary key default uuid_generate_v4(),
  title text not null,
  description text,
  avatar_url text,
  owner_id uuid references auth.users(id) on delete cascade,
  is_private boolean not null default false,
  created_at timestamptz not null default now()
);

create table if not exists public.group_members (
  id uuid primary key default uuid_generate_v4(),
  group_id uuid not null
    references public.groups(id) on delete cascade,
  user_id uuid not null
    references auth.users(id) on delete cascade,
  role text not null default 'member',
  created_at timestamptz not null default now(),
  joined_at timestamptz not null default now(),
  unique (group_id, user_id)
);

-- 5. Rooms
create table if not exists public.rooms (
  id uuid primary key default uuid_generate_v4(),
  title text not null,
  description text,
  owner_id uuid references auth.users(id) on delete cascade,
  is_private boolean not null default false,
  created_at timestamptz not null default now()
);

create table if not exists public.room_members (
  id uuid primary key default uuid_generate_v4(),
  room_id uuid not null
    references public.rooms(id) on delete cascade,
  user_id uuid not null
    references auth.users(id) on delete cascade,
  role text not null default 'member',
  created_at timestamptz not null default now(),
  joined_at timestamptz not null default now(),
  unique (room_id, user_id)
);

-- 6. Indexes
create index if not exists profiles_username_idx
  on public.profiles(username);

create index if not exists conversation_members_user_created_idx
  on public.conversation_members(user_id, created_at desc);

create index if not exists messages_conversation_created_idx
  on public.messages(conversation_id, created_at);

create index if not exists attachments_message_idx
  on public.attachments(message_id);

create index if not exists group_members_user_idx
  on public.group_members(user_id, joined_at desc);

create index if not exists room_members_user_idx
  on public.room_members(user_id, joined_at desc);

-- 7. Enable Row Level Security
alter table public.profiles enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;
alter table public.attachments enable row level security;
alter table public.groups enable row level security;
alter table public.group_members enable row level security;
alter table public.rooms enable row level security;
alter table public.room_members enable row level security;

-- 8. Profile policies
drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own" on public.profiles
  for select using (auth.uid() = id);

-- Allow authenticated users to discover profiles that opted in.
drop policy if exists "profiles_select_discoverable" on public.profiles;
create policy "profiles_select_discoverable" on public.profiles
  for select
  using (
    auth.uid() is not null
    and is_discoverable = true
  );

drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own" on public.profiles
  for update using (auth.uid() = id)
  with check (auth.uid() = id);

drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own" on public.profiles
  for insert with check (auth.uid() = id);

-- 9. Conversation policies
drop policy if exists "conversations_select_member" on public.conversations;
create policy "conversations_select_member" on public.conversations
  for select using (
    exists (
      select 1
      from public.conversation_members cm
      where cm.conversation_id = conversations.id
        and cm.user_id = auth.uid()
    )
  );

drop policy if exists "member_conversations_select" on public.conversation_members;
create policy "member_conversations_select" on public.conversation_members
  for select using (auth.uid() = user_id);

drop policy if exists "member_conversations_insert" on public.conversation_members;
create policy "member_conversations_insert" on public.conversation_members
  for insert with check (auth.uid() = user_id);

-- 10. Message policies
drop policy if exists "messages_select_member" on public.messages;
create policy "messages_select_member" on public.messages
  for select using (
    exists (
      select 1
      from public.conversation_members cm
      where cm.conversation_id = messages.conversation_id
        and cm.user_id = auth.uid()
    )
  );

drop policy if exists "messages_insert_own" on public.messages;
create policy "messages_insert_own" on public.messages
  for insert with check (auth.uid() = sender_id);

drop policy if exists "messages_update_own_status" on public.messages;
create policy "messages_update_own_status" on public.messages
  for update using (auth.uid() = sender_id)
  with check (auth.uid() = sender_id);

-- 11. Attachment policies
drop policy if exists "attachments_select_member" on public.attachments;
create policy "attachments_select_member" on public.attachments
  for select using (
    exists (
      select 1
      from public.messages m
      join public.conversation_members cm
        on cm.conversation_id = m.conversation_id
      where m.id = attachments.message_id
        and cm.user_id = auth.uid()
    )
  );

drop policy if exists "attachments_insert_own" on public.attachments;
create policy "attachments_insert_own" on public.attachments
  for insert with check (
    exists (
      select 1
      from public.messages m
      where m.id = attachments.message_id
        and m.sender_id = auth.uid()
    )
  );

-- 12. Group policies
drop policy if exists "groups_select_member" on public.groups;
create policy "groups_select_member" on public.groups
  for select using (
    exists (
      select 1
      from public.group_members gm
      where gm.group_id = groups.id
        and gm.user_id = auth.uid()
    )
    or groups.owner_id = auth.uid()
    or groups.is_private = false
  );

drop policy if exists "groups_insert_own" on public.groups;
create policy "groups_insert_own" on public.groups
  for insert with check (auth.uid() = owner_id);

drop policy if exists "group_members_select_member" on public.group_members;
create policy "group_members_select_member" on public.group_members
  for select using (
    exists (
      select 1
      from public.group_members gm
      where gm.group_id = group_members.group_id
        and gm.user_id = auth.uid()
    )
    or auth.uid() = group_members.user_id
  );

drop policy if exists "group_members_insert_own_or_admin" on public.group_members;
create policy "group_members_insert_own_or_admin" on public.group_members
  for insert with check (
    auth.uid() = user_id
    or exists (
      select 1
      from public.group_members gm
      where gm.group_id = group_members.group_id
        and gm.user_id = auth.uid()
        and gm.role in ('owner', 'admin')
    )
  );

-- 13. Room policies
drop policy if exists "rooms_select_member" on public.rooms;
create policy "rooms_select_member" on public.rooms
  for select using (
    exists (
      select 1
      from public.room_members rm
      where rm.room_id = rooms.id
        and rm.user_id = auth.uid()
    )
    or rooms.owner_id = auth.uid()
    or rooms.is_private = false
  );

drop policy if exists "rooms_insert_own" on public.rooms;
create policy "rooms_insert_own" on public.rooms
  for insert with check (auth.uid() = owner_id);

drop policy if exists "room_members_select_member" on public.room_members;
create policy "room_members_select_member" on public.room_members
  for select using (
    exists (
      select 1
      from public.room_members rm
      where rm.room_id = room_members.room_id
        and rm.user_id = auth.uid()
    )
    or auth.uid() = room_members.user_id
  );

drop policy if exists "room_members_insert_own_or_admin" on public.room_members;
create policy "room_members_insert_own_or_admin" on public.room_members
  for insert with check (
    auth.uid() = user_id
    or exists (
      select 1
      from public.room_members rm
      where rm.room_id = room_members.room_id
        and rm.user_id = auth.uid()
        and rm.role in ('owner', 'admin')
    )
  );

-- 14. Required client privileges; RLS still enforces row-level access.
grant select, insert, update on public.profiles to authenticated;
grant select on public.conversations to authenticated;
grant select, insert on public.conversation_members to authenticated;
grant select, insert, update on public.messages to authenticated;
grant select, insert on public.attachments to authenticated;
grant select, insert on public.groups to authenticated;
grant select, insert on public.group_members to authenticated;
grant select, insert on public.rooms to authenticated;
grant select, insert on public.room_members to authenticated;
  
