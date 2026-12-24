BEGIN;

-- =========================================================
-- 1. Create the base channel tables if they do not exist.
-- This prevents failure when the completion SQL runs first.
-- =========================================================

CREATE TABLE IF NOT EXISTS public.channels (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title text NOT NULL,
    description text,
    owner_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    is_private boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.channel_members (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    user_id uuid NOT NULL
        REFERENCES auth.users(id) ON DELETE CASCADE,
    role text NOT NULL DEFAULT 'subscriber',
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (channel_id, user_id)
);

CREATE TABLE IF NOT EXISTS public.channel_posts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    author_id uuid NOT NULL
        REFERENCES auth.users(id) ON DELETE CASCADE,
    body text NOT NULL DEFAULT '',
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.channel_invites (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    token text UNIQUE NOT NULL
        DEFAULT encode(gen_random_bytes(18), 'hex'),
    created_by uuid REFERENCES auth.users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz,
    used_at timestamptz
);

-- =========================================================
-- 2. Extend the existing schema.
-- =========================================================

ALTER TABLE public.channels
    ADD COLUMN IF NOT EXISTS avatar_url text,
    ADD COLUMN IF NOT EXISTS updated_at timestamptz DEFAULT now();

ALTER TABLE public.channel_members
    ADD COLUMN IF NOT EXISTS updated_at timestamptz DEFAULT now();

ALTER TABLE public.channel_members
    ALTER COLUMN role SET DEFAULT 'subscriber';

ALTER TABLE public.channel_members
    DROP CONSTRAINT IF EXISTS channel_members_role_check;

ALTER TABLE public.channel_members
    ADD CONSTRAINT channel_members_role_check
    CHECK (role IN ('owner', 'admin', 'subscriber'));

ALTER TABLE public.channel_posts
    ADD COLUMN IF NOT EXISTS post_type text NOT NULL DEFAULT 'text',
    ADD COLUMN IF NOT EXISTS pinned_at timestamptz,
    ADD COLUMN IF NOT EXISTS updated_at timestamptz DEFAULT now();

ALTER TABLE public.channel_posts
    DROP CONSTRAINT IF EXISTS channel_posts_post_type_check;

ALTER TABLE public.channel_posts
    ADD CONSTRAINT channel_posts_post_type_check
    CHECK (post_type IN ('text', 'media', 'file', 'poll'));

ALTER TABLE public.channel_invites
    ADD COLUMN IF NOT EXISTS revoked_at timestamptz;

-- =========================================================
-- 3. Attachments, polls, votes, and reactions.
-- =========================================================

CREATE TABLE IF NOT EXISTS public.channel_post_attachments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id uuid NOT NULL
        REFERENCES public.channel_posts(id) ON DELETE CASCADE,
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    media_id text NOT NULL,
    name text NOT NULL,
    mime_type text,
    size_bytes bigint NOT NULL DEFAULT 0 CHECK (size_bytes >= 0),
    created_at timestamptz DEFAULT now(),
    UNIQUE (post_id, media_id)
);

CREATE TABLE IF NOT EXISTS public.channel_polls (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id uuid NOT NULL UNIQUE
        REFERENCES public.channel_posts(id) ON DELETE CASCADE,
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    question text NOT NULL
        CHECK (char_length(question) BETWEEN 1 AND 500),
    allow_change boolean NOT NULL DEFAULT false,
    ends_at timestamptz,
    created_at timestamptz DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.channel_poll_options (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    poll_id uuid NOT NULL
        REFERENCES public.channel_polls(id) ON DELETE CASCADE,
    text text NOT NULL CHECK (char_length(text) BETWEEN 1 AND 200),
    position integer NOT NULL DEFAULT 0,
    UNIQUE (poll_id, position)
);

CREATE TABLE IF NOT EXISTS public.channel_poll_votes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    poll_id uuid NOT NULL
        REFERENCES public.channel_polls(id) ON DELETE CASCADE,
    option_id uuid NOT NULL
        REFERENCES public.channel_poll_options(id) ON DELETE CASCADE,
    user_id uuid NOT NULL
        REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at timestamptz DEFAULT now(),
    UNIQUE (poll_id, user_id)
);

