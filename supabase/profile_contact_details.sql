-- Extra contact methods and a public profile birth date.
-- Apply after account_profile.sql. Safe to re-run.

begin;

alter table public.profiles
  add column if not exists birth_date date;

create table if not exists public.profile_additional_contacts (
  user_id uuid primary key references auth.users(id) on delete cascade,
  emails jsonb not null default '[]'::jsonb
    check (jsonb_typeof(emails) = 'array'),
  phones jsonb not null default '[]'::jsonb
    check (jsonb_typeof(phones) = 'array'),
  updated_at timestamptz not null default now()
);

insert into public.profile_additional_contacts (user_id, emails, phones)
select
  p.id,
  case
    when nullif(btrim(p.backup_email), '') is null then '[]'::jsonb
    else jsonb_build_array(lower(btrim(p.backup_email)))
  end,
  case
    when nullif(btrim(p.backup_phone), '') is null then '[]'::jsonb
    else jsonb_build_array(btrim(p.backup_phone))
  end
from public.profiles p
where nullif(btrim(p.backup_email), '') is not null
   or nullif(btrim(p.backup_phone), '') is not null
on conflict (user_id) do nothing;

create or replace function public.guard_profile_birth_date()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.birth_date is not null and new.birth_date > current_date then
    raise exception 'invalid_birth_date';
  end if;
  return new;
end;
$$;

drop trigger if exists guard_profile_birth_date_trigger
  on public.profiles;
create trigger guard_profile_birth_date_trigger
  before insert or update of birth_date on public.profiles
  for each row
  execute function public.guard_profile_birth_date();

revoke all on function public.guard_profile_birth_date()
  from public, anon, authenticated;

alter table public.profile_additional_contacts enable row level security;

drop policy if exists profile_additional_contacts_select_own
  on public.profile_additional_contacts;
create policy profile_additional_contacts_select_own
  on public.profile_additional_contacts
  for select using (auth.uid() = user_id);

drop policy if exists profile_additional_contacts_insert_own
  on public.profile_additional_contacts;
create policy profile_additional_contacts_insert_own
  on public.profile_additional_contacts
  for insert with check (auth.uid() = user_id);

drop policy if exists profile_additional_contacts_update_own
  on public.profile_additional_contacts;
create policy profile_additional_contacts_update_own
  on public.profile_additional_contacts
  for update using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

grant select, insert, update
  on public.profile_additional_contacts to authenticated;

create or replace function public.guard_profile_additional_contacts()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_value text;
  v_normalized text;
begin
  if jsonb_typeof(new.emails) <> 'array'
     or jsonb_typeof(new.phones) <> 'array' then
    raise exception 'invalid_additional_contacts';
  end if;

  for v_value in
    select pg_catalog.jsonb_array_elements_text(new.emails)
  loop
    v_normalized := pg_catalog.lower(pg_catalog.btrim(v_value));
    if pg_catalog.char_length(v_normalized) > 254
       or v_normalized !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' then
      raise exception 'invalid_additional_email';
    end if;
  end loop;

  select coalesce(
    pg_catalog.jsonb_agg(
      pg_catalog.lower(pg_catalog.btrim(value))
    ),
    '[]'::jsonb
  )
  into new.emails
  from pg_catalog.jsonb_array_elements_text(new.emails) as entries(value);

  for v_value in
    select pg_catalog.jsonb_array_elements_text(new.phones)
  loop
    v_normalized := pg_catalog.regexp_replace(
      v_value, '[[:space:]()-]', '', 'g'
    );
    if v_normalized !~ '^\+?[0-9]{7,15}$' then
      raise exception 'invalid_additional_phone';
    end if;
  end loop;

  select coalesce(
    pg_catalog.jsonb_agg(
      pg_catalog.regexp_replace(value, '[[:space:]()-]', '', 'g')
    ),
    '[]'::jsonb
  )
  into new.phones
  from pg_catalog.jsonb_array_elements_text(new.phones) as entries(value);

  return new;
end;
$$;

drop trigger if exists guard_profile_additional_contacts_trigger
  on public.profile_additional_contacts;
create trigger guard_profile_additional_contacts_trigger
  before insert or update on public.profile_additional_contacts
  for each row
  execute function public.guard_profile_additional_contacts();

revoke all on function public.guard_profile_additional_contacts()
  from public, anon, authenticated;

commit;
