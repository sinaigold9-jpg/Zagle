-- Zagle D1 migration 0002.
-- Adds a purpose to every media object so profile avatars are kept
-- separate from temporary chat media (which expires after 30 days).
-- Existing rows become 'chat', so current behavior does not change.
-- The retention cleanup job, when implemented, must skip 'avatar'.

ALTER TABLE media_objects
    ADD COLUMN purpose TEXT NOT NULL DEFAULT 'chat'
    CHECK (purpose IN ('chat', 'avatar'));

CREATE INDEX IF NOT EXISTS idx_media_objects_purpose_expiry
    ON media_objects(purpose, expires_at);
