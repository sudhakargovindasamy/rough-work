# API Documentation

Base URL: `/api`  
Interactive Swagger UI (enabled outside `prod` or when `OPENAPI_ENABLED=true`): `/swagger-ui.html`  
Authentication: `Authorization: Bearer <jwt>` header (also sets `HttpOnly; SameSite=Strict` cookie `UDG_TOKEN`).

## Authentication

| Method | Endpoint | Auth | Description |
| --- | --- | --- | --- |
| POST | `/api/auth/login` | Public | Authenticate with `usernameOrEmail` + `password`, returns JWT & user profile |
| POST | `/api/auth/logout` | Required | Revokes JWT server-side (`revoked_tokens`) and clears cookie |
| GET | `/api/auth/me` | Required | Returns current authenticated user & tenant profile |

Example login:
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"usernameOrEmail":"admin","password":"YourStrongPassword!"}'
```

## Metadata & Dashboard

| Method | Endpoint | Auth | Description |
| --- | --- | --- | --- |
| GET | `/api/database-types` | Public | Lists supported engines, default ports, SSL modes & driver status |
| GET | `/api/dashboard` | Required | Connection counts, recent connections & recent audit activity |

## Database Connections

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | `/api/connections/test` | Tests connectivity without saving credentials |
| POST | `/api/connections` | Validates, encrypts password & saves connection |
| GET | `/api/connections` | Lists connections visible to current user within tenant |
| GET | `/api/connections/{id}` | Gets single connection (password never returned) |
| PUT | `/api/connections/{id}` | Updates connection (blank password retains existing secret) |
| DELETE | `/api/connections/{id}` | Closes pool, removes permissions & deletes connection |
| POST | `/api/connections/{id}/connect` | Opens isolated HikariCP pool for connection |
| POST | `/api/connections/{id}/disconnect` | Closes HikariCP pool and marks disconnected |

## Database Explorer

| Method | Endpoint | Query Params | Description |
| --- | --- | --- | --- |
| GET | `/api/connections/{id}/catalogs` | — | Lists database catalogs |
| GET | `/api/connections/{id}/schemas` | `catalog` | Lists schemas |
| GET | `/api/connections/{id}/tables` | `catalog`, `schema` | Lists tables & views |
| GET | `/api/connections/{id}/tables/{table}/columns` | `catalog`, `schema` | Columns, data types, PKs, FKs, indexes |
| GET | `/api/connections/{id}/tables/{table}/data` | `catalog`, `schema`, `page`, `size`, `sortBy`, `sortDir`, `search` | Server-side paginated rows |

## SQL Query Execution

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | `/api/connections/{id}/query` | Executes authorized SQL (`sql`, `maxRows`, `timeoutSeconds`, `confirmWrite`) |
| POST | `/api/connections/{id}/query/export` | Executes read-only SQL and downloads formula-safe CSV |
| GET | `/api/connections/{id}/query-history` | Paginated query history (`page`, `size`) |

## Audit Logs (Admin Only)

| Method | Endpoint | Query Params | Description |
| --- | --- | --- | --- |
| GET | `/api/audit-logs` | `action`, `page`, `size` | Tenant-scoped immutable audit log |

## Error Response Format

```json
{
  "timestamp": "2026-12-22T08:00:00Z",
  "status": 403,
  "errorCode": "READ_ONLY_VIOLATION",
  "message": "Write operation 'DELETE' is blocked. Connection is read-only or user lacks write permission.",
  "path": "/api/connections/.../query",
  "fieldErrors": {}
}
```
