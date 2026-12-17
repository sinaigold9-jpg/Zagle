-- Zagle bot system on Cloudflare D1.
-- Additive migration. Does not delete Supabase data.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS bots (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL
        CHECK (length(trim(name)) BETWEEN 1 AND 60),
    username TEXT NOT NULL COLLATE NOCASE UNIQUE
        CHECK (
            length(username) BETWEEN 4 AND 32
            AND lower(username) LIKE '%bot'
            AND lower(substr(username, 1, 1)) GLOB '[a-z]'
            AND username NOT GLOB '*[^A-Za-z0-9_.]*'
        ),
    description TEXT NOT NULL DEFAULT ''
        CHECK (length(description) <= 500),
    image_url TEXT
        CHECK (image_url IS NULL OR length(image_url) <= 2048),
    owner_id TEXT,
    is_system INTEGER NOT NULL DEFAULT 0
        CHECK (is_system IN (0, 1)),
    is_public INTEGER NOT NULL DEFAULT 1
        CHECK (is_public IN (0, 1)),
    integration_endpoint TEXT
        CHECK (
            integration_endpoint IS NULL
            OR length(integration_endpoint) <= 2048
        ),
    integration_enabled INTEGER NOT NULL DEFAULT 0
        CHECK (integration_enabled IN (0, 1)),
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    CHECK (
        (is_system = 1 AND owner_id IS NULL)
        OR (is_system = 0 AND owner_id IS NOT NULL)
    )
);

CREATE TABLE IF NOT EXISTS bot_commands (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    bot_id TEXT NOT NULL,
    command TEXT NOT NULL
        CHECK (length(command) BETWEEN 2 AND 33),
    response TEXT NOT NULL
        CHECK (length(trim(response)) BETWEEN 1 AND 4000),
    created_at TEXT NOT NULL
        DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    FOREIGN KEY (bot_id) REFERENCES bots(id) ON DELETE CASCADE,
    UNIQUE (bot_id, command)
);

CREATE INDEX IF NOT EXISTS idx_bots_owner_created
    ON bots(owner_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_bots_public_username
    ON bots(is_public, username COLLATE NOCASE);

CREATE INDEX IF NOT EXISTS idx_bot_commands_bot
    ON bot_commands(bot_id, command);

-- Preserve the displayed Zagl.bot identity.
-- Store its username in lowercase to satisfy validation.
INSERT OR IGNORE INTO bots (
    id, name, username, description, owner_id, is_system, is_public
) VALUES (
    'system-zagl-bot',
    'Zagl.bot',
    'zagl.bot',
    'البوت الرئيسي لزاجل ومنشئ البوتات',
    NULL,
    1,
    1
);

INSERT OR IGNORE INTO bot_commands (bot_id, command, response)
VALUES
    ('system-zagl-bot', '/start',
     'مرحبًا! أنا Zagl.bot، البوت الرئيسي لزاجل.'),
    ('system-zagl-bot', '/help',
     'استخدم /createbot لإنشاء بوت جديد.'),
    ('system-zagl-bot', '/createbot',
     'لننشئ بوتك الآن.');
