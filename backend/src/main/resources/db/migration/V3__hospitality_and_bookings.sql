-- Phase 2: Hospitality, Inventory & Atomic Booking Engine Tables (PostgreSQL + PostGIS)

CREATE TABLE IF NOT EXISTS hotels (
    id BIGSERIAL PRIMARY KEY,
    manager_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    name VARCHAR(255) NOT NULL,
    city VARCHAR(120) NOT NULL,
    district VARCHAR(120),
    province VARCHAR(120),
    address VARCHAR(500),
    description TEXT,
    property_type VARCHAR(60) NOT NULL DEFAULT 'Hotel',
    star_rating INT DEFAULT 4,
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    geog GEOGRAPHY(Point, 4326),
    rating DECIMAL(3,2) DEFAULT 4.50,
    review_count INT NOT NULL DEFAULT 0,
    commission_rate DECIMAL(5,2) NOT NULL DEFAULT 10.00,
    pets_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    smoking_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    parties_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    min_age INT DEFAULT 18,
    damage_deposit DECIMAL(10,2) DEFAULT 0.00,
    custom_rules JSONB NOT NULL DEFAULT '[]'::jsonb,
    services JSONB NOT NULL DEFAULT '[]'::jsonb,
    languages JSONB NOT NULL DEFAULT '["English"]'::jsonb,
    accepted_payments JSONB NOT NULL DEFAULT '["Card", "Cash"]'::jsonb,
    status VARCHAR(40) NOT NULL DEFAULT 'approved', -- pending, approved, suspended
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_hotels_city ON hotels (city);
CREATE INDEX IF NOT EXISTS idx_hotels_manager_id ON hotels (manager_id);
CREATE INDEX IF NOT EXISTS idx_hotels_active_status ON hotels (is_active, status);
CREATE INDEX IF NOT EXISTS idx_hotels_geog ON hotels USING GIST (geog);

CREATE TABLE IF NOT EXISTS hotel_images (
    id BIGSERIAL PRIMARY KEY,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    image_url TEXT NOT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_hotel_images_hotel_id ON hotel_images (hotel_id);

CREATE TABLE IF NOT EXISTS amenities (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL UNIQUE,
    category VARCHAR(80) DEFAULT 'General',
    icon VARCHAR(80)
);

CREATE TABLE IF NOT EXISTS hotel_amenities (
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    amenity_id BIGINT NOT NULL REFERENCES amenities(id) ON DELETE CASCADE,
    PRIMARY KEY (hotel_id, amenity_id)
);

CREATE TABLE IF NOT EXISTS rooms (
    id BIGSERIAL PRIMARY KEY,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    room_type VARCHAR(100) NOT NULL DEFAULT 'Deluxe',
    description TEXT,
    price_per_night DECIMAL(10,2) NOT NULL,
    max_guests INT NOT NULL DEFAULT 2,
    total_quantity INT NOT NULL DEFAULT 5,
    bed_type VARCHAR(80) DEFAULT 'Queen',
    size_sqm INT DEFAULT 28,
    bathroom_type VARCHAR(80) DEFAULT 'Private En-suite',
    custom_features JSONB NOT NULL DEFAULT '[]'::jsonb,
    room_amenities JSONB NOT NULL DEFAULT '[]'::jsonb,
    bathroom_amenities JSONB NOT NULL DEFAULT '[]'::jsonb,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rooms_hotel_id ON rooms (hotel_id);
CREATE INDEX IF NOT EXISTS idx_rooms_price ON rooms (price_per_night);

CREATE TABLE IF NOT EXISTS room_images (
    id BIGSERIAL PRIMARY KEY,
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    image_url TEXT NOT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS room_availability (
    id BIGSERIAL PRIMARY KEY,
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    available_date DATE NOT NULL,
    available_quantity INT NOT NULL DEFAULT 5,
    price_override DECIMAL(10,2),
    CONSTRAINT uq_room_availability_room_date UNIQUE (room_id, available_date)
);

CREATE INDEX IF NOT EXISTS idx_room_availability_lookup ON room_availability (room_id, available_date);

CREATE TABLE IF NOT EXISTS commission_payments (
    id BIGSERIAL PRIMARY KEY,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    manager_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    amount DECIMAL(12,2) NOT NULL,
    payment_method VARCHAR(80) DEFAULT 'bank_transfer',
    status VARCHAR(40) NOT NULL DEFAULT 'pending', -- pending, paid, verified
    transaction_id VARCHAR(255),
    period_start DATE,
    period_end DATE,
    paid_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS bookings (
    id BIGSERIAL PRIMARY KEY,
    booking_reference VARCHAR(32) NOT NULL UNIQUE,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_id BIGINT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
    check_in DATE NOT NULL,
    check_out DATE NOT NULL,
    guests INT NOT NULL DEFAULT 1,
    room_count INT NOT NULL DEFAULT 1,
    total_price DECIMAL(12,2) NOT NULL,
    commission DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    commission_status VARCHAR(40) NOT NULL DEFAULT 'unpaid',
    commission_payment_id BIGINT REFERENCES commission_payments(id) ON DELETE SET NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'pending', -- pending, confirmed, cancelled, completed
    payment_method VARCHAR(60) DEFAULT 'card',
    guest_first_name VARCHAR(120),
    guest_last_name VARCHAR(120),
    guest_email VARCHAR(255),
    guest_country VARCHAR(100),
    guest_phone VARCHAR(50),
    arrival_time VARCHAR(50),
    special_requests TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_bookings_user_id ON bookings (user_id);
CREATE INDEX IF NOT EXISTS idx_bookings_hotel_id ON bookings (hotel_id);
CREATE INDEX IF NOT EXISTS idx_bookings_status ON bookings (status);

CREATE TABLE IF NOT EXISTS payment_transactions (
    id BIGSERIAL PRIMARY KEY,
    booking_id BIGINT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'USD',
    payment_method VARCHAR(60) DEFAULT 'card',
    status VARCHAR(40) NOT NULL DEFAULT 'pending', -- pending, succeeded, failed, refunded
    provider_reference VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS reviews (
    id BIGSERIAL PRIMARY KEY,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    booking_id BIGINT REFERENCES bookings(id) ON DELETE SET NULL,
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    manager_reply TEXT,
    status VARCHAR(40) NOT NULL DEFAULT 'published',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reviews_hotel_id ON reviews (hotel_id);

CREATE TABLE IF NOT EXISTS wishlists (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    hotel_id BIGINT NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_wishlist_user_hotel UNIQUE (user_id, hotel_id)
);
