-- Deep-link content support for groups.
-- Existing channel_posts remains unchanged.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS group_posts (
    id TEXT PRIMARY KEY NOT NULL,
    group_id TEXT NOT NULL
        REFERENCES groups(id) ON DELETE CASCADE,
    author_id TEXT NOT NULL,
    body TEXT NOT NULL,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX IF NOT EXISTS idx_group_posts_group_created
    ON group_posts(group_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_group_posts_author_created
    ON group_posts(author_id, created_at DESC);
