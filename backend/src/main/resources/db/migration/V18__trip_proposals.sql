-- A proposed change to a saved trip: what the owner was shown before pressing Apply.
-- Apply saves exactly this itinerary, and only if the trip still matches trip_fingerprint.
CREATE TABLE IF NOT EXISTS trip_proposals (
    id BIGSERIAL PRIMARY KEY,
    trip_id BIGINT NOT NULL REFERENCES saved_trips(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPLIED')),
    edits JSONB NOT NULL,
    proposed_itinerary JSONB NOT NULL,
    summary JSONB NOT NULL,
    trip_fingerprint VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    applied_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_trip_proposals_trip ON trip_proposals(trip_id, status);
CREATE INDEX IF NOT EXISTS idx_trip_proposals_user ON trip_proposals(user_id);

-- See V11: every table is closed to Supabase's public API roles.
ALTER TABLE trip_proposals ENABLE ROW LEVEL SECURITY;
