-- Hotel details the manager forms have always asked for but the schema never stored.
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS postal_code VARCHAR(20);
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS email VARCHAR(255);
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS phone VARCHAR(40);
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS website VARCHAR(300);
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS check_in_time VARCHAR(5) NOT NULL DEFAULT '14:00';
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS check_out_time VARCHAR(5) NOT NULL DEFAULT '11:00';
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS cancellation_policy_hours INT NOT NULL DEFAULT 24;

-- Amenities a manager typed in. They stay with the hotel instead of joining the shared amenities
-- table, which every guest sees as search filters and every other manager sees in the picker.
ALTER TABLE hotels ADD COLUMN IF NOT EXISTS custom_amenities JSONB NOT NULL DEFAULT '[]'::jsonb;
