-- Zajel: webhook bots (Telegram-style). Run once in the Supabase SQL Editor,
-- after bots.sql. Safe to re-run.
-- Zajel only stores the bot's name, username and webhook URL. Messages and
-- replies go directly between the customer's app and the merchant's server.

begin;

alter table public.bots
  add column if not exists webhook_url text;

alter table public.bots
  drop constraint if exists bots_webhook_url_check;
alter table public.bots
  add constraint bots_webhook_url_check
  check (webhook_url is null or webhook_url ~* '^https://[^[:space:]]{4,490}$');

create or replace function public.create_webhook_bot(
  p_name text,
  p_username text,
  p_description text,
  p_webhook_url text
)
returns uuid
language plpgsql
set search_path = public
as $$
declare
  v_id uuid;
  v_url text;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;
  if p_name is null
      or char_length(btrim(p_name)) not between 1 and 60
      or p_name ~* '^zagl[.]bot$' then
    raise exception 'Invalid bot name';
  end if;
  if p_username is null
      or p_username ~* '^zagl[.]bot$'
      or p_username !~* '^[a-z][a-z0-9_]{0,27}bot$' then
    raise exception 'Invalid bot username';
  end if;
  if exists (
    select 1 from public.bots b where lower(b.username) = lower(btrim(p_username))
  ) then
    raise exception 'Bot username is already taken';
  end if;
  if (
    select count(*) from public.bots b
    where b.owner_id = auth.uid() and b.is_system = false
  ) >= 20 then
    raise exception 'Bot limit reached';
  end if;

  v_url := nullif(btrim(coalesce(p_webhook_url, '')), '');

  insert into public.bots (name, username, description, owner_id, webhook_url)
  values (
    btrim(p_name),
    btrim(p_username),
    coalesce(left(btrim(p_description), 500), ''),
    auth.uid(),
    v_url
  )
  returning id into v_id;

  return v_id;
end;
$$;

create or replace function public.set_bot_webhook(
  p_username text,
  p_webhook_url text
)
returns boolean
language plpgsql
set search_path = public
as $$
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  update public.bots b
  set webhook_url = nullif(btrim(coalesce(p_webhook_url, '')), '')
  where lower(b.username) = lower(btrim(p_username))
    and b.owner_id = auth.uid()
    and b.is_system = false;

  return found;
end;
$$;

create or replace function public.delete_user_bot(p_username text)
returns boolean
language plpgsql
set search_path = public
as $$
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;

  delete from public.bots b
  where lower(b.username) = lower(btrim(p_username))
    and b.owner_id = auth.uid()
    and b.is_system = false;

  return found;
end;
$$;

revoke all on function public.create_webhook_bot(text, text, text, text)
  from public, anon;
revoke all on function public.set_bot_webhook(text, text)
  from public, anon;
revoke all on function public.delete_user_bot(text)
  from public, anon;

grant execute on function public.create_webhook_bot(text, text, text, text)
  to authenticated;
grant execute on function public.set_bot_webhook(text, text)
  to authenticated;
grant execute on function public.delete_user_bot(text)
  to authenticated;

commit;

-- Refresh the API schema cache so the new functions are visible immediately.
notify pgrst, 'reload schema';
