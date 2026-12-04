-- Read-only inspection. Does not migrate, seed, repair or remove anything.
\set ON_ERROR_STOP on
BEGIN READ ONLY;

SELECT current_database() AS database_name, version() AS server_version;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'tuctuc' AND table_type = 'BASE TABLE'
ORDER BY table_name;

SELECT tablename, indexname, indexdef
FROM pg_indexes
WHERE schemaname = 'tuctuc'
ORDER BY tablename, indexname;

SELECT c.relname AS table_name, co.conname, pg_get_constraintdef(co.oid) AS definition
FROM pg_constraint co
JOIN pg_class c ON c.oid = co.conrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'tuctuc'
ORDER BY c.relname, co.conname;

SELECT event_object_table, trigger_name, event_manipulation, action_timing
FROM information_schema.triggers
WHERE trigger_schema = 'tuctuc'
ORDER BY event_object_table, trigger_name, event_manipulation;

COMMIT;