CREATE TABLE IF NOT EXISTS public.channel_post_reactions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id uuid NOT NULL
        REFERENCES public.channel_posts(id) ON DELETE CASCADE,
    channel_id uuid NOT NULL
        REFERENCES public.channels(id) ON DELETE CASCADE,
    user_id uuid NOT NULL
        REFERENCES auth.users(id) ON DELETE CASCADE,
    emoji text NOT NULL
        CHECK (emoji IN ('👍', '❤️', '😂', '😮', '😢', '🎉')),
    created_at timestamptz DEFAULT now(),
    UNIQUE (post_id, user_id, emoji)
);

-- =========================================================
-- 4. Indexes.
-- =========================================================

CREATE INDEX IF NOT EXISTS idx_channel_posts_pinned
    ON public.channel_posts (
        channel_id,
        pinned_at DESC NULLS LAST,
        created_at DESC
    );

CREATE INDEX IF NOT EXISTS idx_channel_attachments_post
    ON public.channel_post_attachments(post_id);

CREATE INDEX IF NOT EXISTS idx_channel_poll_votes_poll
    ON public.channel_poll_votes(poll_id);

CREATE INDEX IF NOT EXISTS idx_channel_reactions_post
    ON public.channel_post_reactions(post_id);

CREATE INDEX IF NOT EXISTS idx_channel_invites_token
    ON public.channel_invites(token)
    WHERE used_at IS NULL AND revoked_at IS NULL;

-- =========================================================
-- 5. Enable row-level security.
-- =========================================================

ALTER TABLE public.channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_posts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_invites ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_post_attachments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_polls ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_poll_options ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_poll_votes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_post_reactions ENABLE ROW LEVEL SECURITY;

-- =========================================================
-- 6. Authorization helper functions.
-- =========================================================

CREATE OR REPLACE FUNCTION public.channel_can_view(p_channel_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = p_channel_id
          AND (
              NOT c.is_private
              OR c.owner_id = auth.uid()
              OR EXISTS (
                  SELECT 1
                  FROM public.channel_members m
                  WHERE m.channel_id = c.id
                    AND m.user_id = auth.uid()
              )
          )
    );
$$;

CREATE OR REPLACE FUNCTION public.channel_can_publish(p_channel_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = p_channel_id
          AND c.owner_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.channel_can_manage(p_channel_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channel_members m
        WHERE m.channel_id = p_channel_id
          AND m.user_id = auth.uid()
          AND m.role = 'owner'
    );
$$;

-- Allow users to read public channels and private channels
-- only when they are owners or members.
DROP POLICY IF EXISTS "channels_select_visible"
ON public.channels;

CREATE POLICY "channels_select_visible"
ON public.channels
FOR SELECT
USING (
    public.channel_can_view(id)
);
-- =========================================================
-- 7. Channel posts policies.
-- =========================================================

DROP POLICY IF EXISTS "channel_posts_visible" ON public.channel_posts;
CREATE POLICY "channel_posts_visible"
ON public.channel_posts
FOR SELECT
USING (public.channel_can_view(channel_id));

DROP POLICY IF EXISTS "channel_posts_owner" ON public.channel_posts;
CREATE POLICY "channel_posts_owner"
ON public.channel_posts
FOR INSERT
WITH CHECK (
    author_id = auth.uid()
    AND public.channel_can_publish(channel_id)
);

DROP POLICY IF EXISTS "channel_posts_update" ON public.channel_posts;
CREATE POLICY "channel_posts_update"
ON public.channel_posts
FOR UPDATE
USING (
    author_id = auth.uid()
    OR public.channel_can_manage(channel_id)
)
WITH CHECK (
    author_id = auth.uid()
    OR public.channel_can_manage(channel_id)
);

DROP POLICY IF EXISTS "channel_posts_delete" ON public.channel_posts;
CREATE POLICY "channel_posts_delete"
ON public.channel_posts
FOR DELETE
USING (
    author_id = auth.uid()
    OR public.channel_can_manage(channel_id)
);

-- =========================================================
-- 8. Channel membership policies.
-- =========================================================

DROP POLICY IF EXISTS "channel_members_self_or_owner"
ON public.channel_members;

CREATE POLICY "channel_members_self_or_owner"
ON public.channel_members
FOR INSERT
WITH CHECK (
    (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1
            FROM public.channels c
            WHERE c.id = channel_id
              AND NOT c.is_private
        )
    )
    OR EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = channel_id
          AND c.owner_id = auth.uid()
          AND role <> 'owner'
    )
);

