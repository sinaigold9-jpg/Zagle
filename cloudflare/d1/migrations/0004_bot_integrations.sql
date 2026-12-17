-- Zagle external bot integration foundations.
-- Additive migration: preserves existing conversations, messages, and bots.

PRAGMA foreign_keys = ON;

-- Explicitly bind each bot to conversations where it is allowed to operate.
CREATE TABLE IF NOT EXISTS bot_conversations (
    bot_id TEXT NOT NULL
        REFERENCES bots(id) ON DELETE CASCADE,
    conversation_id TEXT NOT NULL
        REFERENCES conversations(id) ON DELETE CASCADE,
    linked_by_user_id TEXT NOT NULL,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    PRIMARY KEY (bot_id, conversation_id)
);

CREATE INDEX IF NOT EXISTS idx_bot_conversations_conversation
    ON bot_conversations(conversation_id, bot_id);

-- Store only a cryptographic hash of each integration secret.
CREATE TABLE IF NOT EXISTS bot_integration_secrets (
    id TEXT PRIMARY KEY NOT NULL,
    bot_id TEXT NOT NULL
        REFERENCES bots(id) ON DELETE CASCADE,
    secret_hash TEXT NOT NULL UNIQUE,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    revoked_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_bot_integration_secrets_active
    ON bot_integration_secrets(bot_id, created_at DESC)
    WHERE revoked_at IS NULL;

-- Outbox for external bot message events.
CREATE TABLE IF NOT EXISTS bot_webhook_events (
    id TEXT PRIMARY KEY NOT NULL,
    bot_id TEXT NOT NULL
        REFERENCES bots(id) ON DELETE CASCADE,
    conversation_id TEXT NOT NULL
        REFERENCES conversations(id) ON DELETE CASCADE,
    message_id TEXT NOT NULL
        REFERENCES messages(id) ON DELETE CASCADE,
    event_type TEXT NOT NULL DEFAULT 'message.created'
        CHECK (event_type IN ('message.created')),
    payload_json TEXT NOT NULL
        CHECK (json_valid(payload_json)),
    status TEXT NOT NULL DEFAULT 'pending'
        CHECK (status IN ('pending', 'delivered', 'failed')),
    attempt_count INTEGER NOT NULL DEFAULT 0
        CHECK (attempt_count >= 0),
    next_attempt_at TEXT,
    last_error TEXT,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    delivered_at TEXT,
    UNIQUE (bot_id, message_id, event_type)
);

CREATE INDEX IF NOT EXISTS idx_bot_webhook_events_due
    ON bot_webhook_events(status, next_attempt_at, created_at);

CREATE INDEX IF NOT EXISTS idx_bot_webhook_events_bot_created
    ON bot_webhook_events(bot_id, created_at DESC);

-- Prevent duplicate replies from an external integration.
CREATE TABLE IF NOT EXISTS bot_reply_receipts (
    bot_id TEXT NOT NULL
        REFERENCES bots(id) ON DELETE CASCADE,
    idempotency_key TEXT NOT NULL
        CHECK (length(idempotency_key) BETWEEN 1 AND 200),
    conversation_id TEXT NOT NULL
        REFERENCES conversations(id) ON DELETE CASCADE,
    message_id TEXT NOT NULL
        REFERENCES messages(id) ON DELETE CASCADE,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    PRIMARY KEY (bot_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_bot_reply_receipts_message
    ON bot_reply_receipts(message_id);
