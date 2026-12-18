-- NS-10: server-side session revocation.
-- Every JWT carries the user's token_version; bumping it (logout, password reset,
-- role change, suspension) invalidates all tokens issued before.
ALTER TABLE users ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;

-- NS-03: roles are a closed set. Normalise legacy spellings the old
-- AuthUserPrincipal.normalizeRole() accepted, demote anything else to USER,
-- then enforce the set in the database.
UPDATE users SET role = 'HOTEL_MANAGER' WHERE UPPER(REPLACE(role, '-', '_')) IN ('HOTEL_MANAGER', 'HOTELMANAGER', 'MANAGER');
UPDATE users SET role = 'ADMIN' WHERE UPPER(REPLACE(role, '-', '_')) IN ('ADMIN', 'SUPERADMIN', 'SUPER_ADMIN');
UPDATE users SET role = 'USER' WHERE role NOT IN ('USER', 'HOTEL_MANAGER', 'ADMIN');

ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_role;
ALTER TABLE users ADD CONSTRAINT chk_users_role CHECK (role IN ('USER', 'HOTEL_MANAGER', 'ADMIN'));
