-- Run as a PostgreSQL superuser before starting Debezium Connect.
-- Note: wal_level = logical requires a PostgreSQL server restart to take effect.

ALTER SYSTEM SET wal_level = 'logical';
ALTER SYSTEM SET max_replication_slots = 10;
ALTER SYSTEM SET max_wal_senders = 10;

-- Ensure the connector user can open logical replication slots
ALTER USER edward WITH REPLICATION;

-- Reloadable settings take effect immediately; wal_level requires a restart:
--   brew services restart postgresql@16   (or your local PostgreSQL service)
-- Verify after restart with:
--   SHOW wal_level;
SELECT pg_reload_conf();
