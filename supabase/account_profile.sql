-- Zajel: account page support.
-- File: supabase/account_profile.sql
-- Run after schema.sql and auth_profile.sql. Safe to re-run.
--
-- Enforces on the server (not only in the UI):
--   * display name can be changed once every 45 days
--   * username can be changed once every 14 days
--   * backup email / backup phone storage with basic validation
-- Primary email / phone changes go through Supabase Auth, not this file.

begin;

-- 1. New profile columns.
alter table public.profiles
  add column if not exists display_name_changed_at timestamptz;

alter table public.profiles
  add column if not exists username_changed_at timestamptz;

alter table public.profiles
  add column if not exists backup_email text;

alter table public.profiles
  add column if not exists backup_phone text;

alter table public.profiles
  add column if not exists bio text;

-- 2. Unique usernames (case-insensitive).
-- If old data already contains duplicates, the index is skipped
-- with a notice instead of failing the whole file.
do $$
begin
  create unique index if not exists profiles_username_lower_unique_idx
    on public.profiles (lower(username))
    where username is not null and username <> '';
exception
  when unique_violation then
    raise notice
      'Duplicate usernames exist; unique index was not created. Fix duplicates and run again.';
end;
$$;

-- 3. Guard profile identity changes.
-- Applies only to signed-in end users (auth.uid() is not null).
-- Server-side contexts such as the signup trigger are not limited.
create or replace function public.guard_profile_identity_update()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
    v_name text;
    v_username text;
    v_email text;
    v_phone text;
begin
    if auth.uid() is null then
        return new;
    end if;

    -- The change timestamps can only be written by this trigger.
    new.display_name_changed_at := old.display_name_changed_at;
    new.username_changed_at := old.username_changed_at;

    -- Display name: 45-day lock.
    if new.display_name is distinct from old.display_name then
        v_name := nullif(pg_catalog.btrim(coalesce(new.display_name, '')), '');

        if v_name is null
           or pg_catalog.char_length(v_name) > 50 then
            raise exception 'invalid_display_name';
        end if;

        if old.display_name_changed_at is not null
           and old.display_name_changed_at + interval '45 days'
               > pg_catalog.now() then
            raise exception 'display_name_locked_until:%',
                pg_catalog.to_char(
                    (old.display_name_changed_at + interval '45 days')
                        at time zone 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                );
        end if;

        new.display_name := v_name;
        new.display_name_changed_at := pg_catalog.now();
    end if;

    -- Username: 14-day lock. The first assignment is always allowed.
    if new.username is distinct from old.username then
        v_username := nullif(pg_catalog.btrim(coalesce(new.username, '')), '');
        v_username := pg_catalog.regexp_replace(
            coalesce(v_username, ''), '^@+', ''
        );

        if v_username = '' then
            v_username := null;
        end if;

        if v_username is not null
           and v_username !~ '^[A-Za-z0-9_]{3,24}$' then
            raise exception 'invalid_username';
        end if;

        if old.username is not null
           and old.username <> ''
           and old.username_changed_at is not null
           and old.username_changed_at + interval '14 days'
               > pg_catalog.now() then
            raise exception 'username_locked_until:%',
                pg_catalog.to_char(
                    (old.username_changed_at + interval '14 days')
                        at time zone 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                );
        end if;

        new.username := v_username;
        new.username_changed_at := pg_catalog.now();
    end if;

    -- Backup email.
    if new.backup_email is distinct from old.backup_email then
        v_email := nullif(
            pg_catalog.lower(pg_catalog.btrim(coalesce(new.backup_email, ''))),
            ''
        );

        if v_email is not null
           and (pg_catalog.char_length(v_email) > 254
                or v_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$') then
            raise exception 'invalid_backup_email';
        end if;

        new.backup_email := v_email;
    end if;

    -- Backup phone (international format, digits only after optional +).
    if new.backup_phone is distinct from old.backup_phone then
        v_phone := nullif(
            pg_catalog.regexp_replace(
                coalesce(new.backup_phone, ''), '[\s\-()]', '', 'g'
            ),
            ''
        );

        if v_phone is not null
           and v_phone !~ '^\+?[0-9]{7,15}$' then
            raise exception 'invalid_backup_phone';
        end if;

        new.backup_phone := v_phone;
    end if;

    return new;
end;
$$;

drop trigger if exists guard_profile_identity_update_trigger
    on public.profiles;

create trigger guard_profile_identity_update_trigger
    before update on public.profiles
    for each row
    execute function public.guard_profile_identity_update();

-- Trigger functions must not be called directly by clients.
revoke all on function public.guard_profile_identity_update()
    from public, anon, authenticated;

commit;
