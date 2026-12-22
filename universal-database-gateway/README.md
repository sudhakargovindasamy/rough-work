# Universal Database Gateway

Universal Database Gateway is a multi-tenant, browser-based database administration gateway that allows customers to connect, browse, and safely query their own database servers through a single secure web application.

## Supported Databases

| Engine | Default Port | JDBC Driver | Oracle Mode / Notes |
| --- | ---: | --- | --- |
| PostgreSQL | 5432 | `org.postgresql:postgresql` | Also used for gateway metadata |
| MySQL | 3306 | `com.mysql:mysql-connector-j` | Multi-queries & local infile disabled |
| Oracle Database | 1521 | `com.oracle.database.jdbc:ojdbc11` | Supports both `SERVICE_NAME` and `SID` |
| Microsoft SQL Server | 1433 | `com.microsoft.sqlserver:mssql-jdbc` | Configurable `encrypt` & trust cert |
| MariaDB | 3306 | `org.mariadb.jdbc:mariadb-java-client` | Multi-queries & local infile disabled |

## Key Features

- **Real JDBC Connectivity**: All database operations flow through the Spring Boot backend using official JDBC drivers and isolated per-connection HikariCP pools. The frontend never talks directly to customer databases.
- **Enterprise Security**: JWT authentication with server-side logout revocation, BCrypt password hashing (cost 12), account lockout, RBAC (`ROLE_ADMIN`, `ROLE_USER`, `ROLE_QUERY_EDITOR`, `ROLE_READONLY`), strict tenant isolation, AES-256-GCM encrypted credential storage, SSRF host/IP/port policy enforcement, rate limiting, and audit logging.
- **Database Explorer**: Browse catalogs, schemas, tables, views, columns, data types, primary keys, foreign keys, and indexes.
- **Table Data Viewer**: Server-side pagination, sorting, parameterized text search, and row counts.
- **SQL Query Editor**: Monaco Editor with dialect highlighting, read-only enforcement by default, optional confirmed writes for authorized users, query timeouts, row limits, query history, and formula-safe CSV export.
- **Responsive UI**: Modern React + TypeScript + Tailwind CSS interface with light and dark themes.

## Repository Layout

```text
database-conn/
├── backend/          # Spring Boot 4.2.0 + Java 21+ + Flyway + JDBC + HikariCP
├── frontend/         # React 18 + TypeScript + Vite + Tailwind CSS + Monaco Editor
├── deploy/           # Production systemd, Nginx HTTPS, PostgreSQL setup & backup scripts
└── docs/             # Architecture, API, security, setup, deployment, testing & troubleshooting
```

## Documentation Index

1. [README.md](README.md) — Overview & quick links
2. [PROJECT_ARCHITECTURE.md](docs/PROJECT_ARCHITECTURE.md) — System design & diagrams
3. [DATABASE_CONNECTIVITY.md](docs/DATABASE_CONNECTIVITY.md) — Driver engine, pooling & adding new DBs
4. [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) — REST endpoints & examples
5. [SECURITY_DESIGN.md](docs/SECURITY_DESIGN.md) — Threat model & controls
6. [INSTALLATION_GUIDE.md](docs/INSTALLATION_GUIDE.md) — Local development setup
7. [DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md) — Linux production deployment & rollback
8. [TESTING_GUIDE.md](docs/TESTING_GUIDE.md) — Automated & live-database testing guide
9. [TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) — Common errors & fixes

## Quick Start (Summary)

See [INSTALLATION_GUIDE.md](docs/INSTALLATION_GUIDE.md) for full steps.

1. Create the PostgreSQL metadata database using [deploy/setup-postgres.sql](deploy/setup-postgres.sql).
2. Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `GATEWAY_ENCRYPTION_KEY`, and `JWT_SECRET` environment variables (and optional bootstrap admin variables for first run).
3. Start backend: `cd backend && mvn spring-boot:run`.
4. Start frontend: `cd frontend && npm install && npm run dev`.
5. Open `http://localhost:5173`.
