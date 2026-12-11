-- Zajel: per-user conversation read state.
-- Safe to apply more than once.

CREATE TABLE IF NOT EXISTS public.conversation_reads (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id uuid NOT NULL
        REFERENCES public.conversations(id) ON DELETE CASCADE,
    user_id uuid NOT NULL
        REFERENCES auth.users(id) ON DELETE CASCADE,
    last_read_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT conversation_reads_conversation_user_unique
        UNIQUE (conversation_id, user_id)
);

CREATE INDEX IF NOT EXISTS conversation_reads_user_idx
    ON public.conversation_reads (user_id, conversation_id);

ALTER TABLE public.conversation_reads ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS conversation_reads_select_own
    ON public.conversation_reads;

CREATE POLICY conversation_reads_select_own
    ON public.conversation_reads
    FOR SELECT
    TO authenticated
    USING (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1
            FROM public.conversation_members cm
            WHERE cm.conversation_id =
                    conversation_reads.conversation_id
              AND cm.user_id = auth.uid()
        )
    );

DROP POLICY IF EXISTS conversation_reads_insert_own
    ON public.conversation_reads;

CREATE POLICY conversation_reads_insert_own
    ON public.conversation_reads
    FOR INSERT
    TO authenticated
    WITH CHECK (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1
            FROM public.conversation_members cm
            WHERE cm.conversation_id =
                    conversation_reads.conversation_id
              AND cm.user_id = auth.uid()
        )
    );

DROP POLICY IF EXISTS conversation_reads_update_own
    ON public.conversation_reads;

CREATE POLICY conversation_reads_update_own
    ON public.conversation_reads
    FOR UPDATE
    TO authenticated
    USING (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1
            FROM public.conversation_members cm
            WHERE cm.conversation_id =
                    conversation_reads.conversation_id
              AND cm.user_id = auth.uid()
        )
    )
    WITH CHECK (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1
            FROM public.conversation_members cm
            WHERE cm.conversation_id =
                    conversation_reads.conversation_id
              AND cm.user_id = auth.uid()
        )
    );

GRANT SELECT, INSERT, UPDATE
    ON public.conversation_reads TO authenticated;

-- Mark a conversation as read for the currently authenticated user.
-- The client cannot mark another user's conversation as read.
CREATE OR REPLACE FUNCTION public.mark_conversation_read(
    p_conversation_id uuid
)
RETURNS timestamptz
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    v_user_id uuid;
    v_read_at timestamptz;
BEGIN
    v_user_id := auth.uid();

    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'authentication_required';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM public.conversation_members cm
        WHERE cm.conversation_id = p_conversation_id
          AND cm.user_id = v_user_id
    ) THEN
        RAISE EXCEPTION 'conversation_access_denied';
    END IF;

    v_read_at := pg_catalog.clock_timestamp();

    INSERT INTO public.conversation_reads (
        conversation_id,
        user_id,
        last_read_at,
        updated_at
    )
    VALUES (
        p_conversation_id,
        v_user_id,
        v_read_at,
        v_read_at
    )
    ON CONFLICT (conversation_id, user_id)
    DO UPDATE SET
        last_read_at = EXCLUDED.last_read_at,
        updated_at = EXCLUDED.updated_at;

    RETURN v_read_at;
END;
$$;

REVOKE ALL ON FUNCTION public.mark_conversation_read(uuid)
    FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.mark_conversation_read(uuid)
    TO authenticated;

