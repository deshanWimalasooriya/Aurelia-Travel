-- Phase 2: Realistic Sri Lanka Sample Seed Data (All 9 Provinces & Major Districts)

INSERT INTO platform_settings (commission_rate, support_email, maintenance_mode, office_address, contact_phone)
SELECT 10.00, 'support@aureliatravel.lk', FALSE, '42 Galle Face Center Rd, Colombo 03, Sri Lanka', '+94 11 234 5678'
WHERE NOT EXISTS (SELECT 1 FROM platform_settings);

INSERT INTO amenities (name, category, icon) VALUES
('Free Wi-Fi', 'Connectivity', 'Wifi'),
('Infinity Pool', 'Leisure', 'Waves'),
('Air Conditioning', 'Comfort', 'Wind'),
('Breakfast Included', 'Dining', 'Coffee'),
('Free Parking', 'Transport', 'Car'),
('Spa & Ayurveda', 'Wellness', 'Sparkles'),
('Mountain View', 'View', 'Mountain'),
('Beachfront Access', 'Location', 'Umbrella')
ON CONFLICT (name) DO NOTHING;

-- Sample Demo Accounts (BCrypt hash corresponds to 'Aurelia@123' - $2a$10$7EqJtq98hPqEX7fNZaFWoOhi5E0kM0M6e2w5i8J9n2hP7L3K1nH6e placeholder, overridden via registration)
INSERT INTO users (first_name, last_name, email, password_hash, role, is_verified, is_active) VALUES
('Aurelia', 'Admin', 'admin@aureliatravel.lk', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ADMIN', TRUE, TRUE),
('Nadeesha', 'Perera', 'manager@aureliatravel.lk', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'HOTEL_MANAGER', TRUE, TRUE),
('Kasun', 'Silva', 'traveler@aureliatravel.lk', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'USER', TRUE, TRUE)
ON CONFLICT (email) DO NOTHING;

-- Sample Hotels across Major Sri Lankan Hubs
INSERT INTO hotels (
    manager_id, name, city, district, province, address, description,
    property_type, star_rating, latitude, longitude, geog, rating, review_count, status, is_active
)
SELECT
    (SELECT id FROM users WHERE email = 'manager@aureliatravel.lk' LIMIT 1),
    v.name, v.city, v.district, v.province, v.address, v.description,
    v.property_type, v.star_rating, v.lat, v.lng,
    ST_SetSRID(ST_MakePoint(v.lng, v.lat), 4326)::geography,
    v.rating, v.review_count, 'approved', TRUE
FROM (VALUES
    ('Nine Skies Mountain Villa', 'Ella', 'Badulla', 'Uva', 'Demodara Estate Rd, Ella', 'Misty tea-estate boutique stay overlooking Ella Gap and tea plantations.', 'Boutique Hotel', 5, 6.8667000, 81.0466000, 4.85, 142),
    ('Ella Cloud Ridge Cabins', 'Ella', 'Badulla', 'Uva', 'Passara Rd, Ella', 'Cozy wooden eco-cabins with panoramic ridge views and fireplace lounge.', 'Eco Lodge', 4, 6.8752000, 81.0535000, 4.65, 98),
    ('Galle Heritage Courtyard', 'Galle', 'Galle', 'Southern', 'Church St, Galle Fort', 'Restored 17th-century Dutch colonial manor inside UNESCO Galle Fort.', 'Heritage Hotel', 5, 6.0268000, 80.2175000, 4.90, 210),
    ('Unawatuna Reef Pavilion', 'Galle', 'Galle', 'Southern', 'Yaddehimulla Rd, Unawatuna', 'Breezy coastal retreat steps away from calm snorkeling coves.', 'Resort', 4, 6.0112000, 80.2491000, 4.55, 118),
    ('Kandy Royal Lakeview Hotel', 'Kandy', 'Kandy', 'Central', 'Sangaraja Mawatha, Kandy', 'Upscale lakeside hotel minutes from the Temple of the Sacred Tooth Relic.', 'Hotel', 4, 7.2912000, 80.6401000, 4.62, 175),
    ('Hanthana Mist Boutique', 'Kandy', 'Kandy', 'Central', 'Upper Hanthana Rd, Kandy', 'Quiet hillside sanctuary surrounded by Hanthana forest reserve.', 'Boutique Hotel', 4, 7.2654000, 80.6258000, 4.74, 86),
    ('Sigiriya Sanctuary Lodge', 'Sigiriya', 'Matale', 'Central', 'Inamaluwa-Sigiriya Rd, Sigiriya', 'Forest pavilions facing the ancient Lion Rock fortress.', 'Resort', 5, 7.9510000, 80.7420000, 4.82, 164),
    ('Mirissa Palm Cove Suites', 'Mirissa', 'Matara', 'Southern', 'Beachfront Lane, Mirissa', 'Boutique beachfront suites ideal for whale-watching mornings and sunset drinks.', 'Boutique Hotel', 4, 5.9483000, 80.4590000, 4.71, 134),
    ('Nuwara Eliya Grand Tea Manor', 'Nuwara Eliya', 'Nuwara Eliya', 'Central', 'Grand Hotel Rd, Nuwara Eliya', 'Classic colonial hill-country manor with manicured gardens and high tea.', 'Heritage Hotel', 5, 6.9685000, 80.7661000, 4.78, 152),
    ('Colombo Harbourfront Residence', 'Colombo', 'Colombo', 'Western', 'Galle Face Terrace, Colombo 03', 'Modern urban luxury hotel with oceanfront sunsets and rooftop infinity pool.', 'Hotel', 5, 6.9242000, 79.8448000, 4.70, 240)
) AS v(name, city, district, province, address, description, property_type, star_rating, lat, lng, rating, review_count)
WHERE NOT EXISTS (SELECT 1 FROM hotels h WHERE h.name = v.name);

-- Seed Rooms for all seeded hotels
INSERT INTO rooms (hotel_id, name, room_type, description, price_per_night, max_guests, total_quantity, bed_type, size_sqm)
SELECT h.id, r.room_name, r.room_type, 'Spacious air-conditioned suite with curated Sri Lankan furnishings.',
       r.price, r.guests, 8, r.bed, r.size_sqm
FROM hotels h
CROSS JOIN (VALUES
    ('Standard Garden Room', 'Standard', 75.00, 2, 'Queen', 28),
    ('Deluxe Panorama Suite', 'Deluxe', 135.00, 3, 'King', 42)
) AS r(room_name, room_type, price, guests, bed, size_sqm)
WHERE NOT EXISTS (
    SELECT 1 FROM rooms rm WHERE rm.hotel_id = h.id AND rm.name = r.room_name
);

-- Seed 60-day room_availability window from today
INSERT INTO room_availability (room_id, available_date, available_quantity)
SELECT rm.id, (CURRENT_DATE + gs.day_offset)::date, rm.total_quantity
FROM rooms rm
CROSS JOIN generate_series(0, 60) AS gs(day_offset)
ON CONFLICT (room_id, available_date) DO NOTHING;

-- Seed Realistic ML-Ready Tourist Places across ALL 9 Sri Lankan Provinces & Major Districts
INSERT INTO tourist_places (
    name, province, district, city, category, description,
    latitude, longitude, geog, vibe_tags, ideal_partners, budget_tier,
    entry_fee_usd, estimated_duration_mins, requires_own_vehicle, road_accessibility,
    best_time_of_day, crowd_level, is_indoor, weather_sensitivity, rating, popularity_score, is_active, image_url
)
SELECT
    p.name, p.province, p.district, p.city, p.category, p.description,
    p.lat, p.lng, ST_SetSRID(ST_MakePoint(p.lng, p.lat), 4326)::geography,
    p.vibe_tags::jsonb, p.ideal_partners::jsonb, p.budget_tier,
    p.fee, p.mins, p.own_veh, p.road, p.tod, p.crowd, p.indoor, p.wsens, p.rating, p.pop, TRUE, p.img
FROM (VALUES
    -- Central Province (Kandy, Matale/Sigiriya, Nuwara Eliya)
    ('Temple of the Sacred Tooth Relic', 'Central', 'Kandy', 'Kandy', 'Culture', 'Historic Buddhist temple housing the sacred tooth relic; richly carved indoor halls.', 7.2936000, 80.6413000, '["Culture","Calm","Romantic"]', '["Solo","Couple","Friends","Family"]', 'budget', 8.00, 120, FALSE, 'easy', 'morning', 'high', TRUE, 'low', 4.90, 9.60, 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?w=800'),
    ('Royal Botanic Gardens Peradeniya', 'Central', 'Kandy', 'Kandy', 'Nature', 'Vast colonial botanical garden along the Mahaweli River with orchid house.', 7.2683000, 80.5966000, '["Chill","Calm","Nature"]', '["Couple","Family","Solo"]', 'budget', 10.00, 150, FALSE, 'easy', 'morning', 'medium', FALSE, 'medium', 4.75, 8.90, 'https://images.unsplash.com/photo-1596402184320-417e7178b2cd?w=800'),
    ('Udawattakele Tea Lounge & Heritage Museum', 'Central', 'Kandy', 'Kandy', 'Culture', 'Cozy indoor museum and artisan tea tasting overlooking Kandy hills.', 7.2981000, 80.6442000, '["Chill","Calm","Culture"]', '["Solo","Couple"]', 'mid', 6.00, 90, FALSE, 'easy', 'afternoon', 'low', TRUE, 'low', 4.60, 7.80, 'https://images.unsplash.com/photo-1544787219-7f47ccb76574?w=800'),
    ('Sigiriya Lion Rock Fortress', 'Central', 'Matale', 'Sigiriya', 'History', '5th-century sky citadel and royal water gardens rising 200m above the jungle.', 7.9570000, 80.7603000, '["Adventure","Culture","Nature"]', '["Solo","Couple","Friends","Family"]', 'luxury', 36.00, 210, FALSE, 'easy', 'morning', 'high', FALSE, 'high', 4.95, 9.90, 'https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800'),
    ('Pidurangala Rock Sunrise Trail', 'Central', 'Matale', 'Sigiriya', 'Adventure', 'Scenic boulder climb offering panoramic sunrise views facing Lion Rock.', 7.9660000, 80.7618000, '["Adventure","Nature","Chill"]', '["Solo","Couple","Friends"]', 'budget', 4.00, 120, TRUE, 'moderate', 'morning', 'medium', FALSE, 'high', 4.85, 9.20, 'https://images.unsplash.com/photo-1580834341580-8c17a3a630ca?w=800'),
    ('Dambulla Royal Cave Temple', 'Central', 'Matale', 'Sigiriya', 'Culture', 'UNESCO rock cave complex filled with ancient murals and statues, sheltered indoors.', 7.8567000, 80.6491000, '["Culture","Calm"]', '["Solo","Couple","Family"]', 'budget', 8.00, 110, FALSE, 'easy', 'afternoon', 'medium', TRUE, 'low', 4.80, 9.00, 'https://images.unsplash.com/photo-1625736300986-2a1d1f2f0d92?w=800'),
    ('Pedro Tea Estate & Factory Tour', 'Central', 'Nuwara Eliya', 'Nuwara Eliya', 'Culture', 'Working misty highland tea factory with covered tasting veranda.', 6.9602000, 80.7932000, '["Chill","Calm","Culture"]', '["Solo","Couple","Family"]', 'budget', 5.00, 90, FALSE, 'easy', 'morning', 'low', TRUE, 'low', 4.65, 8.40, 'https://images.unsplash.com/photo-1587595431973-160d0d94add1?w=800'),
    ('Gregory Lake Promenade & Boat Ride', 'Central', 'Nuwara Eliya', 'Nuwara Eliya', 'Relaxation', 'Calm highland lakeside lawns with swan boats and warm cafes.', 6.9566000, 80.7793000, '["Chill","Calm","Romantic"]', '["Couple","Family","Friends"]', 'budget', 3.00, 100, FALSE, 'easy', 'sunset', 'medium', FALSE, 'medium', 4.55, 8.20, 'https://images.unsplash.com/photo-1566296314736-6eaac1ca0cb9?w=800'),
    ('Horton Plains & Worlds End', 'Central', 'Nuwara Eliya', 'Nuwara Eliya', 'Nature', 'Cloud forest plateau hike leading to a dramatic 880m escarpment drop.', 6.8096000, 80.8023000, '["Adventure","Nature"]', '["Solo","Couple","Friends"]', 'mid', 32.00, 240, TRUE, 'moderate', 'morning', 'medium', FALSE, 'high', 4.88, 9.10, 'https://images.unsplash.com/photo-1519681393784-d120267933ba?w=800'),

    -- Uva Province (Badulla / Ella, Monaragala)
    ('Nine Arches Bridge Demodara', 'Uva', 'Badulla', 'Ella', 'Culture', 'Iconic colonial stone railway viaduct surrounded by emerald tea slopes.', 6.8768000, 81.0608000, '["Chill","Nature","Romantic"]', '["Solo","Couple","Friends","Family"]', 'budget', 0.00, 90, FALSE, 'easy', 'morning', 'high', FALSE, 'medium', 4.88, 9.50, 'https://images.unsplash.com/photo-1546708973-b339540b5162?w=800'),
    ('Little Adams Peak Ridge Walk', 'Uva', 'Badulla', 'Ella', 'Nature', 'Gentle tea-trail hike with sweeping sunset views over Ella Gap.', 6.8682000, 81.0574000, '["Nature","Adventure","Chill"]', '["Solo","Couple","Friends"]', 'budget', 0.00, 110, FALSE, 'easy', 'sunset', 'medium', FALSE, 'high', 4.82, 9.10, 'https://images.unsplash.com/photo-1501785888041-af3ef285b470?w=800'),
    ('Halpewatte Tea Factory Experience', 'Uva', 'Badulla', 'Ella', 'Culture', 'Indoor highland tea craft tour and warm Ceylon tea sampling ideal on rainy days.', 6.8931000, 81.0510000, '["Calm","Chill","Culture"]', '["Solo","Couple","Family"]', 'budget', 7.00, 90, TRUE, 'easy', 'afternoon', 'low', TRUE, 'low', 4.70, 8.30, 'https://images.unsplash.com/photo-1556742049-0cfed4f6a45d?w=800'),
    ('Ravana Falls & Cave Trail', 'Uva', 'Badulla', 'Ella', 'Nature', 'Cascading mountain waterfall just south of Ella town.', 6.8409000, 81.0543000, '["Nature","Chill"]', '["Couple","Friends","Family"]', 'budget', 0.00, 60, FALSE, 'easy', 'afternoon', 'medium', FALSE, 'medium', 4.45, 8.00, 'https://images.unsplash.com/photo-1432405972618-c60b0225b8f9?w=800'),
    ('Gal Oya Safari & Buduruwagala Rock Carvings', 'Uva', 'Monaragala', 'Wellawaya', 'History', 'Colossal 9th-century rock-cut Buddha reliefs in quiet jungle.', 6.6901000, 81.0785000, '["Culture","Calm","Nature"]', '["Couple","Family","Solo"]', 'budget', 5.00, 90, TRUE, 'moderate', 'morning', 'low', FALSE, 'medium', 4.72, 7.60, 'https://images.unsplash.com/photo-1509233725247-49e657c54213?w=800'),

    -- Southern Province (Galle, Matara/Mirissa, Hambantota)
    ('Galle Fort Ramparts & Lighthouse', 'Southern', 'Galle', 'Galle', 'History', '17th-century coastal ramparts with ocean breeze, boutique cafes, and lighthouse.', 6.0246000, 80.2194000, '["Chill","Culture","Romantic"]', '["Solo","Couple","Friends","Family"]', 'budget', 0.00, 120, FALSE, 'easy', 'sunset', 'high', FALSE, 'medium', 4.90, 9.70, 'https://images.unsplash.com/photo-1586861635167-e5223aadc9fe?w=800'),
    ('Galle Maritime Archaeology Museum', 'Southern', 'Galle', 'Galle', 'History', 'Airy Dutch warehouse museum exhibiting Silk Road shipwrecks.', 6.0261000, 80.2165000, '["Culture","Calm"]', '["Solo","Couple","Family"]', 'budget', 4.00, 75, FALSE, 'easy', 'afternoon', 'low', TRUE, 'low', 4.55, 7.90, 'https://images.unsplash.com/photo-1566127444979-b3d2b654e3d7?w=800'),
    ('Coconut Tree Hill Mirissa', 'Southern', 'Matara', 'Mirissa', 'Beach', 'Iconic red-cliff palm grove overlooking turquoise Indian Ocean swells.', 5.9438000, 80.4648000, '["Beach","Chill","Romantic"]', '["Couple","Friends","Solo"]', 'budget', 0.00, 75, FALSE, 'easy', 'sunset', 'high', FALSE, 'high', 4.76, 9.30, 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?w=800'),
    ('Mirissa Secret Beach Cove', 'Southern', 'Matara', 'Mirissa', 'Beach', 'Sheltered lagoon and palm-lined cove ideal for calm afternoon swims.', 5.9495000, 80.4495000, '["Beach","Calm","Romantic"]', '["Couple","Solo"]', 'budget', 0.00, 120, FALSE, 'moderate', 'morning', 'low', FALSE, 'high', 4.82, 8.80, 'https://images.unsplash.com/photo-1519046904884-53103b34b206?w=800'),
    ('Yala National Park Wildlife Gate', 'Southern', 'Hambantota', 'Tissamaharama', 'Wildlife', 'Premier Sri Lankan safari park renowned for leopards, elephants, and coastal lagoons.', 6.3712000, 81.3910000, '["Adventure","Nature"]', '["Couple","Friends","Family"]', 'luxury', 48.00, 240, TRUE, 'offroad', 'morning', 'medium', FALSE, 'medium', 4.86, 9.40, 'https://images.unsplash.com/photo-1516426122078-c23e76319801?w=800'),

    -- Western Province (Colombo, Gampaha, Kalutara)
    ('Colombo National Museum', 'Western', 'Colombo', 'Colombo', 'Culture', 'Grand colonial museum showcasing royal Kandyan regalia and ancient Sri Lankan art.', 6.9107000, 79.8609000, '["Culture","Calm"]', '["Solo","Couple","Family"]', 'budget', 6.00, 120, FALSE, 'easy', 'afternoon', 'low', TRUE, 'low', 4.68, 8.60, 'https://images.unsplash.com/photo-1582555172866-f73bb12a2ab3?w=800'),
    ('Galle Face Green Oceanfront Walk', 'Western', 'Colombo', 'Colombo', 'Relaxation', 'Breezy oceanfront promenade famous for sunsets and street food.', 6.9255000, 79.8442000, '["Chill","Romantic","Beach"]', '["Solo","Couple","Friends","Family"]', 'budget', 0.00, 90, FALSE, 'easy', 'sunset', 'high', FALSE, 'medium', 4.58, 8.90, 'https://images.unsplash.com/photo-1577717903315-1691ae25ab3f?w=800'),
    ('Negombo Lagoon Eco Mangrove Tour', 'Western', 'Gampaha', 'Negombo', 'Nature', 'Tranquil boat cruise through coastal mangroves and fishing islets.', 7.1856000, 79.8414000, '["Calm","Nature","Chill"]', '["Couple","Family","Friends"]', 'mid', 18.00, 120, FALSE, 'easy', 'morning', 'low', FALSE, 'medium', 4.52, 7.70, 'https://images.unsplash.com/photo-1505118380757-91f5f5632de0?w=800'),
    ('Brief Garden by Bevis Bawa', 'Western', 'Kalutara', 'Bentota', 'Nature', 'Sculpture-filled modernist tropical estate hidden in Kalutara countryside.', 6.4252000, 80.0445000, '["Calm","Romantic","Culture"]', '["Couple","Solo"]', 'mid', 12.00, 100, TRUE, 'easy', 'morning', 'low', FALSE, 'medium', 4.74, 8.00, 'https://images.unsplash.com/photo-1585320806297-9794b3e4eeae?w=800'),

    -- North Central Province (Anuradhapura, Polonnaruwa)
    ('Ruwanwelisaya & Sacred Bodhi Precinct', 'North Central', 'Anuradhapura', 'Anuradhapura', 'History', 'Ancient UNESCO white stupa and 2,300-year-old Sacred Sri Maha Bodhi.', 8.3499000, 80.3964000, '["Culture","Calm","History"]', '["Solo","Couple","Family"]', 'mid', 25.00, 150, FALSE, 'easy', 'morning', 'medium', FALSE, 'medium', 4.92, 9.30, 'https://images.unsplash.com/photo-1588598198321-9735fd52455b?w=800'),
    ('Polonnaruwa Ancient Quadrangle', 'North Central', 'Polonnaruwa', 'Polonnaruwa', 'History', 'Cycling-friendly medieval royal capital of stone temples and Gal Vihara statues.', 7.9477000, 81.0014000, '["Culture","Adventure","History"]', '["Solo","Couple","Friends","Family"]', 'mid', 25.00, 180, FALSE, 'easy', 'morning', 'medium', FALSE, 'medium', 4.88, 9.00, 'https://images.unsplash.com/photo-1609137144813-7d9921338f24?w=800'),

    -- Northern Province (Jaffna)
    ('Jaffna Dutch Fort & Library', 'Northern', 'Jaffna', 'Jaffna', 'History', 'Star-shaped coastal limestone fortress beside Jaffna iconic white public library.', 9.6621000, 80.0087000, '["Culture","Calm"]', '["Solo","Couple","Family"]', 'budget', 0.00, 120, FALSE, 'easy', 'sunset', 'low', FALSE, 'medium', 4.71, 8.20, 'https://images.unsplash.com/photo-1548013146-72479768bada?w=800'),
    ('Nallur Kandaswamy Kovil', 'Northern', 'Jaffna', 'Jaffna', 'Culture', 'Golden-gopuram Hindu temple with serene pillared courtyards.', 9.6744000, 80.0294000, '["Culture","Calm"]', '["Solo","Couple","Family"]', 'budget', 0.00, 90, FALSE, 'easy', 'morning', 'medium', TRUE, 'low', 4.85, 8.70, 'https://images.unsplash.com/photo-1582510003544-4d00b7f74220?w=800'),

    -- Eastern Province (Trincomalee, Batticaloa, Ampara)
    ('Nilaveli & Pigeon Island Reef', 'Eastern', 'Trincomalee', 'Trincomalee', 'Beach', 'Crystal-clear east coast coral sanctuary ideal for snorkeling.', 8.7031000, 81.1932000, '["Beach","Adventure","Nature"]', '["Couple","Friends","Family"]', 'mid', 20.00, 180, FALSE, 'easy', 'morning', 'medium', FALSE, 'high', 4.80, 8.90, 'https://images.unsplash.com/photo-1544551763-46a013bb70d5?w=800'),
    ('Pasikudah Bay Shallow Lagoon', 'Eastern', 'Batticaloa', 'Pasikudah', 'Beach', 'Mile-wide calm turquoise bay with shallow wading waters.', 7.9261000, 81.5612000, '["Beach","Calm","Chill"]', '["Couple","Family"]', 'budget', 0.00, 150, TRUE, 'easy', 'morning', 'low', FALSE, 'high', 4.74, 8.30, 'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?w=800'),
    ('Arugam Bay Surf Point', 'Eastern', 'Ampara', 'Arugam Bay', 'Beach', 'Laid-back surf bay and bohemian beach cafes.', 6.8404000, 81.8369000, '["Beach","Adventure","Chill"]', '["Solo","Friends","Couple"]', 'budget', 0.00, 150, TRUE, 'easy', 'morning', 'medium', FALSE, 'high', 4.78, 8.80, 'https://images.unsplash.com/photo-1502680390469-be75c86b636f?w=800'),

    -- North Western Province (Kurunegala, Puttalam)
    ('Yapahuwa Rock Fortress', 'North Western', 'Kurunegala', 'Yapahuwa', 'History', '13th-century stone staircase citadel and museum tucked in tranquil forest.', 7.8301000, 80.3156000, '["Culture","Adventure"]', '["Solo","Couple","Family"]', 'budget', 5.00, 120, TRUE, 'moderate', 'morning', 'low', FALSE, 'medium', 4.70, 7.50, 'https://images.unsplash.com/photo-1586613835341-78c143aef52c?w=800'),
    ('Kalpitiya Dolphin & Lagoon Point', 'North Western', 'Puttalam', 'Kalpitiya', 'Beach', 'Kitesurfing peninsula and calm coastal lagoon wildlife cruises.', 8.2345000, 79.7662000, '["Beach","Adventure","Nature"]', '["Couple","Friends"]', 'mid', 22.00, 180, TRUE, 'moderate', 'morning', 'low', FALSE, 'high', 4.65, 7.90, 'https://images.unsplash.com/photo-1519046904884-53103b34b206?w=800'),

    -- Sabaragamuwa Province (Ratnapura, Kegalle)
    ('Sinharaja Rainforest Eco Trail', 'Sabaragamuwa', 'Ratnapura', 'Deniyaya', 'Nature', 'UNESCO primary tropical rainforest brimming with endemic birds and waterfalls.', 6.4046000, 80.4222000, '["Nature","Adventure"]', '["Solo","Couple","Friends"]', 'mid', 15.00, 210, TRUE, 'offroad', 'morning', 'low', FALSE, 'medium', 4.86, 8.60, 'https://images.unsplash.com/photo-1511497584788-876760111969?w=800'),
    ('Pinnawala Millennium Elephant Sanctuary', 'Sabaragamuwa', 'Kegalle', 'Kegalle', 'Wildlife', 'Ethical riverside elephant sanctuary and covered educational gallery.', 7.2995000, 80.3845000, '["Nature","Chill","Culture"]', '["Family","Couple","Friends"]', 'mid', 15.00, 120, FALSE, 'easy', 'morning', 'medium', FALSE, 'medium', 4.50, 8.10, 'https://images.unsplash.com/photo-1557050543-4d5f4e07ef46?w=800')
) AS p(name, province, district, city, category, description, lat, lng, vibe_tags, ideal_partners, budget_tier, fee, mins, own_veh, road, tod, crowd, indoor, wsens, rating, pop, img)
WHERE NOT EXISTS (SELECT 1 FROM tourist_places tp WHERE tp.name = p.name);
