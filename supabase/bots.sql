-- Command-response bots for Zajel. Run after schema.sql.
-- Safe to re-run; bot creation is performed atomically by create_user_bot.

create table if not exists public.bots (
  id uuid primary key default uuid_generate_v4(),
  name text not null
    check (char_length(btrim(name)) between 1 and 60),
  username text not null,
  description text not null default '',
  owner_id uuid references auth.users(id) on delete cascade,
  is_system boolean not null default false,
  is_public boolean not null default true,
  created_at timestamptz not null default now(),
  constraint bots_reserved_name_check check (
    (is_system = true
      and username = 'Zagl.bot'
      and owner_id is null)
    or
    (is_system = false
      and owner_id is not null
      and name !~* '^zagl[.]bot$'
      and username !~* '^zagl[.]bot$'
      and username ~* '^[a-z][a-z0-9_]{0,27}bot$')
  )
);

create unique index if not exists bots_username_lower_unique
  on public.bots (lower(username));

create table if not exists public.bot_commands (
  id uuid primary key default uuid_generate_v4(),
  bot_id uuid not null references public.bots(id) on delete cascade,
  command text not null
    check (command ~ '^/[A-Za-z0-9_]{1,32}$'),
  response text not null
    check (char_length(btrim(response)) between 1 and 4000),
  created_at timestamptz not null default now()
);

create unique index if not exists bot_commands_name_unique
  on public.bot_commands (bot_id, lower(command));

alter table public.bots enable row level security;
alter table public.bot_commands enable row level security;

drop policy if exists bots_select_public on public.bots;
create policy bots_select_public on public.bots
  for select to authenticated
  using (is_public = true);

drop policy if exists bots_insert_own on public.bots;
create policy bots_insert_own on public.bots
  for insert to authenticated
  with check (
    owner_id = auth.uid()
    and is_system = false
    and lower(username) <> 'zagl.bot'
  );

drop policy if exists bots_update_own on public.bots;
create policy bots_update_own on public.bots
  for update to authenticated
  using (owner_id = auth.uid() and is_system = false)
  with check (
    owner_id = auth.uid()
    and is_system = false
    and lower(username) <> 'zagl.bot'
  );

drop policy if exists bots_delete_own on public.bots;
create policy bots_delete_own on public.bots
  for delete to authenticated
  using (owner_id = auth.uid() and is_system = false);

drop policy if exists bot_commands_select_public on public.bot_commands;
create policy bot_commands_select_public on public.bot_commands
  for select to authenticated
  using (
    exists (
      select 1
      from public.bots b
      where b.id = bot_commands.bot_id
        and b.is_public = true
    )
  );

drop policy if exists bot_commands_insert_owner on public.bot_commands;
create policy bot_commands_insert_owner on public.bot_commands
  for insert to authenticated
  with check (
    exists (
      select 1 from public.bots b
      where b.id = bot_commands.bot_id
        and b.owner_id = auth.uid()
        and b.is_system = false
    )
  );

drop policy if exists bot_commands_update_owner on public.bot_commands;
create policy bot_commands_update_owner on public.bot_commands
  for update to authenticated
  using (
    exists (
      select 1 from public.bots b
      where b.id = bot_commands.bot_id
        and b.owner_id = auth.uid()
        and b.is_system = false
    )
  )
  with check (
    exists (
      select 1 from public.bots b
      where b.id = bot_commands.bot_id
        and b.owner_id = auth.uid()
        and b.is_system = false
    )
  );

drop policy if exists bot_commands_delete_owner on public.bot_commands;
create policy bot_commands_delete_owner on public.bot_commands
  for delete to authenticated
  using (
    exists (
      select 1 from public.bots b
      where b.id = bot_commands.bot_id
        and b.owner_id = auth.uid()
        and b.is_system = false
    )
  );

grant select, insert, update, delete on public.bots to authenticated;
grant select, insert, update, delete on public.bot_commands to authenticated;

create or replace function public.create_user_bot(
  p_name text,
  p_username text,
  p_description text,
  p_commands jsonb
)
returns uuid
language plpgsql
set search_path = public
as $$
declare
  created_bot_id uuid;
  command_count integer;
begin
  if auth.uid() is null then
    raise exception 'Authentication required';
  end if;
  if p_name is null
      or char_length(btrim(p_name)) not between 1 and 60
      or p_name ~* '^zagl[.]bot$' then
    raise exception 'Bot name must be between 1 and 60 characters';
  end if;
  if p_username is null
      or p_username ~* '^zagl[.]bot$'
      or p_username !~* '^[a-z][a-z0-9_]{0,27}bot$' then
    raise exception 'Bot username must end in bot; Zagl.bot is reserved';
  end if;
  if p_description is not null and char_length(p_description) > 500 then
    raise exception 'Bot description must be at most 500 characters';
  end if;
  if p_commands is null or jsonb_typeof(p_commands) <> 'array' then
    raise exception 'Commands must be a JSON array';
  end if;

  command_count := jsonb_array_length(p_commands);
  if command_count < 1 or command_count > 20 then
    raise exception 'A bot must have between 1 and 20 commands';
  end if;
  if exists (
    select 1
    from jsonb_to_recordset(p_commands) as c(command text, response text)
    where c.command is null
      or c.command !~ '^/[A-Za-z0-9_]{1,32}$'
      or c.response is null
      or char_length(btrim(c.response)) not between 1 and 4000
  ) then
    raise exception 'Invalid bot command or response';
  end if;
  if (
    select count(distinct lower(c.command))
    from jsonb_to_recordset(p_commands) as c(command text, response text)
  ) <> command_count then
    raise exception 'Bot commands must be unique';
  end if;

  insert into public.bots (name, username, description, owner_id)
  values (
    btrim(p_name),
    btrim(p_username),
    coalesce(btrim(p_description), ''),
    auth.uid()
  )
  returning id into created_bot_id;

  insert into public.bot_commands (bot_id, command, response)
  select created_bot_id, c.command, c.response
  from jsonb_to_recordset(p_commands) as c(command text, response text);

  return created_bot_id;
end;
$$;

revoke all on function public.create_user_bot(text, text, text, jsonb)
  from public, anon;
grant execute on function public.create_user_bot(text, text, text, jsonb)
  to authenticated;

insert into public.bots (id, name, username, description, owner_id, is_system)
values (
  '00000000-0000-0000-0000-000000000001',
  'Zagl.bot',
  'Zagl.bot',
  'البوت الرئيسي لإنشاء بوتات الأوامر وإرشاد المستخدمين.',
  null,
  true
)
on conflict (id) do update
set name = excluded.name,
    username = excluded.username,
    description = excluded.description,
    owner_id = null,
    is_system = true,
    is_public = true;

insert into public.bot_commands (bot_id, command, response)
values
  ('00000000-0000-0000-0000-000000000001',
    '/start',
    'مرحبًا! أنا Zagl.bot، أساعدك في إنشاء بوتات بالأوامر. اكتب /help أو /createbot.'),
  ('00000000-0000-0000-0000-000000000001',
    '/help',
    'اكتب /createbot لبدء إنشاء بوتك. ستختار اسم العرض واسم المستخدم وتضيف أوامرك وردودها.'),
  ('00000000-0000-0000-0000-000000000001',
    '/createbot',
    'افتح منشئ البوتات لإضافة اسمك وأوامرك.')
on conflict (bot_id, lower(command)) do update
set response = excluded.response;
