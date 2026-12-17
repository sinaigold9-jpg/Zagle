-- Zajel: two-factor enforcement for name / username changes.
-- File: supabase/two_factor_enforcement.sql
-- Run after account_profile.sql. Safe to re-run.
--
-- A display name or username change is accepted only when the
-- session token carries an authenticator-app (TOTP) verification
-- made within the last 5 minutes. Enforced here, not in the UI.

begin;

create or replace function public.has_recent_totp(
    p_seconds integer default 300
)
returns boolean
language sql
stable
set search_path = ''
as $$
    select exists (
        select 1
        from pg_catalog.jsonb_array_elements(
            case
                when pg_catalog.jsonb_typeof(auth.jwt() -> 'amr') = 'array'
                    then auth.jwt() -> 'amr'
                else '[]'::jsonb
            end
        ) as a
        where a ->> 'method' = 'totp'
          and (a ->> 'timestamp')::bigint
              > pg_catalog.date_part('epoch', pg_catalog.now())::bigint
                - p_seconds
    );
$$;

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

    -- Display name: two-factor required, then 45-day lock.
    if new.display_name is distinct from old.display_name then
        if not public.has_recent_totp() then
            raise exception 'two_factor_required';
        end if;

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

    -- Username: two-factor required, then 14-day lock.
    if new.username is distinct from old.username then
        if not public.has_recent_totp() then
            raise exception 'two_factor_required';
        end if;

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

    -- Backup phone.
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

commit;
