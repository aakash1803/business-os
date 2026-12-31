-- DELETES EVERY BUSINESS IN THE DATABASE and the made-up demo users.
-- For a developer's machine only. Run it with clean-data.ps1: there is no undo.
-- generate-demo-data.ps1 runs it too, before filling in the demo business.
-- Real sign-ins (app_user), referral codes and the migration history are kept.
-- Everything here runs in one transaction: if any part fails, nothing changes.
-- LOCAL ONLY: it refuses to run unless the session says demo.environment = 'local' (the
-- PowerShell script sets this) and the database is the local one (or the tests' 'test').

DO $$
BEGIN
    IF current_setting('demo.environment', true) IS DISTINCT FROM 'local'
       OR current_database() NOT IN ('business_os', 'test') THEN
        RAISE EXCEPTION 'Refused: this is for a local database only. Use clean-data.ps1.';
    END IF;
    EXECUTE (SELECT 'TRUNCATE ' || string_agg(quote_ident(tablename), ', ') || ' CASCADE'
             FROM pg_tables
             WHERE schemaname = 'public'
               AND tablename NOT IN ('app_user', 'referral_code', 'flyway_schema_history'));
END $$;

DELETE FROM app_user WHERE cognito_sub LIKE 'demo-%';
