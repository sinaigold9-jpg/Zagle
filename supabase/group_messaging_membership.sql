-- Zajel Group Messaging - Membership and Join Requests
-- File: supabase/group_messaging_membership.sql
--
-- Requires:
--   supabase/schema.sql
--   supabase/group_messaging_schema.sql
--   supabase/group_messaging_create.sql
--
-- Public groups: direct join.
-- Private groups: request first, then owner/admin review.
-- A group link never grants membership by itself.
-- Membership changes update both group_members and
-- conversation_members in the same database transaction.

begin;

-- 1. Join a public group.
create or replace function public.join_public_group(
    p_group_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_is_private boolean;
    v_conversation_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null then
        raise exception 'Group ID is required';
    end if;

    select g.is_private, g.conversation_id
      into v_is_private, v_conversation_id
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_is_private then
        raise exception 'Private groups require an approved join request';
    end if;

    if v_conversation_id is null then
        raise exception 'Group conversation is not configured';
    end if;

    -- Reject joining if the user is blocked by, or has blocked,
    -- any existing group member.
    if exists (
        select 1
        from public.group_members gm
        join public.user_blocks b
          on (
              (b.blocker_id = v_user_id and b.blocked_id = gm.user_id)
              or
              (b.blocker_id = gm.user_id and b.blocked_id = v_user_id)
          )
        where gm.group_id = p_group_id
    ) then
        raise exception 'Joining this group is not allowed';
    end if;

    -- Repeated join attempts are harmless.
    insert into public.group_members (
        group_id, user_id, role
    )
    values (
        p_group_id, v_user_id, 'member'
    )
    on conflict (group_id, user_id) do nothing;

    insert into public.conversation_members (
        conversation_id, user_id, role
    )
    values (
        v_conversation_id, v_user_id, 'member'
    )
    on conflict (conversation_id, user_id) do nothing;

    return v_conversation_id;
end;
$$;


-- 2. Request membership in a private group.
-- If a pending request already exists, return its ID instead
-- of failing or creating a duplicate request.
create or replace function public.request_private_group_join(
    p_group_id uuid
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_is_private boolean;
    v_request_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_group_id is null then
        raise exception 'Group ID is required';
    end if;

    select g.is_private
      into v_is_private
    from public.groups g
    where g.id = p_group_id
    for update;

    if not found then
        raise exception 'Group not found';
    end if;

    if v_is_private is distinct from true then
        raise exception 'Public groups can be joined directly';
    end if;

    if exists (
        select 1
        from public.group_members gm
        where gm.group_id = p_group_id
          and gm.user_id = v_user_id
    ) then
        raise exception 'You are already a group member';
    end if;

    if exists (
        select 1
        from public.group_members gm
        join public.user_blocks b
          on (
              (b.blocker_id = v_user_id and b.blocked_id = gm.user_id)
              or
              (b.blocker_id = gm.user_id and b.blocked_id = v_user_id)
          )
        where gm.group_id = p_group_id
    ) then
        raise exception 'Requesting to join this group is not allowed';
    end if;

    insert into public.group_join_requests (
        group_id, user_id, status
    )
    values (
        p_group_id, v_user_id, 'pending'
    )
    on conflict (group_id, user_id)
        where status = 'pending'
    do update
        set status = 'pending'
    returning id into v_request_id;

    return v_request_id;
end;
$$;


-- 3. Approve or reject a pending private-group request.
create or replace function public.review_private_group_join(
    p_request_id uuid,
    p_approve boolean
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid;
    v_group_id uuid;
    v_request_user_id uuid;
    v_request_status text;
    v_is_private boolean;
    v_owner_id uuid;
    v_conversation_id uuid;
begin
    v_user_id := auth.uid();

    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    if p_request_id is null or p_approve is null then
        raise exception 'Request ID and decision are required';
    end if;

    select
        r.group_id,
        r.user_id,
        r.status,
        g.is_private,
        g.owner_id,
        g.conversation_id
    into
        v_group_id,
        v_request_user_id,
        v_request_status,
        v_is_private,
        v_owner_id,
        v_conversation_id
    from public.group_join_requests r
    join public.groups g on g.id = r.group_id
    where r.id = p_request_id
    for update of r, g;

    if not found then
        raise exception 'Join request or group not found';
    end if;

    -- Use explicit NULL-safe owner comparison and verify
    -- administrator membership before allowing review.
    if v_owner_id is distinct from v_user_id
       and not exists (
            select 1
            from public.group_members gm
            where gm.group_id = v_group_id
              and gm.user_id = v_user_id
              and gm.role in ('owner', 'admin')
       ) then
        raise exception 'Only the owner or an administrator can review requests';
    end if;

    if v_is_private is distinct from true then
        raise exception 'Join requests are only used for private groups';
    end if;

    if v_request_status is distinct from 'pending' then
        raise exception 'This join request has already been reviewed';
    end if;

    if p_approve then
        if v_conversation_id is null then
            raise exception 'Group conversation is not configured';
        end if;

        -- Recheck blocking before granting membership.
        if exists (
            select 1
            from public.group_members gm
            join public.user_blocks b
              on (
                  (b.blocker_id = v_request_user_id
                   and b.blocked_id = gm.user_id)
                  or
                  (b.blocker_id = gm.user_id
                   and b.blocked_id = v_request_user_id)
              )
            where gm.group_id = v_group_id
        ) then
            raise exception 'Cannot approve this member because of a block';
        end if;

        update public.group_join_requests
        set status = 'approved',
            reviewed_at = pg_catalog.now(),
            reviewed_by = v_user_id
        where id = p_request_id;

        insert into public.group_members (
            group_id, user_id, role
        )
        values (
            v_group_id, v_request_user_id, 'member'
        )
        on conflict (group_id, user_id) do nothing;

        insert into public.conversation_members (
            conversation_id, user_id, role
        )
        values (
            v_conversation_id, v_request_user_id, 'member'
        )
        on conflict (conversation_id, user_id) do nothing;
    else
        update public.group_join_requests
        set status = 'rejected',
            reviewed_at = pg_catalog.now(),
            reviewed_by = v_user_id
        where id = p_request_id;
    end if;

    return v_group_id;
end;
$$;


-- 4. Restrict direct client invocation to authenticated users.
revoke all on function public.join_public_group(uuid)
    from public, anon;

revoke all on function public.request_private_group_join(uuid)
    from public, anon;

revoke all on function public.review_private_group_join(uuid, boolean)
    from public, anon;

grant execute on function public.join_public_group(uuid)
    to authenticated;

grant execute on function public.request_private_group_join(uuid)
    to authenticated;

grant execute on function public.review_private_group_join(uuid, boolean)
    to authenticated;

commit;
