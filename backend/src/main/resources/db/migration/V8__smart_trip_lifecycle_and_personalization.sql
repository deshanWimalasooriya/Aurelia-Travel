-- Phase 3: Smart Trip Lifecycle, Live GPS Tracking, Behavior Events & Personalization Profiles

-- 1. Extend saved_trips cleanly (idempotent)
ALTER TABLE saved_trips
    ADD COLUMN IF NOT EXISTS title VARCHAR(180) NOT NULL DEFAULT 'Aurelia Surprise Trip',
    ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'SAVED',
    ADD COLUMN IF NOT EXISTS accommodation_description TEXT,
    ADD COLUMN IF NOT EXISTS itinerary_json JSONB,
    ADD COLUMN IF NOT EXISTS started_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS completed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS current_stop_index INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_known_lat DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS last_known_lng DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS last_location_updated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS reused_from_trip_id BIGINT REFERENCES saved_trips(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_saved_trips_user_status ON saved_trips (user_id, status);

-- 2. Per-user dynamic travel persona & behavioral profile
CREATE TABLE IF NOT EXISTS user_preference_profiles (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    luxury_affinity_score DOUBLE PRECISION NOT NULL DEFAULT 0.5,
    avg_preferred_hotel_price DOUBLE PRECISION,
    vibe_weights JSONB NOT NULL DEFAULT '{"chill": 0.5, "calm": 0.5, "adventure": 0.5, "culture": 0.5, "nature": 0.5, "beach": 0.5, "romantic": 0.5, "luxury": 0.5}'::jsonb,
    preferred_amenities JSONB NOT NULL DEFAULT '{}'::jsonb,
    total_edits_tracked INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 3. Implicit behavioral event log for LightGBM retraining & personalization audit
CREATE TABLE IF NOT EXISTS trip_behavior_events (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
    trip_id BIGINT REFERENCES saved_trips(id) ON DELETE SET NULL,
    event_type VARCHAR(30) NOT NULL,
    previous_item_json JSONB,
    new_item_json JSONB,
    price_delta DOUBLE PRECISION DEFAULT 0.0,
    tier_delta INTEGER DEFAULT 0,
    inferred_signals JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_trip_behavior_user_created ON trip_behavior_events (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_trip_behavior_trip_id ON trip_behavior_events (trip_id);

-- 4. Varied nightly room rates per Sri Lankan hotel (consolidated into V8)
UPDATE rooms r
SET price_per_night = CASE h.name
    WHEN 'Nine Skies Mountain Villa' THEN 185.00
    WHEN 'Ella Cloud Ridge Cabins' THEN 135.00
    WHEN 'Galle Heritage Courtyard' THEN 220.00
    WHEN 'Unawatuna Reef Pavilion' THEN 155.00
    WHEN 'Kandy Royal Lakeview Hotel' THEN 165.00
    WHEN 'Hanthana Mist Boutique' THEN 160.00
    WHEN 'Sigiriya Sanctuary Lodge' THEN 240.00
    WHEN 'Mirissa Palm Cove Suites' THEN 175.00
    WHEN 'Nuwara Eliya Grand Tea Manor' THEN 195.00
    WHEN 'Colombo Harbourfront Residence' THEN 190.00
    ELSE 145.00
END
FROM hotels h
WHERE r.hotel_id = h.id
  AND r.room_type = 'Standard';

UPDATE rooms r
SET price_per_night = CASE h.name
    WHEN 'Nine Skies Mountain Villa' THEN 275.00
    WHEN 'Ella Cloud Ridge Cabins' THEN 195.00
    WHEN 'Galle Heritage Courtyard' THEN 320.00
    WHEN 'Unawatuna Reef Pavilion' THEN 230.00
    WHEN 'Kandy Royal Lakeview Hotel' THEN 245.00
    WHEN 'Hanthana Mist Boutique' THEN 235.00
    WHEN 'Sigiriya Sanctuary Lodge' THEN 340.00
    WHEN 'Mirissa Palm Cove Suites' THEN 260.00
    WHEN 'Nuwara Eliya Grand Tea Manor' THEN 290.00
    WHEN 'Colombo Harbourfront Residence' THEN 280.00
    ELSE 215.00
END
FROM hotels h
WHERE r.hotel_id = h.id
  AND r.room_type = 'Deluxe';

-- 5. Populate realistic hotel_amenities links for NLP description matching
INSERT INTO hotel_amenities (hotel_id, amenity_id)
SELECT h.id, a.id
FROM hotels h
JOIN amenities a ON (
    (h.name = 'Nine Skies Mountain Villa' AND a.name IN ('Infinity Pool', 'Mountain View', 'Breakfast Included', 'Spa & Ayurveda', 'Free Wi-Fi')) OR
    (h.name = 'Ella Cloud Ridge Cabins' AND a.name IN ('Mountain View', 'Breakfast Included', 'Free Parking', 'Free Wi-Fi')) OR
    (h.name = 'Galle Heritage Courtyard' AND a.name IN ('Infinity Pool', 'Spa & Ayurveda', 'Air Conditioning', 'Breakfast Included', 'Free Wi-Fi')) OR
    (h.name = 'Unawatuna Reef Pavilion' AND a.name IN ('Beachfront Access', 'Air Conditioning', 'Breakfast Included', 'Free Wi-Fi')) OR
    (h.name = 'Kandy Royal Lakeview Hotel' AND a.name IN ('Air Conditioning', 'Breakfast Included', 'Free Parking', 'Free Wi-Fi')) OR
    (h.name = 'Hanthana Mist Boutique' AND a.name IN ('Infinity Pool', 'Mountain View', 'Spa & Ayurveda', 'Free Wi-Fi')) OR
    (h.name = 'Sigiriya Sanctuary Lodge' AND a.name IN ('Infinity Pool', 'Spa & Ayurveda', 'Air Conditioning', 'Breakfast Included', 'Free Parking')) OR
    (h.name = 'Mirissa Palm Cove Suites' AND a.name IN ('Beachfront Access', 'Infinity Pool', 'Air Conditioning', 'Free Wi-Fi')) OR
    (h.name = 'Nuwara Eliya Grand Tea Manor' AND a.name IN ('Mountain View', 'Spa & Ayurveda', 'Breakfast Included', 'Free Parking', 'Free Wi-Fi')) OR
    (h.name = 'Colombo Harbourfront Residence' AND a.name IN ('Infinity Pool', 'Air Conditioning', 'Spa & Ayurveda', 'Free Wi-Fi'))
)
ON CONFLICT DO NOTHING;
