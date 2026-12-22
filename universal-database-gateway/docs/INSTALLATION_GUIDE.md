# Installation Guide (Local Development)

## Prerequisites

- **Java JDK 21+** (verified with JDK 23.0.2)
- **Apache Maven 3.9+**
- **Node.js 20+** and `npm`
- **PostgreSQL 14+** (verified service readiness with PostgreSQL 18 on `localhost:5432`)

## Step 1: Prepare PostgreSQL Metadata Database

Connect as the PostgreSQL superuser (`postgres`) and run [deploy/setup-postgres.sql](../deploy/setup-postgres.sql) after choosing a strong password:

```bash
psql -U postgres -f deploy/setup-postgres.sql
```

Flyway runs `V1__init_schema.sql` and `V2__seed_roles.sql` automatically when the backend starts.

## Step 2: Configure Environment Variables

### Windows (PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-23.0.2"
$env:DB_URL = "jdbc:postgresql://localhost:5432/universal_db_gateway"
$env:DB_USERNAME = "udg_app"
$env:DB_PASSWORD = "<your-db-password>"
$env:GATEWAY_ENCRYPTION_KEY = "<base64-32-byte-key>"
$env:JWT_SECRET = "<base64-48-byte-secret>"

# Optional first-boot admin creation (disable after first login!)
$env:GATEWAY_BOOTSTRAP_ENABLED = "true"
$env:GATEWAY_BOOTSTRAP_ADMIN_USERNAME = "admin"
$env:GATEWAY_BOOTSTRAP_ADMIN_EMAIL = "admin@example.local"
$env:GATEWAY_BOOTSTRAP_ADMIN_PASSWORD = "<at-least-12-char-password>"
```

Generate keys using OpenSSL (or PowerShell `RandomNumberGenerator`):
```bash
openssl rand -base64 32   # GATEWAY_ENCRYPTION_KEY
openssl rand -base64 48   # JWT_SECRET
```

## Step 3: Run Backend

```bash
cd backend
mvn spring-boot:run
```

Backend runs on `http://localhost:8080`. Verify health at `http://localhost:8080/actuator/health`.

## Step 4: Run Frontend

```bash
cd frontend
npm install   # On Windows PowerShell if scripts blocked, use npm.cmd
npm run dev
```

Frontend runs on `http://localhost:5173` and proxies `/api` requests to `http://localhost:8080`.

## Step 5: Sign In & Add First Database

1. Open `http://localhost:5173`.
2. Sign in using your bootstrapped admin credentials.
3. Click **New Connection**, choose PostgreSQL / MySQL / Oracle / SQL Server / MariaDB, enter server details, click **Test Connection**, then **Save Connection**.
4. Click **Connect** on the saved connection, then open **Database Explorer** or **SQL Editor**.
