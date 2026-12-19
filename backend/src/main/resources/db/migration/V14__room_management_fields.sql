-- Room details the manager form has always asked for but the schema never stored.
-- max_guests stays the total a room sleeps (it is what bookings check); max_children is the part
-- of that total meant for children.
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS max_children INT NOT NULL DEFAULT 0;
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS view_type VARCHAR(80);
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS has_breakfast BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS is_refundable BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS smoking_allowed BOOLEAN NOT NULL DEFAULT FALSE;

-- Deleting a room archives it: a real DELETE would cascade into bookings and erase their history.
ALTER TABLE rooms ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;
