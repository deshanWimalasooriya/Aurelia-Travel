-- NS-01: a guest booking can only be confirmed with the secret token handed to the guest at
-- creation. Only its SHA-256 hash is stored, so a database leak does not reveal usable tokens.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS guest_token_hash VARCHAR(64);

-- NS-13: the expiry job looks up unconfirmed holds by status and age.
CREATE INDEX IF NOT EXISTS idx_bookings_status_created_at ON bookings (status, created_at);
