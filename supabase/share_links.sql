-- Zajel: resolve share links for groups and messages.
-- The server decides what the caller may do; the app never guesses.
--   open    : caller is a member, open the conversation
--   join    : public group, caller may join
--   request : visible private group, caller may request to join
--   none    : not found, hidden, or someone else's private chat.
--             Always the same answer, so existence is never revealed.
-- Safe to re-run.

begin;

create or replace function public.resolve_share_link(
    p_kind text,
    p_id text
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
    v_user uuid := auth.uid();
    v_id uuid;
    v_conversation uuid;
    v_direct boolean;
    v_group public.groups%rowtype;
    v_group_id uuid;
    v_title text;
    v_none constant jsonb :=
        pg_catalog.jsonb_build_object('access', 'none');
begin
    if v_user is null then
        raise exception 'Authentication required';
    end if;

    if coalesce(p_kind, '') not in ('group', 'message')
       or p_id is null
       or p_id !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then
        return v_none;
    end if;

    v_id := p_id::uuid;

    if p_kind = 'message' then
        select m.conversation_id, c.is_direct
          into v_conversation, v_direct
        from public.messages m
        join public.conversations c on c.id = m.conversation_id
        where m.id = v_id;

        if not found then
            return v_none;
        end if;

        if exists (
            select 1
            from public.conversation_members cm
            where cm.conversation_id = v_conversation
              and cm.user_id = v_user
        ) then
            select g.id, g.title
              into v_group_id, v_title
            from public.groups g
            where g.conversation_id = v_conversation;

            return pg_catalog.jsonb_build_object(
                'access', 'open',
                'conversation_id', v_conversation,
                'group_id', v_group_id,
                'title', v_title
            );
        end if;

        -- A private chat opens for its two participants only.
        if v_direct is distinct from false then
            return v_none;
        end if;

        select g.id
          into v_id
        from public.groups g
        where g.conversation_id = v_conversation;

        if v_id is null then
            return v_none;
        end if;
    end if;

    select *
      into v_group
    from public.groups g
    where g.id = v_id;

    if not found then
        return v_none;
    end if;

    if v_group.owner_id = v_user
       or exists (
            select 1
            from public.group_members gm
            where gm.group_id = v_group.id
              and gm.user_id = v_user
       )
    then
        return pg_catalog.jsonb_build_object(
            'access', 'open',
            'conversation_id', v_group.conversation_id,
            'group_id', v_group.id,
            'title', v_group.title
        );
    end if;

    if v_group.is_private is not true then
        return pg_catalog.jsonb_build_object(
            'access', 'join',
            'group_id', v_group.id,
            'title', v_group.title
        );
    end if;

    if v_group.show_in_search is true then
        return pg_catalog.jsonb_build_object(
            'access', 'request',
            'group_id', v_group.id,
            'title', v_group.title
        );
    end if;

    return v_none;
end;
$$;

revoke all on function public.resolve_share_link(text, text)
    from public, anon;

grant execute on function public.resolve_share_link(text, text)
    to authenticated;

commit;

notify pgrst, 'reload schema';
