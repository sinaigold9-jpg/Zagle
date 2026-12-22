-- Zagle: repair channel and community creation, listing, and membership.
-- Safe to re-run. Creates missing base tables before dependent functions.

BEGIN;

-- =========================================================
-- 1. Ensure the base channel tables exist.
-- =========================================================

CREATE TABLE IF NOT EXISTS public.channels (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title text NOT NULL,
    description text,
    owner_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    is_private boolean DEFAULT false,
    created_at timestamptz DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.channel_members (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id uuid REFERENCES public.channels(id) ON DELETE CASCADE,
    user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    role text DEFAULT 'member',
    created_at timestamptz DEFAULT now(),
    UNIQUE (channel_id, user_id)
);

CREATE TABLE IF NOT EXISTS public.channel_posts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_id uuid REFERENCES public.channels(id) ON DELETE CASCADE,
    author_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    body text NOT NULL,
    created_at timestamptz DEFAULT now()
);

ALTER TABLE public.channels
    ADD COLUMN IF NOT EXISTS invite_token text;

-- =========================================================
-- 2. FIX: Create community tables BEFORE dependent functions.
-- =========================================================

CREATE TABLE IF NOT EXISTS public.communities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title text NOT NULL,
    description text,
    owner_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at timestamptz DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.community_members (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    community_id uuid
        REFERENCES public.communities(id) ON DELETE CASCADE,
    user_id uuid REFERENCES auth.users(id) ON DELETE CASCADE,
    role text DEFAULT 'member',
    UNIQUE (community_id, user_id)
);

CREATE TABLE IF NOT EXISTS public.community_groups (
    community_id uuid
        REFERENCES public.communities(id) ON DELETE CASCADE,
    group_id uuid
        REFERENCES public.groups(id) ON DELETE CASCADE,
    PRIMARY KEY (community_id, group_id)
);

CREATE TABLE IF NOT EXISTS public.community_channels (
    community_id uuid
        REFERENCES public.communities(id) ON DELETE CASCADE,
    channel_id uuid
        REFERENCES public.channels(id) ON DELETE CASCADE,
    PRIMARY KEY (community_id, channel_id)
);

-- =========================================================
-- 3. Helper functions: channels and communities.
-- =========================================================

CREATE OR REPLACE FUNCTION public.zagle_is_channel_owner(p_id uuid)
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = p_id
          AND c.owner_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.zagle_is_channel_member(p_id uuid)
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channel_members m
        WHERE m.channel_id = p_id
          AND m.user_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.zagle_is_channel_public(p_id uuid)
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.channels c
        WHERE c.id = p_id
          AND COALESCE(c.is_private, false) = false
    );
$$;

CREATE OR REPLACE FUNCTION public.zagle_is_community_owner(p_id uuid)
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.communities c
        WHERE c.id = p_id
          AND c.owner_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.zagle_is_community_member(p_id uuid)
RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = ''
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.community_members m
        WHERE m.community_id = p_id
          AND m.user_id = auth.uid()
    );
$$;

-- =========================================================
-- 4. Channel policies.
-- =========================================================

ALTER TABLE public.channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_members ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "channels_public_or_member"
    ON public.channels;

CREATE POLICY "channels_public_or_member"
ON public.channels
FOR SELECT TO authenticated
USING (
    COALESCE(is_private, false) = false
    OR owner_id = auth.uid()
    OR public.zagle_is_channel_member(id)
);

DROP POLICY IF EXISTS "channel_members_select"
    ON public.channel_members;

CREATE POLICY "channel_members_select"
ON public.channel_members
FOR SELECT TO authenticated
USING (
    user_id = auth.uid()
    OR public.zagle_is_channel_owner(channel_id)
);

DROP POLICY IF EXISTS "channel_members_self_or_owner"
    ON public.channel_members;

CREATE POLICY "channel_members_self_or_owner"
ON public.channel_members
FOR INSERT TO authenticated
WITH CHECK (
    (
        public.zagle_is_channel_owner(channel_id)
        AND (
            user_id = auth.uid()
            OR role <> 'owner'
        )
    )
    OR (
        user_id = auth.uid()
        AND role = 'subscriber'
        AND public.zagle_is_channel_public(channel_id)
    )
);

-- =========================================================
-- 5. Community policies.
-- =========================================================

ALTER TABLE public.communities ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.community_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.community_groups ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.community_channels ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "communities_member_select"
    ON public.communities;

CREATE POLICY "communities_member_select"
ON public.communities
FOR SELECT TO authenticated
USING (
    owner_id = auth.uid()
    OR public.zagle_is_community_member(id)
);

DROP POLICY IF EXISTS "community_members_select"
    ON public.community_members;

CREATE POLICY "community_members_select"
ON public.community_members
FOR SELECT TO authenticated
USING (
    user_id = auth.uid()
    OR public.zagle_is_community_owner(community_id)
);

DROP POLICY IF EXISTS "community_members_self"
    ON public.community_members;

CREATE POLICY "community_members_self"
ON public.community_members
FOR INSERT TO authenticated
WITH CHECK (
    public.zagle_is_community_owner(community_id)
);

-- =========================================================
-- 6. Community-to-group and community-to-channel links.
-- =========================================================

DROP POLICY IF EXISTS "community_groups_select"
    ON public.community_groups;

CREATE POLICY "community_groups_select"
ON public.community_groups
FOR SELECT TO authenticated
USING (
    public.zagle_is_community_member(community_id)
);

DROP POLICY IF EXISTS "community_groups_insert"
    ON public.community_groups;

CREATE POLICY "community_groups_insert"
ON public.community_groups
FOR INSERT TO authenticated
WITH CHECK (
    public.zagle_is_community_owner(community_id)
);

DROP POLICY IF EXISTS "community_channels_select"
    ON public.community_channels;

CREATE POLICY "community_channels_select"
ON public.community_channels
FOR SELECT TO authenticated
USING (
    public.zagle_is_community_member(community_id)
);

DROP POLICY IF EXISTS "community_channels_insert"
    ON public.community_channels;

CREATE POLICY "community_channels_insert"
ON public.community_channels
FOR INSERT TO authenticated
WITH CHECK (
    public.zagle_is_community_owner(community_id)
);

-- =========================================================
-- 7. Permissions.
-- =========================================================

GRANT SELECT, INSERT
ON public.channels,
   public.channel_members,
   public.channel_posts,
   public.communities,
   public.community_members,
   public.community_groups,
   public.community_channels
TO authenticated;

-- =========================================================
-- 8. Repair missing owner memberships.
-- =========================================================

INSERT INTO public.channel_members (channel_id, user_id, role)
SELECT c.id, c.owner_id, 'owner'
FROM public.channels c
WHERE c.owner_id IS NOT NULL
ON CONFLICT (channel_id, user_id) DO NOTHING;

INSERT INTO public.community_members (community_id, user_id, role)
SELECT c.id, c.owner_id, 'owner'
FROM public.communities c
WHERE c.owner_id IS NOT NULL
ON CONFLICT (community_id, user_id) DO NOTHING;

COMMIT;

NOTIFY pgrst, 'reload schema';
