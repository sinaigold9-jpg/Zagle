-- Per-user mute state for groups and channels.
-- Muting affects notification/UI state and does not change membership.

CREATE TABLE IF NOT EXISTS public.conversation_mutes (
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    entity_type text NOT NULL CHECK (entity_type IN ('group', 'channel')),
    entity_id uuid NOT NULL,
    muted boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, entity_type, entity_id)
);

ALTER TABLE public.conversation_mutes ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "conversation_mutes_owner"
ON public.conversation_mutes;

CREATE POLICY "conversation_mutes_owner"
ON public.conversation_mutes
FOR ALL
TO authenticated
USING (user_id = auth.uid())
WITH CHECK (user_id = auth.uid());

CREATE OR REPLACE FUNCTION public.set_conversation_mute(
    p_entity_type text,
    p_entity_id uuid,
    p_muted boolean
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user_id uuid;
BEGIN
    v_user_id := auth.uid();
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF p_entity_type NOT IN ('group', 'channel') THEN
        RAISE EXCEPTION 'Invalid mute entity type';
    END IF;

    IF p_entity_type = 'group' AND NOT EXISTS (
        SELECT 1 FROM public.group_members
        WHERE group_id = p_entity_id AND user_id = v_user_id
    ) THEN
        RAISE EXCEPTION 'Not a group member';
    END IF;

    IF p_entity_type = 'channel' AND NOT EXISTS (
        SELECT 1 FROM public.channel_members
        WHERE channel_id = p_entity_id AND user_id = v_user_id
    ) THEN
        RAISE EXCEPTION 'Not a channel member';
    END IF;

    INSERT INTO public.conversation_mutes (
        user_id,
        entity_type,
        entity_id,
        muted,
        updated_at
    )
    VALUES (
        v_user_id,
        p_entity_type,
        p_entity_id,
        p_muted,
        now()
    )
    ON CONFLICT (user_id, entity_type, entity_id)
    DO UPDATE SET
        muted = EXCLUDED.muted,
        updated_at = now();

    RETURN p_muted;
END;
$$;

REVOKE ALL ON FUNCTION public.set_conversation_mute(text, uuid, boolean)
FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.set_conversation_mute(text, uuid, boolean)
TO authenticated;