DROP POLICY IF EXISTS "channel_members_delete_self_or_owner"
ON public.channel_members;

CREATE POLICY "channel_members_delete_self_or_owner"
ON public.channel_members
FOR DELETE
USING (
    (user_id = auth.uid() AND role <> 'owner')
    OR EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = channel_id
          AND c.owner_id = auth.uid()
    )
);

DROP POLICY IF EXISTS "channel_members_owner_update"
ON public.channel_members;

CREATE POLICY "channel_members_owner_update"
ON public.channel_members
FOR UPDATE
USING (
    EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = channel_id
          AND c.owner_id = auth.uid()
    )
)
WITH CHECK (
    EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = channel_id
          AND c.owner_id = auth.uid()
    )
);

DROP POLICY IF EXISTS "channel_members_select_self_or_owner"
ON public.channel_members;

CREATE POLICY "channel_members_select_self_or_owner"
ON public.channel_members
FOR SELECT
USING (
    user_id = auth.uid()
    OR public.channel_can_manage(channel_id)
);

-- =========================================================
-- 9. Attachment policies.
-- =========================================================

DROP POLICY IF EXISTS "channel_attachments_view"
ON public.channel_post_attachments;

CREATE POLICY "channel_attachments_view"
ON public.channel_post_attachments
FOR SELECT
USING (public.channel_can_view(channel_id));

DROP POLICY IF EXISTS "channel_attachments_insert"
ON public.channel_post_attachments;

CREATE POLICY "channel_attachments_insert"
ON public.channel_post_attachments
FOR INSERT
WITH CHECK (
    public.channel_can_publish(channel_id)
    AND EXISTS (
        SELECT 1
        FROM public.channel_posts p
        WHERE p.id = post_id
          AND p.channel_id = public.channel_post_attachments.channel_id
    )
);

-- =========================================================
-- 10. Poll policies.
-- =========================================================

DROP POLICY IF EXISTS "channel_polls_view" ON public.channel_polls;
CREATE POLICY "channel_polls_view"
ON public.channel_polls
FOR SELECT
USING (public.channel_can_view(channel_id));

DROP POLICY IF EXISTS "channel_polls_insert" ON public.channel_polls;
CREATE POLICY "channel_polls_insert"
ON public.channel_polls
FOR INSERT
WITH CHECK (
    public.channel_can_publish(channel_id)
    AND EXISTS (
        SELECT 1
        FROM public.channel_posts p
        WHERE p.id = post_id
          AND p.channel_id = public.channel_polls.channel_id
    )
);

DROP POLICY IF EXISTS "channel_poll_options_view"
ON public.channel_poll_options;

CREATE POLICY "channel_poll_options_view"
ON public.channel_poll_options
FOR SELECT
USING (
    EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND public.channel_can_view(p.channel_id)
    )
);

DROP POLICY IF EXISTS "channel_poll_options_insert"
ON public.channel_poll_options;

CREATE POLICY "channel_poll_options_insert"
ON public.channel_poll_options
FOR INSERT
WITH CHECK (
    EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND public.channel_can_publish(p.channel_id)
    )
);

DROP POLICY IF EXISTS "channel_poll_votes_view"
ON public.channel_poll_votes;

CREATE POLICY "channel_poll_votes_view"
ON public.channel_poll_votes
FOR SELECT
USING (
    EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND public.channel_can_view(p.channel_id)
    )
);

