# Security Design

Universal Database Gateway follows defense-in-depth across authentication, authorization, network egress, credential storage, SQL execution, and observability.

## 1. Authentication & Session Security
- Passwords hashed using **BCrypt (strength 12)**.
- Brute-force lockout: account locks for 15 minutes after 5 consecutive failed logins.
- Stateless **HS256 JWT** signed with `JWT_SECRET` (minimum 256-bit key; required in `prod`).
- Real logout revocation via the `revoked_tokens` table (`jti` checked on every request) plus `token_version` support for instant invalidation.
- Cookie fallback uses `HttpOnly`, `SameSite=Strict`, and `Secure` on HTTPS.

## 2. Authorization & Multi-Tenant Isolation
- Roles: `ROLE_ADMIN`, `ROLE_USER`, `ROLE_QUERY_EDITOR`, `ROLE_READONLY`.
- Every connection query filters by `(id, tenantId)` from the authenticated JWT principal — client-supplied connection IDs from another tenant return `404 Not Found`.
- Per-connection `connection_permissions` table controls `can_view`, `can_query_read`, `can_query_write`, and `can_manage`.
- `/api/audit-logs` and internal actuator endpoints are restricted to `ROLE_ADMIN`.

## 3. Credential Encryption at Rest
- Customer database passwords are encrypted with **AES-256-GCM** (authenticated encryption with a unique 12-byte random IV per value).
- Stored format: `<keyVersion>:<base64(iv || ciphertext+tag)>`.
- Master key comes strictly from `GATEWAY_ENCRYPTION_KEY` environment variable (application refuses to boot in `prod` if missing or invalid).
- API responses only expose `hasPassword: true|false`, never plaintext or ciphertext.

## 4. SSRF & Network Policy Protection
`NetworkPolicyValidator` runs before every test, save, update, and connect:
- Blocks cloud metadata endpoints (`169.254.169.254`, `169.254.170.2`, `100.100.100.200`, `169.254.0.0/16`, `fd00:ec2::254`).
- Blocks wildcard and multicast addresses.
- Resolves DNS before connecting and validates all resolved IP addresses.
- In production (`application-prod.yml`), loopback (`127.0.0.1`/`::1`) and private RFC1918 ranges are blocked by default unless explicitly enabled.
- Enforces configurable port allowlist (`GATEWAY_ALLOWED_PORTS`) and optional host allowlist/denylist.

## 5. SQL Injection & Query Governance
- Table viewer validates table and column names strictly against live JDBC `DatabaseMetaData` and binds search parameters via `PreparedStatement`.
- `SqlSecurityGuard` strips comments and string literals before classification, blocks multi-statement `;` chaining, blocks DDL/admin statements (`DROP`, `TRUNCATE`, `ALTER`, `CREATE`, `GRANT`, `REVOKE`, `EXEC`, `COPY`, `LOAD`, etc.), and prevents `SELECT ... INTO OUTFILE`.
- Read-only mode is enforced both at the JDBC connection level and in `SqlSecurityGuard` by default.
- Authorized writes require: `!conn.isReadOnly()`, `ROLE_ADMIN` or `ROLE_QUERY_EDITOR`, `can_query_write=true`, and explicit `confirmWrite=true`, wrapped in a JDBC transaction with rollback on error.
- CSV export neutralizes spreadsheet formula injection (`=`, `+`, `-`, `@`).

## 6. Safe Logging, Errors & Rate Limiting
- `DatabaseConnectionSpec.toString()` masks passwords.
- `DatabaseErrorSanitizer` scrubs passwords and JDBC URLs before returning safe messages or persisting errors.
- Stack traces and internal binding errors are disabled (`server.error.include-stacktrace: never`).
- `logback-spring.xml` clamps JDBC driver and Hikari loggers to `WARN`.
- Sliding-window rate limiting protects login, connection testing, and SQL execution endpoints.
- HTTP security headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`, HSTS via Nginx).
