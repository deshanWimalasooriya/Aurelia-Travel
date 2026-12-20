-- Trip assistant: conversations, and the counters behind its limits.
CREATE TABLE IF NOT EXISTS assistant_messages (
    id BIGSERIAL PRIMARY KEY,
    trip_id BIGINT NOT NULL REFERENCES saved_trips(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content TEXT NOT NULL,
    suggestions TEXT, -- JSON: places and hotels found for this reply, so "yes" can refer to them
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_assistant_messages_trip ON assistant_messages(trip_id, user_id, id);
CREATE INDEX IF NOT EXISTS idx_assistant_messages_user ON assistant_messages(user_id);
CREATE INDEX IF NOT EXISTS idx_assistant_messages_created ON assistant_messages(created_at);

-- One row per traveller and day (UTC).
CREATE TABLE IF NOT EXISTS assistant_usage (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day DATE NOT NULL,
    messages INT NOT NULL DEFAULT 0,
    input_tokens BIGINT NOT NULL DEFAULT 0,
    output_tokens BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, day)
);

-- Separate from the per-traveller rows, so deleting an account doesn't lower the month's spending.
CREATE TABLE IF NOT EXISTS assistant_spending (
    month DATE PRIMARY KEY,
    spent_usd NUMERIC(12,6) NOT NULL DEFAULT 0 -- includes amounts reserved for running calls
);

-- See V11: every table is closed to Supabase's public API roles.
ALTER TABLE assistant_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE assistant_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE assistant_spending ENABLE ROW LEVEL SECURITY;
