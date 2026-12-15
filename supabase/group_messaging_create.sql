-- Zajel Group Messaging - Atomic Group Creation
-- File: supabase/group_messaging_create.sql
-- Requires:
--   1. supabase/schema.sql
--   2. supabase/group_messaging_schema.sql
--   3. supabase/friends_system.sql
--
-- Creates the group, its shared conversation, the owner membership,
-- and selected friend memberships in one database transaction.
-- Safe to re-run.

begin;

create or replace function public.create_group_with_conversation(
    p_title text,
    p_description text default null,
    p_avatar_url text default null,
    p_is_private boolean default false,
    p_show_in_search boolean default false,
    p_member_ids uuid[] default '{}'::uuid[]
)
returns table (
    group_id uuid,
    conversation_id uuid
)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_group_id uuid;
    v_conversation_id uuid;
    v_member_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_title is null
       or pg_catalog.btrim(p_title) = '' then
        raise exception 'Group name is required';
    end if;

    if pg_catalog.char_length(pg_catalog.btrim(p_title)) > 100 then
        raise exception 'Group name must not exceed 100 characters';
    end if;

    if p_description is not null
       and pg_catalog.char_length(p_description) > 2000 then
        raise exception 'Group description must not exceed 2000 characters';
    end if;

    -- Search visibility is configurable for private groups only.
    if coalesce(p_is_private, false) = false
       and coalesce(p_show_in_search, false) = true then
        raise exception 'Search visibility setting applies to private groups only';
    end if;

    -- Validate every selected member before creating anything.
    -- Only accepted friends can be added during creation.
    foreach v_member_id in array
        coalesce(p_member_ids, '{}'::uuid[])
    loop
        if v_member_id is null then
            raise exception 'Member ID cannot be null';
        end if;

        if v_member_id = v_user_id then
            raise exception 'The owner must not be listed as an invited member';
        end if;

        if not exists (
            select 1
            from public.friend_requests fr
            where fr.status = 'accepted'
              and (
                  (
                      fr.sender_id = v_user_id
                      and fr.receiver_id = v_member_id
                  )
                  or
                  (
                      fr.sender_id = v_member_id
                      and fr.receiver_id = v_user_id
                  )
              )
        ) then
            raise exception 'Every selected member must be an accepted friend';
        end if;

        if exists (
            select 1
            from public.user_blocks b
            where (
                b.blocker_id = v_user_id
                and b.blocked_id = v_member_id
            ) or (
                b.blocker_id = v_member_id
                and b.blocked_id = v_user_id
            )
        ) then
            raise exception 'Cannot add a blocked account to the group';
        end if;
    end loop;

    -- Create the group first.
    insert into public.groups (
        title,
        description,
        avatar_url,
        owner_id,
        is_private,
        show_in_search,
        admin_only_messages
    )
    values (
        pg_catalog.btrim(p_title),
        nullif(pg_catalog.btrim(coalesce(p_description, '')), ''),
        nullif(pg_catalog.btrim(coalesce(p_avatar_url, '')), ''),
        v_user_id,
        coalesce(p_is_private, false),
        case
            when coalesce(p_is_private, false)
                then coalesce(p_show_in_search, false)
            else false
        end,
        false
    )
    returning id into v_group_id;

    -- A group uses a shared, non-direct conversation.
    insert into public.conversations (
        title,
        is_direct
    )
    values (
        pg_catalog.btrim(p_title),
        false
    )
    returning id into v_conversation_id;

    update public.groups
    set conversation_id = v_conversation_id
    where id = v_group_id;

    -- Register the owner in the group and its conversation.
    insert into public.group_members (
        group_id,
        user_id,
        role
    )
    values (
        v_group_id,
        v_user_id,
        'owner'
    );

    insert into public.conversation_members (
        conversation_id,
        user_id,
        role
    )
    values (
        v_conversation_id,
        v_user_id,
        'owner'
    );

    -- Add selected friends to both membership tables.
    -- Duplicate IDs are ignored.
    for v_member_id in
        select distinct member_id
        from pg_catalog.unnest(
            coalesce(p_member_ids, '{}'::uuid[])
        ) as selected(member_id)
    loop
        insert into public.group_members (
            group_id,
            user_id,
            role
        )
        values (
            v_group_id,
            v_member_id,
            'member'
        );

        insert into public.conversation_members (
            conversation_id,
            user_id,
            role
        )
        values (
            v_conversation_id,
            v_member_id,
            'member'
        );
    end loop;

    return query
    select v_group_id, v_conversation_id;
end;
$$;

-- Only signed-in users can create groups through this function.
revoke all
on function public.create_group_with_conversation(
    text, text, text, boolean, boolean, uuid[]
)
from public, anon;

grant execute
on function public.create_group_with_conversation(
    text, text, text, boolean, boolean, uuid[]
)
to authenticated;

commit;
