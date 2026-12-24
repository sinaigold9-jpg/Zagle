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

-- Remove the legacy notification trigger and function.
drop trigger if exists notify_new_message_trigger on public.messages;
drop function if exists public.notify_new_message();
-- 3) Re-hide users who chose to be hidden.
update public.profiles p
set is_discoverable = ps.profile_visible
from public.privacy_settings ps
where ps.user_id = p.id
  and p.is_discoverable is distinct from ps.profile_visible;

commit;
notify pgrst, 'reload schema';
