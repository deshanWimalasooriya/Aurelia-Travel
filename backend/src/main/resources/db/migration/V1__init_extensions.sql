-- Phase 2: Enable required PostgreSQL extensions on Supabase
-- uuid-ossp for UUID generation (share_uuid, references)
-- postgis for geospatial distance and radius queries across Sri Lanka

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS postgis;
