# Database Connectivity Guide (11 Supported Engines)

## Connector Architecture

Every database engine implements `DatabaseConnector`:

- `getDatabaseType()` — returns the `DatabaseType` enum value (incl. `isEmbedded()`).
- `getDriverClassName()` — JDBC driver class.
- `buildJdbcUrl(spec)` — generates vendor-specific JDBC URL (never includes plaintext password).
- `buildDriverProperties(spec)` — configures timeouts, SSL/TLS mode, and hardening flags.
- `getValidationQuery()` — lightweight health check (`SELECT 1`, `SELECT 1 FROM DUAL` for Oracle, `SELECT 1 FROM SYSIBM.SYSDUMMY1` for Db2).
- `quoteIdentifier(name)` — dialect-safe quoting (`"`, `` ` ``, or `[...]`).
- `buildPaginatedSelectSql(...)` — server-side pagination (`LIMIT/OFFSET` or `OFFSET ... FETCH NEXT ... ROWS ONLY`).

`DatabaseConnectorFactory` automatically discovers all Spring-managed `DatabaseConnector` beans. `DatabaseDriverRegistry` verifies classpath availability of each JDBC driver at startup and exposes readiness via `GET /api/database-types`.

## Supported Engines

| Engine | JDBC URL Pattern | Default Port | Validation Query | Notes |
| --- | --- | ---: | --- | --- |
| **PostgreSQL** | `jdbc:postgresql://host:port/db` | `5432` | `SELECT 1` | Supports Supabase Session pooler (`sslmode=require`) |
| **MySQL** | `jdbc:mysql://host:port/db` | `3306` | `SELECT 1` | `allowMultiQueries=false`, `allowLoadLocalInfile=false`, `autoDeserialize=false` |
| **Oracle** | `jdbc:oracle:thin:@//host:port/service` or `@host:port:sid` | `1521` | `SELECT 1 FROM DUAL` | Supports `SERVICE_NAME`, `SID`, and `tcps://` SSL |
| **SQL Server** | `jdbc:sqlserver://host:port;databaseName=db` | `1433` | `SELECT 1` | Configurable `encrypt` & `trustServerCertificate` |
| **MariaDB** | `jdbc:mariadb://host:port/db` | `3306` | `SELECT 1` | `allowMultiQueries=false`, `allowLocalInfile=false` |
| **CockroachDB** | `jdbc:postgresql://host:port/db` | `26257` | `SELECT 1` | Uses PostgreSQL JDBC driver (`sslmode=require`) |
| **ClickHouse** | `jdbc:clickhouse:http(s)://host:port/db` | `8123` / `8443` | `SELECT 1` | HTTP/HTTPS JDBC with compression enabled |
| **IBM Db2** | `jdbc:db2://host:port/db` | `50000` | `SELECT 1 FROM SYSIBM.SYSDUMMY1` | `sslConnection=true|false`, `FETCH NEXT ... ROWS ONLY` |
| **Amazon Redshift** | `jdbc:redshift://host:port/db` | `5439` | `SELECT 1` | Official Redshift JDBC 4.2 driver |
| **SQLite** | `jdbc:sqlite:<path>` or `:memory:` | embedded (`0`) | `SELECT 1` | Path-traversal guarded, `open_mode=1` when read-only |
| **DuckDB** | `jdbc:duckdb:<path>` or `jdbc:duckdb:` | embedded (`0`) | `SELECT 1` | Path-traversal guarded, `duckdb.read_only=true` when read-only |

## Embedded Database Safety (SQLite & DuckDB)

- `SQLiteConnector.validateEmbeddedPath()` blocks `..`, null bytes, nested `jdbc:` strings, and OS system directories (`/etc/`, `/proc/`, `/sys/`, `C:\Windows\`).
- Pool size is forced to `1` for embedded engines to prevent file-locking contention.
- No username or password is required for SQLite or DuckDB.

## Adding a New Database Engine

1. Add the JDBC driver dependency to `backend/pom.xml`.
2. Add the enum constant to `DatabaseType`.
3. Create `<DbName>Connector extends AbstractJdbcConnector` annotated with `@Component`.
4. Add a Flyway migration expanding `chk_db_type` in `database_connections`.
5. Add unit tests in `DatabaseConnectorFactoryTest`.
6. Update `types.ts`, `DbBadge.tsx`, `ConnectionFormPage.tsx`, and `SqlEditorPage.tsx`.
