-- Phase 2: ML-Ready Tourist Locations, Weather Cache, Saved Trips & Feedback Logs

CREATE TABLE IF NOT EXISTS tourist_places (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    province VARCHAR(100) NOT NULL,
    district VARCHAR(100) NOT NULL,
    city VARCHAR(120) NOT NULL,
    category VARCHAR(80) NOT NULL, -- Nature, History, Culture, Adventure, Relaxation, Beach, Wildlife
    description TEXT,
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    geog GEOGRAPHY(Point, 4326),
    vibe_tags JSONB NOT NULL DEFAULT '[]'::jsonb,
    ideal_partners JSONB NOT NULL DEFAULT '["Solo","Couple","Friends","Family"]'::jsonb,
    budget_tier VARCHAR(20) NOT NULL DEFAULT 'mid', -- budget, mid, luxury
    entry_fee_usd DECIMAL(8,2) NOT NULL DEFAULT 0.00,
    estimated_duration_mins INT NOT NULL DEFAULT 90,
    requires_own_vehicle BOOLEAN NOT NULL DEFAULT FALSE,
    road_accessibility VARCHAR(20) NOT NULL DEFAULT 'easy', -- easy, moderate, offroad
    best_time_of_day VARCHAR(20) NOT NULL DEFAULT 'any', -- morning, afternoon, sunset, evening, any
    crowd_level VARCHAR(20) NOT NULL DEFAULT 'medium', -- low, medium, high
    is_indoor BOOLEAN NOT NULL DEFAULT FALSE,
    weather_sensitivity VARCHAR(20) NOT NULL DEFAULT 'medium', -- low, medium, high
    rating DECIMAL(3,2) NOT NULL DEFAULT 4.50,
    popularity_score DECIMAL(4,2) NOT NULL DEFAULT 7.50,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    image_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_tourist_places_province ON tourist_places (province);
CREATE INDEX IF NOT EXISTS idx_tourist_places_district ON tourist_places (district);
CREATE INDEX IF NOT EXISTS idx_tourist_places_city ON tourist_places (city);
CREATE INDEX IF NOT EXISTS idx_tourist_places_active ON tourist_places (is_active);
CREATE INDEX IF NOT EXISTS idx_tourist_places_geog ON tourist_places USING GIST (geog);

CREATE TABLE IF NOT EXISTS saved_trips (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    destination_city VARCHAR(120) NOT NULL,
    start_location VARCHAR(120) NOT NULL DEFAULT 'Colombo',
    end_location VARCHAR(120) NOT NULL DEFAULT 'Colombo',
    duration_days INT NOT NULL DEFAULT 2,
    budget DECIMAL(10,2) NOT NULL DEFAULT 300.00,
    target_budget_usd DECIMAL(10,2) NOT NULL DEFAULT 300.00,
    total_estimated_cost_usd DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    partners VARCHAR(40) NOT NULL DEFAULT 'Couple',
    has_vehicle BOOLEAN NOT NULL DEFAULT FALSE,
    transport_mode VARCHAR(60) NOT NULL DEFAULT 'Public / Tuk-Tuk',
    vibes JSONB NOT NULL DEFAULT '[]'::jsonb,
    vibe VARCHAR(120),
    surprise_reason TEXT,
    weather_summary JSONB,
    share_uuid UUID NOT NULL DEFAULT uuid_generate_v4() UNIQUE,
    is_public BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_saved_trips_user_id ON saved_trips (user_id);
CREATE INDEX IF NOT EXISTS idx_saved_trips_share_uuid ON saved_trips (share_uuid);

CREATE TABLE IF NOT EXISTS trip_items (
    id BIGSERIAL PRIMARY KEY,
    trip_id BIGINT NOT NULL REFERENCES saved_trips(id) ON DELETE CASCADE,
    item_type VARCHAR(20) NOT NULL, -- HOTEL, PLACE
    reference_id BIGINT,
    title VARCHAR(255) NOT NULL,
    category VARCHAR(80),
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    day_number INT NOT NULL,
    stop_order INT NOT NULL,
    time_slot VARCHAR(60),
    duration_mins INT,
    estimated_cost_usd DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    custom_notes TEXT,
    image_url TEXT,
    weather_snapshot JSONB
);

CREATE INDEX IF NOT EXISTS idx_trip_items_trip_day_order ON trip_items (trip_id, day_number, stop_order);

CREATE TABLE IF NOT EXISTS ml_feedback_logs (
    id BIGSERIAL PRIMARY KEY,
    trip_id BIGINT REFERENCES saved_trips(id) ON DELETE SET NULL,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    destination_city VARCHAR(120),
    item_type VARCHAR(20), -- HOTEL, PLACE, TRIP
    reference_id BIGINT,
    action_type VARCHAR(30) NOT NULL, -- CONFIRMED, SWAPPED_OUT, SWAPPED_IN, DELETED, RATED
    reward_signal DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    context_snapshot JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ml_feedback_action ON ml_feedback_logs (action_type);
CREATE INDEX IF NOT EXISTS idx_ml_feedback_created ON ml_feedback_logs (created_at DESC);

CREATE TABLE IF NOT EXISTS weather_cache (
    id BIGSERIAL PRIMARY KEY,
    location_key VARCHAR(120) NOT NULL,
    forecast_date DATE NOT NULL,
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    precipitation_probability_max DECIMAL(5,2) NOT NULL DEFAULT 20.00,
    precipitation_sum DECIMAL(7,2) NOT NULL DEFAULT 0.00,
    temperature_2m_max DECIMAL(5,2) NOT NULL DEFAULT 29.00,
    weather_code INT NOT NULL DEFAULT 1,
    condition_label VARCHAR(80) NOT NULL DEFAULT 'Partly Cloudy',
    fetched_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_weather_cache_loc_date UNIQUE (location_key, forecast_date)
);

CREATE INDEX IF NOT EXISTS idx_weather_cache_fetched ON weather_cache (fetched_at DESC);
