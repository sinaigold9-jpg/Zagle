-- Channel subscribers can read channel content; only the channel owner
-- can create or change content.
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
USING (public.channel_can_publish(channel_id))
WITH CHECK (public.channel_can_publish(channel_id));

DROP POLICY IF EXISTS "channel_posts_delete" ON public.channel_posts;
CREATE POLICY "channel_posts_delete"
ON public.channel_posts
FOR DELETE
USING (public.channel_can_publish(channel_id));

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
          AND public.channel_can_publish(p.channel_id)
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
USING (
    user_id = auth.uid()
    AND EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND public.channel_can_publish(p.channel_id)
    )
)
WITH CHECK (
    user_id = auth.uid()
    AND EXISTS (
        SELECT 1
        FROM public.channel_polls p
        WHERE p.id = poll_id
          AND p.allow_change
          AND public.channel_can_publish(p.channel_id)
          AND (p.ends_at IS NULL OR p.ends_at > now())
          AND EXISTS (
              SELECT 1
              FROM public.channel_poll_options o
              WHERE o.id = option_id
                AND o.poll_id = p.id
          )
    )
);

DROP POLICY IF EXISTS "channel_reactions_self"
ON public.channel_post_reactions;
CREATE POLICY "channel_reactions_self"
ON public.channel_post_reactions
FOR ALL
USING (
    user_id = auth.uid()
    AND public.channel_can_publish(channel_id)
)
WITH CHECK (
    user_id = auth.uid()
    AND public.channel_can_publish(channel_id)
    AND EXISTS (
        SELECT 1
        FROM public.channel_posts p
        WHERE p.id = post_id
          AND p.channel_id = public.channel_post_reactions.channel_id
    )
);
