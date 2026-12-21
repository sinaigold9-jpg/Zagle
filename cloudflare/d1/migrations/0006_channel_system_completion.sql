ALTER TABLE channel_posts ADD COLUMN post_type TEXT NOT NULL DEFAULT 'text';
ALTER TABLE channel_posts ADD COLUMN pinned_at TEXT;
ALTER TABLE channel_posts ADD COLUMN updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));
ALTER TABLE channels ADD COLUMN avatar_url TEXT;
ALTER TABLE channels ADD COLUMN updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));
ALTER TABLE channel_members ADD COLUMN updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));

CREATE TABLE IF NOT EXISTS channel_post_attachments (
    id TEXT PRIMARY KEY NOT NULL,
    post_id TEXT NOT NULL REFERENCES channel_posts(id) ON DELETE CASCADE,
    channel_id TEXT NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    media_id TEXT NOT NULL,
    name TEXT NOT NULL,
    mime_type TEXT,
    size_bytes INTEGER NOT NULL DEFAULT 0 CHECK (size_bytes >= 0),
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    UNIQUE (post_id, media_id)
);

CREATE TABLE IF NOT EXISTS channel_polls (
    id TEXT PRIMARY KEY NOT NULL,
    post_id TEXT NOT NULL UNIQUE REFERENCES channel_posts(id) ON DELETE CASCADE,
    channel_id TEXT NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    question TEXT NOT NULL,
    allow_change INTEGER NOT NULL DEFAULT 0 CHECK (allow_change IN (0, 1)),
    ends_at TEXT,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE TABLE IF NOT EXISTS channel_poll_options (
    id TEXT PRIMARY KEY NOT NULL,
    poll_id TEXT NOT NULL REFERENCES channel_polls(id) ON DELETE CASCADE,
    text TEXT NOT NULL,
    position INTEGER NOT NULL DEFAULT 0,
    UNIQUE (poll_id, position)
);

CREATE TABLE IF NOT EXISTS channel_poll_votes (
    id TEXT PRIMARY KEY NOT NULL,
    poll_id TEXT NOT NULL REFERENCES channel_polls(id) ON DELETE CASCADE,
    option_id TEXT NOT NULL REFERENCES channel_poll_options(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    UNIQUE (poll_id, user_id)
);

CREATE TABLE IF NOT EXISTS channel_post_reactions (
    id TEXT PRIMARY KEY NOT NULL,
    post_id TEXT NOT NULL REFERENCES channel_posts(id) ON DELETE CASCADE,
    channel_id TEXT NOT NULL REFERENCES channels(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL,
    emoji TEXT NOT NULL CHECK (emoji IN ('👍', '❤️', '😂', '😮', '😢', '🎉')),
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    UNIQUE (post_id, user_id, emoji)
);

ALTER TABLE channel_invites ADD COLUMN revoked_at TEXT;

CREATE INDEX IF NOT EXISTS idx_channel_posts_pinned
    ON channel_posts(channel_id, pinned_at DESC, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_channel_attachments_post
    ON channel_post_attachments(post_id);
CREATE INDEX IF NOT EXISTS idx_channel_poll_votes_poll
    ON channel_poll_votes(poll_id);
CREATE INDEX IF NOT EXISTS idx_channel_reactions_post
    ON channel_post_reactions(post_id);
