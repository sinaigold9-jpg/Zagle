-- Public discovery schema for phases 9 and 10.
-- Run after schema.sql. No seed or mock rows are inserted.

-- Enable discoverability for new profiles.
alter table public.profiles
  add column if not exists is_discoverable boolean not null default true;

-- Ensure the default also applies when the column already exists.
alter table public.profiles
  alter column is_discoverable set default true;

-- Make existing profiles discoverable so search and friend requests
-- can work for accounts created before this change.
update public.profiles
set is_discoverable = true
where is_discoverable is distinct from true;

create table if not exists public.explore_suggestions (
  id uuid primary key default uuid_generate_v4(),
  type text not null,
  title text not null,
  reason text,
  rank integer not null default 0,
  enabled boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.public_ads (
  id uuid primary key default uuid_generate_v4(),
  title text not null,
  body text not null,
  target_url text,
  priority integer not null default 0,
  enabled boolean not null default false,
  created_at timestamptz not null default now()
);

alter table public.explore_suggestions enable row level security;
alter table public.public_ads enable row level security;

drop policy if exists "profiles_select_discoverable"
  on public.profiles;

create policy "profiles_select_discoverable"
  on public.profiles
  for select
  using (
    auth.uid() is not null
    and is_discoverable = true
  );

drop policy if exists "public_suggestions_read_authenticated"
  on public.explore_suggestions;

create policy "public_suggestions_read_authenticated"
  on public.explore_suggestions
  for select
  using (
    auth.uid() is not null
    and enabled = true
  );

drop policy if exists "public_ads_read_authenticated"
  on public.public_ads;

create policy "public_ads_read_authenticated"
  on public.public_ads
  for select
  using (
    auth.uid() is not null
    and enabled = true
  );

create index if not exists groups_public_title_idx
  on public.groups using gin (
    to_tsvector(
      'simple',
      coalesce(title, '') || ' ' || coalesce(description, '')
    )
  )
  where is_private = false;

create index if not exists rooms_public_title_idx
  on public.rooms using gin (
    to_tsvector(
      'simple',
      coalesce(title, '') || ' ' || coalesce(description, '')
    )
  )
  where is_private = false;

create index if not exists profiles_discoverable_username_idx
  on public.profiles (username)
  where is_discoverable = true;
