-- V11: lock the public schema against direct client access (NS-02).
--
-- Supabase exposes every table in "public" through its REST and Realtime APIs to anyone holding
-- the anon key, which is public by design (it used to ship in the frontend bundle). Without
-- row-level security those APIs could read and write users, bookings, chats and payments
-- directly, bypassing every check in the Spring Boot API.
--
-- The app never needs those APIs: the browser talks only to the backend, and the backend
-- connects as the table owner, which RLS does not restrict (no FORCE ROW LEVEL SECURITY here).
-- So RLS is enabled with no policies, which denies the anon and authenticated roles everything,
-- and their table grants are removed as a second layer.
--
-- New tables: add "ALTER TABLE ... ENABLE ROW LEVEL SECURITY" in the migration that creates
-- them, or rerun the block below in a later migration.

DO $$
DECLARE
    t record;
BEGIN
    FOR t IN
        SELECT c.relname
        FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = 'public'
          AND c.relkind IN ('r', 'p')
          AND pg_get_userbyid(c.relowner) = current_user
          -- Flyway reads its history table from an open transaction on a second connection while
          -- this runs, so ALTER TABLE on it would wait forever. Its grants are removed below.
          AND c.relname <> 'flyway_schema_history'
    LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t.relname);
    END LOOP;
END
$$;

-- Supabase's API roles only exist on Supabase; skip quietly elsewhere (local Postgres, CI).
-- Only objects owned by the migration user are touched: a blanket "ON ALL TABLES" fails outright
-- on tables it has no rights on, such as extension-owned ones (PostGIS spatial_ref_sys).
DO $$
DECLARE
    api_role text;
    obj record;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        CONTINUE WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role);

        FOR obj IN
            SELECT c.relname, c.relkind
            FROM pg_class c
            JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public'
              AND c.relkind IN ('r', 'p', 'v', 'm', 'S')
              AND pg_get_userbyid(c.relowner) = current_user
        LOOP
            IF obj.relkind = 'S' THEN
                EXECUTE format('REVOKE ALL ON SEQUENCE public.%I FROM %I', obj.relname, api_role);
            ELSE
                EXECUTE format('REVOKE ALL ON TABLE public.%I FROM %I', obj.relname, api_role);
            END IF;
        END LOOP;

        -- Tables and sequences created later by this user are not granted to the API roles.
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', api_role);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', api_role);
    END LOOP;
END
$$;
