-- V12: one review per stay (NS-20).
-- The service now links every new review to the finished booking it is about; this index makes
-- that rule hold under concurrent requests too. Older reviews have no booking_id and are unaffected.

-- Defensive: if any booking somehow has several reviews, keep the link on the earliest only.
UPDATE reviews r
SET booking_id = NULL
WHERE booking_id IS NOT NULL
  AND EXISTS (
      SELECT 1 FROM reviews older
      WHERE older.booking_id = r.booking_id
        AND (older.created_at, older.id) < (r.created_at, r.id)
  );

CREATE UNIQUE INDEX IF NOT EXISTS uq_reviews_booking_id ON reviews (booking_id) WHERE booking_id IS NOT NULL;
