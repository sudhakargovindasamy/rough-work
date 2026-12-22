# Universal Database Gateway

Universal Database Gateway is a multi-tenant, browser-based database administration gateway that allows customers to connect, browse, and safely query their own database servers through a single secure web application.

## Supported Databases (11 Engines)

| Engine | Default Port | JDBC Driver | Notes |
| --- | ---: | --- | --- |
| PostgreSQL | 5432 | `org.postgresql:postgresql` | Also supports **Supabase** (Session pooler, SSL `require`) |
| MySQL | 3306 | `com.mysql:mysql-connector-j` | Multi-queries & local infile disabled |
| Oracle Database | 1521 | `com.oracle.database.jdbc:ojdbc11` | Supports both `SERVICE_NAME` and `SID` |
| Microsoft SQL Server | 1433 | `com.microsoft.sqlserver:mssql-jdbc` | Configurable `encrypt` & trust cert |
| MariaDB | 3306 | `org.mariadb.jdbc:mariadb-java-client` | Multi-queries & local infile disabled |
| CockroachDB | 26257 | `org.postgresql:postgresql` | Distributed SQL (PG wire-compatible) |
| ClickHouse | 8123 / 8443 | `com.clickhouse:clickhouse-jdbc` | HTTP/HTTPS analytics OLAP |
| IBM Db2 | 50000 | `com.ibm.db2:jcc` | Enterprise Db2 (`SYSIBM.SYSDUMMY1`) |
| Amazon Redshift | 5439 | `com.amazon.redshift:redshift-jdbc42` | Cloud data warehouse |
| SQLite | embedded | `org.xerial:sqlite-jdbc` | Local file or `:memory:` (path-traversal guarded) |
| DuckDB | embedded | `org.duckdb:duckdb_jdbc` | In-process analytics SQL or `:memory:` |

## Key Features

- **Real JDBC Connectivity**: All database operations flow through the Spring Boot backend using official JDBC drivers and isolated per-connection HikariCP pools. The browser never connects directly to customer databases.
- **Enterprise Security**: HS256 JWT authentication with server-side logout revocation, BCrypt password hashing (cost 12), brute-force account lockout, RBAC (`ROLE_ADMIN`, `ROLE_USER`, `ROLE_QUERY_EDITOR`, `ROLE_READONLY`), strict tenant isolation, AES-256-GCM encrypted credential storage, SSRF host/IP/port policy enforcement, rate limiting, and audit logging.
- **Database Explorer**: Browse catalogs, schemas, tables, views, columns, data types, primary keys, foreign keys, and indexes.
- **Table Data Viewer**: Server-side pagination, sorting, parameterized text search, row counts, and horizontal/vertical scrolling for wide tables.
- **SQL Query Editor**: Monaco Editor with dialect highlighting, read-only enforcement by default, optional confirmed writes for authorized users, query timeouts, row limits, query history, and formula-safe CSV export.
- **Responsive UI**: React 18 + TypeScript + Tailwind CSS with light/dark themes and branded SVG favicon.

---

## Scripts Guide (Windows & Linux / Ubuntu)

All scripts live in `scripts/` and are designed for beginners—plain-English prompts guide every step, and missing tools are detected and downloaded automatically.

| Task | Windows (Double-Click) | Windows (PowerShell) | Linux / Ubuntu |
| --- | --- | --- | --- |
| **Start & auto-setup app** | `scripts\start.bat` | `.\scripts\start.ps1` | `./scripts/start.sh` |
| **Forgot password / inspect setup** | `scripts\recover.bat` | `.\scripts\recover.ps1` | `./scripts/recover.sh` |
| **Stop & reset for a fresh start** | `scripts\clean.bat` | `.\scripts\clean.ps1` | `./scripts/clean.sh` |

> **Ubuntu/Linux first-time step:** Run once to make the scripts executable:
> ```bash
> chmod +x scripts/*.sh
> ```

### 1. Start & Auto-Setup (`start.bat` / `start.ps1` / `start.sh`)

Run this script to launch the entire application. On the **first run**, it walks through 4 steps:

1. **STEP 1 — Ask your setup & login details (asked only once)**
   - Choose **`[1]` Local PostgreSQL** (on your computer/server) or **`[2]` Cloud PostgreSQL** (Supabase, Neon, AWS RDS, Render).
   - Create a password for the app's metadata database user `udg_app` *(or paste your existing Cloud PostgreSQL details)*.
   - Create your first **website login account** (Admin username, email, and a password of at least 12 characters).
   - Saves everything in `.env` (automatically ignored by Git, `chmod 600` on Linux).
2. **STEP 2 — Automatically check & download missing software**
   - **Java 21+**: Finds an existing JDK automatically. If missing, installs via `winget` (`EclipseAdoptium.Temurin.21.JDK`) or downloads Oracle JDK `23.0.2` directly from the network (on Ubuntu: `apt` `openjdk-21-jdk`, fallback `.deb`).
   - **Node.js 20 LTS & npm**: Installs via `winget` or direct zip download (Ubuntu: NodeSource / `apt`).
   - **Local PostgreSQL** *(only if you chose Local DB)*: Checks if PostgreSQL is installed and running. If missing, supports offline `postgresql-*.exe` unattended install or `winget` (`PostgreSQL.PostgreSQL.17`) on Windows, and `apt` + `systemctl enable --now postgresql` on Ubuntu.
   - Downloads are cached in `scripts/.cache/` (git-ignored) so future runs are fast. You can also drop offline installers (`jdk-*.exe`, `jdk-*.zip`, `postgresql-*.exe`) directly into `scripts/`.
