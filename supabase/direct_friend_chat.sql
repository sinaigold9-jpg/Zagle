-- Zajel: open or reuse a direct conversation without requiring friendship.
-- Blocking remains enforced.

begin;

create or replace function public.open_direct_conversation_with_friend(
    p_friend_id uuid
)
returns table (
    conversation_id uuid,
    conversation_title text
)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_conversation_id uuid;
    v_title text;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_friend_id is null or p_friend_id = v_user_id then
        raise exception 'Invalid user ID';
    end if;

    if not exists (
        select 1
        from public.profiles p
        where p.id = p_friend_id
    ) then
        raise exception 'User not found';
    end if;

    if exists (
        select 1
        from public.user_blocks b
        where
            (b.blocker_id = v_user_id and b.blocked_id = p_friend_id)
            or
            (b.blocker_id = p_friend_id and b.blocked_id = v_user_id)
    ) then
        raise exception 'This conversation is not allowed';
    end if;

    select coalesce(
        nullif(pg_catalog.btrim(p.display_name), ''),
        nullif(pg_catalog.btrim(
            pg_catalog.concat_ws(' ', p.first_name, p.last_name)
        ), ''),
        nullif(pg_catalog.btrim(p.username), ''),
        'مستخدم زاجل'
    )
    into v_title
    from public.profiles p
    where p.id = p_friend_id;

    v_title := coalesce(v_title, 'مستخدم زاجل');

    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(
            least(v_user_id::text, p_friend_id::text)
            || ':'
            || greatest(v_user_id::text, p_friend_id::text),
            0
        )
    );

    select c.id
      into v_conversation_id
    from public.conversations c
    where c.is_direct = true
      and exists (
          select 1
          from public.conversation_members cm
          where cm.conversation_id = c.id
            and cm.user_id = v_user_id
      )
      and exists (
          select 1
          from public.conversation_members cm
          where cm.conversation_id = c.id
            and cm.user_id = p_friend_id
      )
      and (
          select count(*)
          from public.conversation_members cm
          where cm.conversation_id = c.id
      ) = 2
    order by c.created_at desc
    limit 1;

    if v_conversation_id is null then
        insert into public.conversations (title, is_direct)
        values (v_title, true)
        returning id into v_conversation_id;

        insert into public.conversation_members (
            conversation_id,
            user_id,
            role
        )
        values
            (v_conversation_id, v_user_id, 'member'),
            (v_conversation_id, p_friend_id, 'member');
    end if;

    return query
    select v_conversation_id, v_title;
end;
$$;

revoke all
on function public.open_direct_conversation_with_friend(uuid)
from public, anon;

grant execute
on function public.open_direct_conversation_with_friend(uuid)
to authenticated;

commit;
