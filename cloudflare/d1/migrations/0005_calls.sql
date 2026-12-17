-- Zagle D1 migration 0005: voice / video calls (signaling only).
-- Audio and video travel peer-to-peer over WebRTC; D1 stores only the
-- call state and the short-lived signaling messages.
-- conversation_id is intentionally NOT a foreign key: chat conversations
-- still live in Supabase, not in D1.

CREATE TABLE IF NOT EXISTS calls (
    id TEXT PRIMARY KEY NOT NULL,
    conversation_id TEXT NOT NULL,
    caller_id TEXT NOT NULL,
    callee_id TEXT,
    call_type TEXT NOT NULL
        CHECK (call_type IN ('voice', 'video')),
    status TEXT NOT NULL DEFAULT 'ringing'
        CHECK (status IN (
            'ringing', 'active', 'ended',
            'rejected', 'missed', 'cancelled'
        )),
    end_reason TEXT,
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    answered_at TEXT,
    ended_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_calls_conversation_status
    ON calls(conversation_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_calls_caller_created
    ON calls(caller_id, created_at DESC);

CREATE TABLE IF NOT EXISTS call_signals (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    call_id TEXT NOT NULL
        REFERENCES calls(id) ON DELETE CASCADE,
    sender_id TEXT NOT NULL,
    signal_type TEXT NOT NULL
        CHECK (signal_type IN ('offer', 'answer', 'candidate')),
    payload TEXT NOT NULL
        CHECK (length(payload) <= 16384),
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX IF NOT EXISTS idx_call_signals_call_id
    ON call_signals(call_id, id);
