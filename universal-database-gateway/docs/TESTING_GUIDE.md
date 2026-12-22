# Testing Guide

## Automated Test Suite

Run all backend tests:
```bash
cd backend
mvn test
```

Build and typecheck frontend:
```bash
cd frontend
npm run build
```

## What Is Tested Automatically (Verified Without Docker)

1. **DatabaseConnectorFactoryTest** (7 tests):
   - Factory registration & JDBC driver classpath availability for all 5 engines (PostgreSQL, MySQL, Oracle, SQL Server, MariaDB).
   - Password masking in `DatabaseConnectionSpec.toString()`.
   - JDBC URL generation, SSL properties, identifier quoting, hardening flags (`allowMultiQueries=false`, `allowLoadLocalInfile=false`), Oracle `SERVICE_NAME` & `SID` URLs, SQL Server & Oracle pagination syntax.
2. **SecurityAndEncryptionTest** (4 tests):
   - AES-256-GCM encryption/decryption round-trip with unique random IV per value.
   - `SqlSecurityGuard` validation (allows `SELECT`, blocks `;` multi-statement injection, blocks DDL/admin statements, enforces read-only & write confirmation, blocks mutating CTEs & `SELECT INTO OUTFILE`).
   - `DatabaseErrorSanitizer` scrubbing passwords/JDBC URLs and mapping network/SQL exceptions.
   - CSV formula-injection neutralization (`=`, `+`, `-`, `@`).
3. **NetworkPolicyValidatorTest** (2 tests):
   - SSRF blocking for cloud metadata (`169.254.169.254`), loopback (`127.0.0.1`), RFC1918 private IPs (`10.x`, `192.168.x`), and non-database ports (`22`).
   - Allows approved public IP on allowed DB port.
4. **DatabaseMetadataAndQueryTest** (1 end-to-end JDBC test against embedded H2 in PostgreSQL mode):
   - Live JDBC metadata retrieval for tables, views, columns, and primary keys.
   - Server-side pagination, `ORDER BY` sorting, and parameterized text search.
   - Query row-limit truncation and read-only enforcement.
5. **GatewaySecurityIntegrationTest** (`@SpringBootTest` + MockMvc):
   - Unauthenticated `401` rejection.
   - RBAC (`403` for non-admin on `/api/audit-logs`, `200` for admin).
   - AES-256-GCM encrypted password persisted (never plaintext, never returned in JSON).
   - Strict multi-tenant isolation (tenant B receives `404` on tenant A's connection GET & DELETE).
   - Real logout JWT revocation (`401` immediately after `/api/auth/logout`).

## Environment Verification Limits (Honest Disclosure)

In the initial build environment:
- **Docker** was not installed, so Testcontainers integration tests were not executed.
- **Live PostgreSQL 18** was running on `localhost:5432`, but no credentials were provided to connect to it automatically.
- **Live MySQL, Oracle Database, Microsoft SQL Server, and MariaDB** servers were not installed locally. Those connectors are compiled with their official JDBC drivers and verified via unit tests only — **not yet verified against live external servers**.

## Testing Against Real Database Servers

Once you have a reachable instance (or Docker Desktop), test each engine end-to-end:

1. Start your target database (example PostgreSQL via Docker):
   ```bash
   docker run -d --name pg-test -e POSTGRES_PASSWORD=testpass -p 5432:5432 postgres:16
   ```
2. Log in to the Gateway UI (`http://localhost:5173`).
3. Create a connection for each engine using its default port, click **Test Connection**, save, click **Connect**.
4. Verify:
   - Catalogs, schemas, tables, views, columns, PK/FK/indexes render correctly.
   - Table Data Viewer paginates, sorts, and searches accurately.
   - SQL Editor executes `SELECT`, rejects `DROP`/`DELETE` in read-only mode, records query history, and exports valid CSV.
   - Invalid password, wrong port, and unknown hostname produce safe, readable errors with no credentials leaked.
