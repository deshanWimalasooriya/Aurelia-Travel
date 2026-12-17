-- Phase 2/Hosting Fix: Populate hotel_images, room_images, hotel_amenities, and complete platform_settings
-- (Never modify already-applied V1..V6 migrations)

-- 1. Ensure platform_settings has complete footer & contact details
UPDATE platform_settings
SET
    office_address = COALESCE(NULLIF(office_address, ''), '42 Galle Face Center Rd, Colombo 03, Sri Lanka'),
    contact_phone  = COALESCE(NULLIF(contact_phone, ''), '+94 11 234 5678'),
    support_email  = COALESCE(NULLIF(support_email, ''), 'support@aureliatravel.lk'),
    facebook_url   = COALESCE(NULLIF(facebook_url, ''), 'https://facebook.com/aureliatravel'),
    twitter_url    = COALESCE(NULLIF(twitter_url, ''), 'https://x.com/aureliatravel'),
    instagram_url  = COALESCE(NULLIF(instagram_url, ''), 'https://instagram.com/aureliatravel'),
    updated_at     = NOW();

-- 2. Seed primary and gallery hotel_images for all existing hotels lacking images
INSERT INTO hotel_images (hotel_id, image_url, is_primary, display_order)
SELECT h.id, imgs.image_url, imgs.is_primary, imgs.display_order
FROM hotels h
CROSS JOIN LATERAL (
    VALUES
        (
            CASE h.city
                WHEN 'Ella' THEN 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1000&q=80'
                WHEN 'Galle' THEN 'https://images.unsplash.com/photo-1582719508461-905c673771fd?auto=format&fit=crop&w=1000&q=80'
                WHEN 'Kandy' THEN 'https://images.unsplash.com/photo-1542314831-068cd1dbfeeb?auto=format&fit=crop&w=1000&q=80'
                WHEN 'Sigiriya' THEN 'https://images.unsplash.com/photo-1571896349842-33c89424de2d?auto=format&fit=crop&w=1000&q=80'
                WHEN 'Mirissa' THEN 'https://images.unsplash.com/photo-1520250497591-112f2f40a3f4?auto=format&fit=crop&w=1000&q=80'
                WHEN 'Nuwara Eliya' THEN 'https://images.unsplash.com/photo-1564501049412-61c2a3083791?auto=format&fit=crop&w=1000&q=80'
                ELSE 'https://images.unsplash.com/photo-1551882547-ff40c63fe5fa?auto=format&fit=crop&w=1000&q=80'
            END,
            TRUE,
            0
        ),
        ('https://images.unsplash.com/photo-1618773928121-c32242e63f39?auto=format&fit=crop&w=1000&q=80', FALSE, 1),
        ('https://images.unsplash.com/photo-1584132967334-10e028bd69f7?auto=format&fit=crop&w=1000&q=80', FALSE, 2),
        ('https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=1000&q=80', FALSE, 3)
) AS imgs(image_url, is_primary, display_order)
WHERE NOT EXISTS (
    SELECT 1 FROM hotel_images hi WHERE hi.hotel_id = h.id
);

-- 3. Seed room_images for all existing rooms lacking images
INSERT INTO room_images (room_id, image_url, is_primary)
SELECT r.id,
       CASE r.room_type
           WHEN 'Deluxe' THEN 'https://images.unsplash.com/photo-1611892440504-42a792e24d32?auto=format&fit=crop&w=1000&q=80'
           ELSE 'https://images.unsplash.com/photo-1590490360182-c33d57733427?auto=format&fit=crop&w=1000&q=80'
       END,
       TRUE
FROM rooms r
WHERE NOT EXISTS (
    SELECT 1 FROM room_images ri WHERE ri.room_id = r.id
);

-- 4. Link amenities to hotels so Search/Filter pages populate amenities cleanly
INSERT INTO hotel_amenities (hotel_id, amenity_id)
SELECT h.id, a.id
FROM hotels h
JOIN amenities a ON a.name IN ('Free Wi-Fi', 'Air Conditioning', 'Breakfast Included', 'Infinity Pool', 'Free Parking')
ON CONFLICT (hotel_id, amenity_id) DO NOTHING;
