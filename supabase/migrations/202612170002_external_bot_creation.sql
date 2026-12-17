-- Zagle: Create external-ready user bots without local commands.
-- Keeps the existing four-argument function for compatibility.

begin;

create or replace function public.create_user_bot(
  p_name text,
  p_username text,
  p_description text,
  p_commands jsonb,
  p_image_url text
)
returns uuid
language plpgsql
set search_path = public
as $$
declare
  created_bot_id uuid;
  command_count integer := 0;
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

  if p_description is not null
      and char_length(p_description) > 500 then
    raise exception 'Bot description is too long';
  end if;

  if p_image_url is not null
      and char_length(p_image_url) > 2048 then
    raise exception 'Bot image URL is too long';
  end if;

  if p_commands is not null then
    if jsonb_typeof(p_commands) <> 'array' then
      raise exception 'Commands must be a JSON array';
    end if;

    command_count := jsonb_array_length(p_commands);

    if command_count > 20 then
      raise exception 'Too many bot commands';
    end if;

    if exists (
      select 1
      from jsonb_to_recordset(p_commands)
        as c(command text, response text)
      where c.command is null
        or c.command !~ '^/[A-Za-z0-9_]{1,32}$'
        or c.response is null
        or char_length(btrim(c.response)) not between 1 and 4000
    ) then
      raise exception 'Invalid bot command or response';
    end if;

    if (
      select count(distinct lower(c.command))
      from jsonb_to_recordset(p_commands)
        as c(command text, response text)
    ) <> command_count then
      raise exception 'Bot commands must be unique';
    end if;
  end if;

  insert into public.bots (
    name,
    username,
    description,
    owner_id,
    image_url
  )
  values (
    btrim(p_name),
    btrim(p_username),
    coalesce(btrim(p_description), ''),
    auth.uid(),
    nullif(btrim(p_image_url), '')
  )
  returning id into created_bot_id;

  if command_count > 0 then
    insert into public.bot_commands (bot_id, command, response)
    select created_bot_id, c.command, c.response
    from jsonb_to_recordset(p_commands)
      as c(command text, response text);
  end if;

  return created_bot_id;
end;
$$;

revoke all on function
  public.create_user_bot(text, text, text, jsonb, text)
  from public, anon;

grant execute on function
  public.create_user_bot(text, text, text, jsonb, text)
  to authenticated;

commit;