3. **STEP 3 — Create app database & user** *(first run + Local DB only)*
   - Automatically creates role `udg_app` and database `universal_db_gateway` using your `postgres` master password (or `sudo -u postgres` on Ubuntu).
4. **STEP 4 — Build & launch both servers**
   - If the backend JAR is missing, downloads Apache Maven `3.9.9` automatically and builds it.
   - If `frontend/node_modules` is missing, runs `npm install`.
   - Starts Backend (`http://localhost:8080`) and Frontend (`http://localhost:5173`).

On **repeat runs**, the script detects `.env` and launches both servers right away without asking setup questions again.

**After starting:**
- Open **`http://localhost:5173`** and sign in with your Admin username & password.
- Verify backend health at **`http://localhost:8080/actuator/health`** → `{"status":"UP"}`.

---

### 2. Password & Info Recovery (`recover.bat` / `recover.ps1` / `recover.sh`)

Run this script anytime you forget a password or need to check your configuration. Pick from menu options `1–8`:

| Option | When to use it |
| --- | --- |
| **1) Check setup details (`.env`)** | Forgot which DB host, username, or admin email is configured (masks secrets; asks `yes` before revealing full values). |
| **2) Reset website login password** | Cannot log in at `http://localhost:5173` (website passwords are one-way BCrypt-hashed, so this sets a new password, unlocks the account, and revokes old sessions). |
| **3) Unlock a locked user account** | Locked out after 5 wrong login attempts. |
| **4) List saved DB connections** | Displays connection ID, name, DB type, host, port, and username (never shows passwords). |
| **5) Recover (decrypt) a saved DB password** | Decrypts a saved customer DB password using `GATEWAY_ENCRYPTION_KEY` from `.env`. |
| **6) Save a NEW password for a DB connection** | You changed a password on Supabase/MySQL/Oracle/SQL Server/MariaDB and need to update & re-encrypt it. |
| **7) Reset local `udg_app` DB password** | Backend fails with `password authentication failed for udg_app` (updates PostgreSQL AND `.env`). |
| **8) Forgot main DB server password?** | Prints official safe recovery steps for PostgreSQL (`postgres`), Supabase, MySQL/MariaDB (`root`), Oracle (`sysdba`), and SQL Server (`sa`). |

---

### 3. One-Click Fresh Reset / Clean (`clean.bat` / `clean.ps1` / `clean.sh`)

Use this whenever you want to wipe your **local** gateway setup and test `start.bat` / `start.sh` completely from scratch. It asks you to type **`yes`** before doing anything:

1. Stops running gateway backend (`java`) and frontend (`vite`) processes.
2. Drops **only** the local database `universal_db_gateway` and role `udg_app` *(skips if `.env` points to a Cloud DB; all other databases and customer data stay untouched)*.
3. Deletes `.env` *(offers an optional backup to `.env.backup` first)*.
4. Optionally deletes `scripts/.cache/` *(default is to keep it so re-setup is fast)*.

> **Important:** Back up your `.env` file securely. If you delete `.env`, previously saved customer database passwords encrypted with `GATEWAY_ENCRYPTION_KEY` cannot be decrypted.

---

## Connecting Supabase PostgreSQL

1. Open your project in the **Supabase Dashboard**.
2. Click **`Connect`** at the top of the page → **Connection string** → Type: **`URI`** → Method: **`Session pooler`**.
3. In the gateway UI (**New Connection** → **PostgreSQL**), enter:
   - **Hostname**: `aws-0-<region>.pooler.supabase.com`
   - **Port**: `5432`
   - **Database Name**: `postgres`
   - **Username**: `postgres.<project-ref>`
   - **Password**: your Supabase DB password
   - **Enable SSL/TLS**: Checked (`require`)
   - **Read-only mode**: Checked (recommended)

---

## Windows Server vs Linux Server

| OS | Quick Start / Testing | Production Deployment |
| --- | --- | --- |
| **Windows / Windows Server** | Double-click `scripts\start.bat` | Run JAR via Windows Service (NSSM/WinSW) + serve `frontend/dist` via IIS/Nginx + HTTPS |
| **Linux (Ubuntu)** | `chmod +x scripts/*.sh && ./scripts/start.sh` | `deploy/universal-db-gateway.service` + `deploy/nginx-udg.conf` (see [DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md)) |

## Repository Layout

```text
database-conn/
├── backend/          # Spring Boot 4.2.0 + Java 21+ + Flyway + JDBC + HikariCP
├── frontend/         # React 18 + TypeScript + Vite + Tailwind CSS + Monaco Editor
├── scripts/          # Automated start, recover & clean scripts (.bat, .ps1, .sh)
├── deploy/           # Production systemd, Nginx HTTPS, PostgreSQL setup & backup scripts
└── docs/             # Architecture, API, security, setup, deployment, testing & troubleshooting
```

## Documentation Index

1. [README.md](README.md) — Overview, scripts guide & quick start
2. [PROJECT_ARCHITECTURE.md](docs/PROJECT_ARCHITECTURE.md) — System design & diagrams
3. [DATABASE_CONNECTIVITY.md](docs/DATABASE_CONNECTIVITY.md) — Driver engine, pooling & adding new DBs
4. [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) — REST endpoints & examples
5. [SECURITY_DESIGN.md](docs/SECURITY_DESIGN.md) — Threat model & controls
6. [INSTALLATION_GUIDE.md](docs/INSTALLATION_GUIDE.md) — Manual local development setup
7. [DEPLOYMENT_GUIDE.md](docs/DEPLOYMENT_GUIDE.md) — Linux production deployment & rollback
8. [TESTING_GUIDE.md](docs/TESTING_GUIDE.md) — Automated & live-database testing guide
9. [TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) — Common errors & fixes