DROP POLICY IF EXISTS "channel_poll_votes_self"
ON public.channel_poll_votes;

CREATE POLICY "channel_poll_votes_self"
ON public.channel_poll_votes
FOR INSERT
WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND public.channel_can_view(p.channel_id)
          AND (p.ends_at IS NULL OR p.ends_at > now())
          AND EXISTS (
              SELECT 1
              FROM public.channel_poll_options o
              WHERE o.id = option_id
                AND o.poll_id = p.id
          )
    )
);

DROP POLICY IF EXISTS "channel_poll_votes_change"
ON public.channel_poll_votes;

CREATE POLICY "channel_poll_votes_change"
ON public.channel_poll_votes
FOR UPDATE
USING (user_id = auth.uid())
WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND p.allow_change
          AND public.channel_can_view(p.channel_id)
          AND (p.ends_at IS NULL OR p.ends_at > now())
          AND EXISTS (
              SELECT 1
              FROM public.channel_poll_options o
              WHERE o.id = option_id
                AND o.poll_id = p.id
          )
    )
);

-- =========================================================
-- 11. Reaction policies.
-- =========================================================

DROP POLICY IF EXISTS "channel_reactions_view"
ON public.channel_post_reactions;

CREATE POLICY "channel_reactions_view"
ON public.channel_post_reactions
FOR SELECT
USING (public.channel_can_view(channel_id));

DROP POLICY IF EXISTS "channel_reactions_self"
ON public.channel_post_reactions;

CREATE POLICY "channel_reactions_self"
ON public.channel_post_reactions
FOR ALL
USING (
    user_id = auth.uid()
    AND public.channel_can_view(channel_id)
)
WITH CHECK (
    user_id = auth.uid()
    AND public.channel_can_view(channel_id)
    AND EXISTS (
        SELECT 1
        FROM public.channel_posts p
        WHERE p.id = post_id
          AND p.channel_id = public.channel_post_reactions.channel_id
    )
);

-- =========================================================
-- 12. Create a channel and its owner membership.
-- =========================================================

CREATE OR REPLACE FUNCTION public.create_channel(
    p_title text,
    p_description text DEFAULT '',
    p_is_private boolean DEFAULT false
)
RETURNS public.channels
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_channel public.channels%ROWTYPE;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    IF char_length(btrim(p_title)) < 2
       OR char_length(p_title) > 80 THEN
        RAISE EXCEPTION 'invalid channel name';
    END IF;

    IF char_length(coalesce(p_description, '')) > 500 THEN
        RAISE EXCEPTION 'invalid channel description';
    END IF;

    INSERT INTO public.channels (
        title, description, owner_id, is_private
    )
    VALUES (
        btrim(p_title),
        btrim(coalesce(p_description, '')),
        auth.uid(),
        p_is_private
    )
    RETURNING * INTO v_channel;

    INSERT INTO public.channel_members (
        channel_id, user_id, role
    )
    VALUES (
        v_channel.id, auth.uid(), 'owner'
    )
    ON CONFLICT (channel_id, user_id)
    DO UPDATE SET role = 'owner';

    RETURN v_channel;
END;
$$;

-- =========================================================
-- 13. Follow and unfollow channels.
-- =========================================================

CREATE OR REPLACE FUNCTION public.follow_channel(p_channel_id uuid)
RETURNS public.channel_members
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_member public.channel_members%ROWTYPE;
    v_channel public.channels%ROWTYPE;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    SELECT *
    INTO v_channel
    FROM public.channels
    WHERE id = p_channel_id;

    IF v_channel.id IS NULL THEN
        RAISE EXCEPTION 'channel not found';
    END IF;

    IF v_channel.is_private THEN
        RAISE EXCEPTION 'channel requires invitation';
    END IF;

    INSERT INTO public.channel_members (
        channel_id, user_id, role
    )
    VALUES (
        p_channel_id, auth.uid(), 'subscriber'
    )
    ON CONFLICT (channel_id, user_id) DO NOTHING
    RETURNING * INTO v_member;

    IF v_member.id IS NULL THEN
        SELECT *
        INTO v_member
        FROM public.channel_members
        WHERE channel_id = p_channel_id
          AND user_id = auth.uid();
    END IF;

    RETURN v_member;
