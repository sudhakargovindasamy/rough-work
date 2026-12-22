# Database Connectivity Guide

## Connector Architecture

Every database engine implements `DatabaseConnector`:

- `getDatabaseType()` — returns the `DatabaseType` enum value.
- `getDriverClassName()` — JDBC driver class.
- `buildJdbcUrl(spec)` — generates vendor-specific JDBC URL (never includes plaintext password).
- `buildDriverProperties(spec)` — configures timeouts, SSL/TLS mode, and hardening flags.
- `getValidationQuery()` — lightweight health check (`SELECT 1`, or `SELECT 1 FROM DUAL` for Oracle).
- `quoteIdentifier(name)` — dialect-safe quoting (`"`, `` ` ``, or `[...]`).
- `buildPaginatedSelectSql(...)` — server-side pagination (`LIMIT/OFFSET` or `OFFSET ... FETCH NEXT ... ROWS ONLY`).

`DatabaseConnectorFactory` automatically discovers all Spring-managed `DatabaseConnector` beans. `DatabaseDriverRegistry` checks classpath availability of each JDBC driver at startup and exposes readiness via `GET /api/database-types`.

## Vendor Details

### PostgreSQL
- URL: `jdbc:postgresql://<host>:<port>/<database>`
- SSL modes: `disable`, `allow`, `prefer`, `require`, `verify-ca`, `verify-full`
- Identifier quoting: `"identifier"`

### MySQL
- URL: `jdbc:mysql://<host>:<port>/<database>`
- Hardening: `allowMultiQueries=false`, `allowLoadLocalInfile=false`, `autoDeserialize=false`
- SSL modes: `DISABLED`, `PREFERRED`, `REQUIRED`, `VERIFY_CA`, `VERIFY_IDENTITY`
- Identifier quoting: `` `identifier` ``

### Oracle Database
- Service Name mode: `jdbc:oracle:thin:@//<host>:<port>/<serviceName>`
- SID mode: `jdbc:oracle:thin:@<host>:<port>:<sid>`
- SSL/TCPS mode: `jdbc:oracle:thin:@tcps://<host>:<port>/<serviceName>`
- Validation query: `SELECT 1 FROM DUAL`
- Pagination: `OFFSET <offset> ROWS FETCH NEXT <limit> ROWS ONLY`

### Microsoft SQL Server
- URL: `jdbc:sqlserver://<host>:<port>;databaseName=<database>`
- SSL properties: `encrypt=true|false`, `trustServerCertificate=true|false`
- Identifier quoting: `[identifier]`
- Pagination: `OFFSET <offset> ROWS FETCH NEXT <limit> ROWS ONLY`

### MariaDB
- URL: `jdbc:mariadb://<host>:<port>/<database>`
- Hardening: `allowMultiQueries=false`, `allowLocalInfile=false`
- SSL modes: `disable`, `trust`, `verify-ca`, `verify-full`
- Identifier quoting: `` `identifier` ``

## Connection Pooling (HikariCP)

- One isolated `HikariDataSource` per connected `DatabaseConnection.id`.
- Defaults: `maxPoolSize=5` (hard cap configurable via `gateway.database.pool.hard-max-size`, default `20`).
- Global cap: `gateway.database.pool.max-active-pools` (default `100`).
- Pools are cleanly closed on disconnect, connection edit, connection delete, and application shutdown (`@PreDestroy`).

## Adding a New Database Engine

1. Add the JDBC driver dependency to `backend/pom.xml`.
2. Add the enum constant to `DatabaseType`.
3. Create `<DbName>Connector extends AbstractJdbcConnector` annotated with `@Component`.
4. Add unit tests in `DatabaseConnectorFactoryTest`.
5. Update the frontend selector label/badge in `ConnectionFormPage.tsx` and `DbBadge.tsx`.
