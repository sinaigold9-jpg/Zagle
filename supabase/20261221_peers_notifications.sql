-- Zajel: direct-chat peer info + notifications that obey user settings.
begin;

-- 1) The other participant of every direct conversation.
create or replace function public.list_direct_peers()
returns table (conversation_id uuid, peer_id uuid, peer_name text, peer_avatar text)
language sql stable security definer set search_path = ''
as $$
  select c.id, p.id,
    coalesce(
      nullif(btrim(p.display_name), ''),
      nullif(btrim(concat_ws(' ', p.first_name, p.last_name)), ''),
      nullif(btrim(p.username), ''),
      'مستخدم زاجل'),
    coalesce(p.avatar_url, '')
  from public.conversation_members me
  join public.conversations c on c.id = me.conversation_id and c.is_direct
  join public.conversation_members other
    on other.conversation_id = c.id and other.user_id <> me.user_id
  join public.profiles p on p.id = other.user_id
  where me.user_id = auth.uid();
$$;
revoke all on function public.list_direct_peers() from public, anon;
grant execute on function public.list_direct_peers() to authenticated;

-- 2) Create a notification only if the receiver allows it.
create or replace function public.notify_new_message()
returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  v_group text;
  v_direct boolean;
  v_sender text;
begin
  if new.message_type = 'call' then
    return new;
  end if;

  select c.is_direct into v_direct
  from public.conversations c where c.id = new.conversation_id;

  select g.title into v_group
  from public.groups g where g.conversation_id = new.conversation_id;

  select coalesce(nullif(btrim(p.display_name), ''),
                  nullif(btrim(p.username), ''), 'مستخدم زاجل')
  into v_sender
  from public.profiles p where p.id = new.sender_id;

  insert into public.notifications (user_id, type, title, body, conversation_id)
  select cm.user_id,
         case when v_direct then 'message' else 'group' end,
         coalesce(v_group, v_sender, 'رسالة جديدة'),
         case when btrim(new.body) = '' then 'مرفق' else left(new.body, 120) end,
         new.conversation_id
  from public.conversation_members cm
  left join public.notification_preferences np on np.user_id = cm.user_id
  where cm.conversation_id = new.conversation_id
    and cm.user_id <> new.sender_id
    and coalesce(np.enabled, true)
    and case when v_direct then coalesce(np.messages, true)
             else coalesce(np.groups, true) end;

  return new;
end;
$$;
revoke all on function public.notify_new_message() from public, anon, authenticated;

drop trigger if exists notify_new_message_trigger on public.messages;
create trigger notify_new_message_trigger
  after insert on public.messages
  for each row execute function public.notify_new_message();

-- 3) Re-hide users who chose to be hidden.
update public.profiles p
set is_discoverable = ps.profile_visible
from public.privacy_settings ps
where ps.user_id = p.id
  and p.is_discoverable is distinct from ps.profile_visible;

commit;
notify pgrst, 'reload schema';