END;
$$;

CREATE OR REPLACE FUNCTION public.unfollow_channel(p_channel_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_role text;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    SELECT role
    INTO v_role
    FROM public.channel_members
    WHERE channel_id = p_channel_id
      AND user_id = auth.uid();

    IF v_role = 'owner' THEN
        RAISE EXCEPTION 'owner cannot leave owned channel';
    END IF;

    DELETE FROM public.channel_members
    WHERE channel_id = p_channel_id
      AND user_id = auth.uid();
END;
$$;

-- =========================================================
-- 14. Channel invitations.
-- =========================================================

CREATE OR REPLACE FUNCTION public.redeem_channel_invite(p_token text)
RETURNS public.channels
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_invite public.channel_invites%ROWTYPE;
    v_channel public.channels%ROWTYPE;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    SELECT *
    INTO v_invite
    FROM public.channel_invites
    WHERE token = p_token
      AND used_at IS NULL
      AND revoked_at IS NULL
      AND (expires_at IS NULL OR expires_at > now())
    FOR UPDATE;

    IF v_invite.id IS NULL THEN
        RAISE EXCEPTION 'invite invalid or expired';
    END IF;

    SELECT *
    INTO v_channel
    FROM public.channels
    WHERE id = v_invite.channel_id;

    IF v_channel.id IS NULL THEN
        RAISE EXCEPTION 'channel not found';
    END IF;

    INSERT INTO public.channel_members (
        channel_id, user_id, role
    )
    VALUES (
        v_invite.channel_id, auth.uid(), 'subscriber'
    )
    ON CONFLICT (channel_id, user_id) DO NOTHING;

    UPDATE public.channel_invites
    SET used_at = now()
    WHERE id = v_invite.id;

    RETURN v_channel;
END;
$$;

CREATE OR REPLACE FUNCTION public.create_channel_invite(
    p_channel_id uuid,
    p_expires_at timestamptz DEFAULT NULL
)
RETURNS text
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_token text;
    v_private boolean;
BEGIN
    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    SELECT is_private
    INTO v_private
    FROM public.channels
    WHERE id = p_channel_id;

    IF NOT coalesce(v_private, false) THEN
        RAISE EXCEPTION 'invites are only for private channels';
    END IF;

    INSERT INTO public.channel_invites (
        channel_id, token, created_by, expires_at
    )
    VALUES (
        p_channel_id,
        encode(gen_random_bytes(18), 'hex'),
        auth.uid(),
        p_expires_at
    )
    RETURNING token INTO v_token;

    RETURN v_token;
END;
$$;

CREATE OR REPLACE FUNCTION public.revoke_channel_invite(
    p_channel_id uuid,
    p_token text
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    UPDATE public.channel_invites
    SET revoked_at = now()
    WHERE channel_id = p_channel_id
      AND token = p_token;
END;
$$;

-- =========================================================
-- 15. Pin posts and manage member roles.
-- =========================================================

CREATE OR REPLACE FUNCTION public.set_channel_pinned(
    p_post_id uuid,
    p_pinned boolean
)
RETURNS public.channel_posts
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_post public.channel_posts%ROWTYPE;
BEGIN
    SELECT *
    INTO v_post
    FROM public.channel_posts
    WHERE id = p_post_id;

    IF v_post.id IS NULL THEN
        RAISE EXCEPTION 'post not found';
    END IF;
    IF NOT public.channel_can_publish(v_post.channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    UPDATE public.channel_posts
    SET pinned_at = CASE
            WHEN p_pinned THEN coalesce(pinned_at, now())
            ELSE NULL
        END,
        updated_at = now()
    WHERE id = p_post_id
    RETURNING * INTO v_post;

    RETURN v_post;
END;
$$;

CREATE OR REPLACE FUNCTION public.set_channel_member_role(
    p_channel_id uuid,
    p_user_id uuid,
    p_role text
)
RETURNS public.channel_members
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_member public.channel_members%ROWTYPE;
BEGIN
    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    IF p_role NOT IN ('admin', 'subscriber') THEN
        RAISE EXCEPTION 'invalid role';
    END IF;
    IF EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = p_channel_id
          AND c.owner_id = p_user_id
    ) THEN
        RAISE EXCEPTION 'cannot change owner role';
    END IF;

    UPDATE public.channel_members
    SET role = p_role,
        updated_at = now()
    WHERE channel_id = p_channel_id
      AND user_id = p_user_id
    RETURNING * INTO v_member;

    IF v_member.id IS NULL THEN
        RAISE EXCEPTION 'membership not found';
    END IF;

    RETURN v_member;
END;
$$;

-- =========================================================
-- Channel management and share-link joining
-- =========================================================

CREATE OR REPLACE FUNCTION public.update_channel_title(
    p_channel_id uuid,
    p_title text
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    IF p_title IS NULL
       OR char_length(btrim(p_title)) < 2
       OR char_length(btrim(p_title)) > 80 THEN
        RAISE EXCEPTION 'invalid channel title';
    END IF;

    UPDATE public.channels
    SET title = btrim(p_title),
        updated_at = now()
    WHERE id = p_channel_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.set_channel_privacy(
    p_channel_id uuid,
    p_is_private boolean
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    UPDATE public.channels
    SET is_private = p_is_private,
        updated_at = now()
    WHERE id = p_channel_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.remove_channel_member(
    p_channel_id uuid,
    p_user_id uuid
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    IF NOT public.channel_can_manage(p_channel_id) THEN
        RAISE EXCEPTION 'not authorized';
    END IF;

    IF p_user_id IS NULL OR EXISTS (
        SELECT 1
        FROM public.channels
        WHERE id = p_channel_id
          AND owner_id = p_user_id
    ) THEN
        RAISE EXCEPTION 'cannot remove channel owner';
    END IF;

    DELETE FROM public.channel_members
    WHERE channel_id = p_channel_id
      AND user_id = p_user_id
      AND role <> 'owner';

    IF NOT FOUND THEN
        RAISE EXCEPTION 'member not found';
    END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.join_channel_by_share_link(
    p_channel_id uuid
)
RETURNS public.channels
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_channel public.channels%ROWTYPE;
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'authentication required';
    END IF;

    SELECT *
    INTO v_channel
    FROM public.channels
    WHERE id = p_channel_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'channel not found';
    END IF;

    INSERT INTO public.channel_members (
        channel_id,
        user_id,
        role
    )
    VALUES (
        p_channel_id,
        auth.uid(),
        'subscriber'
    )
    ON CONFLICT (channel_id, user_id) DO NOTHING;

    RETURN v_channel;
END;
$$;

GRANT EXECUTE ON FUNCTION
    public.update_channel_title(uuid, text)
    TO authenticated;

GRANT EXECUTE ON FUNCTION
    public.set_channel_privacy(uuid, boolean)
    TO authenticated;

GRANT EXECUTE ON FUNCTION
    public.remove_channel_member(uuid, uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION
    public.join_channel_by_share_link(uuid)
    TO authenticated;

-- =========================================================
-- 16. Function permissions.
-- =========================================================

GRANT EXECUTE ON FUNCTION public.create_channel(text, text, boolean)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.channel_can_view(uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.channel_can_publish(uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.channel_can_manage(uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.follow_channel(uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.unfollow_channel(uuid)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.redeem_channel_invite(text)
    TO authenticated;
GRANT EXECUTE ON FUNCTION public.create_channel_invite(uuid, timestamptz)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.revoke_channel_invite(uuid, text)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.set_channel_pinned(uuid, boolean)
    TO authenticated;

GRANT EXECUTE ON FUNCTION public.set_channel_member_role(uuid, uuid, text)
    TO authenticated;

COMMIT;
