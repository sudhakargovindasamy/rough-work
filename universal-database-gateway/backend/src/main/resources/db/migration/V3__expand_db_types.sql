-- Expand supported customer database engines from 5 to 11
-- Adds: COCKROACHDB, CLICKHOUSE, DB2, REDSHIFT, SQLITE, DUCKDB
-- Allows port = 0 for embedded file/in-memory engines (SQLite, DuckDB).

ALTER TABLE database_connections DROP CONSTRAINT IF EXISTS chk_db_type;
ALTER TABLE database_connections
    ADD CONSTRAINT chk_db_type CHECK (db_type IN (
        'POSTGRESQL', 'MYSQL', 'ORACLE', 'SQL_SERVER', 'MARIADB',
        'COCKROACHDB', 'CLICKHOUSE', 'DB2', 'REDSHIFT', 'SQLITE', 'DUCKDB'
    ));

ALTER TABLE database_connections DROP CONSTRAINT IF EXISTS chk_port_range;
ALTER TABLE database_connections
    ADD CONSTRAINT chk_port_range CHECK (port BETWEEN 0 AND 65535);
