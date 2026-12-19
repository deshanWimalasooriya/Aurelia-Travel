-- Profile fields the profile page has always shown but the Spring Boot schema never stored.
ALTER TABLE users ADD COLUMN IF NOT EXISTS date_of_birth DATE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS address_line_1 VARCHAR(255);
ALTER TABLE users ADD COLUMN IF NOT EXISTS city VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS currency VARCHAR(8) NOT NULL DEFAULT 'USD';
ALTER TABLE users ADD COLUMN IF NOT EXISTS language VARCHAR(8) NOT NULL DEFAULT 'EN';
ALTER TABLE users ADD COLUMN IF NOT EXISTS email_promos BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS email_bookings BOOLEAN NOT NULL DEFAULT TRUE;

-- New trips are private until the owner shares them. Existing trips keep their setting, so links
-- people already sent out go on working; owners can stop sharing from the trip page.
ALTER TABLE saved_trips ALTER COLUMN is_public SET DEFAULT FALSE;
