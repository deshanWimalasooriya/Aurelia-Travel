-- The last moment a guest can cancel, fixed when they book: a hotel that later changes its policy
-- can't change the terms of existing bookings. NULL (older bookings) means the hotel's current policy.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS cancel_until TIMESTAMPTZ;
