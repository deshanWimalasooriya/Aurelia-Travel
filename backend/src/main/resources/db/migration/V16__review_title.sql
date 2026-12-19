-- The review form has always required a headline, but there was nowhere to store it.
ALTER TABLE reviews ADD COLUMN IF NOT EXISTS title VARCHAR(150);
