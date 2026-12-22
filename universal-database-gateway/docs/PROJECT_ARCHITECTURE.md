# Project Architecture

## High-Level Architecture

```mermaid
flowchart LR
    U[Customer Browser] -->|HTTPS / REST + JWT| F[React + TypeScript + Monaco UI]
    F -->|"/api/*"| B[Spring Boot Gateway Backend]
    B --> SEC[Security Filter, RBAC, Rate Limit & SSRF Policy]
    SEC --> SVC[Auth & Connection Services]
    SVC --> ENC[AES-256-GCM Credential Encryption]
    SVC --> META[(Gateway PostgreSQL Metadata DB)]
    SVC --> AUD[Audit Log Service]
    SVC --> POOL[Isolated HikariCP Pool Manager]
    POOL --> FAC[Connector Factory & Driver Registry]
    FAC --> PG[(Customer PostgreSQL)]
    FAC --> MY[(Customer MySQL)]
    FAC --> OR[(Customer Oracle)]
    FAC --> MS[(Customer SQL Server)]
    FAC --> MA[(Customer MariaDB)]
```

## Core Design Principles

1. **Zero Direct Browser-to-DB Access**: The React frontend communicates strictly with Spring Boot REST APIs.
2. **Metadata Separation**: Only gateway users, tenants, encrypted connection profiles, permissions, query history, and audit logs live in the gateway PostgreSQL database. Customer business records stay on customer database servers.
3. **Fault Isolation**: Each customer database connection gets its own dedicated, bounded `HikariDataSource` pool. Pool exhaustion or network stalls on one connection cannot impact other tenants.
4. **Extensible Connector Abstraction**: Adding a new database engine only requires adding an enum value in `DatabaseType`, implementing `DatabaseConnector` as a Spring `@Component`, and adding the JDBC driver dependency in `pom.xml`.

## Backend Package Structure

```text
com.universaldatabasegateway
├── config          # Security, OpenAPI, typed config properties, optional bootstrap runner
├── controller      # Auth, Connections, Explorer, Query, AuditLog REST controllers
├── service         # AuthService, DatabaseConnectionService
├── repository      # Spring Data JPA repositories for gateway metadata
├── model           # JPA entities & enums (Tenant, User, Role, DatabaseConnection, etc.)
├── dto             # Request/response Java records (passwords never included in responses)
├── security        # JWT issue/validate, auth filter, SSRF NetworkPolicyValidator, RateLimitService
├── database
│   ├── connector   # DatabaseConnector interface + 5 vendor connectors
│   ├── factory     # DatabaseConnectorFactory + DatabaseDriverRegistry
│   ├── metadata    # DatabaseMetadataService, SqlQueryExecutionService, SqlSecurityGuard
│   └── pool        # DatabasePoolManager (HikariCP per connection)
├── encryption      # CredentialEncryptionService (AES-256-GCM)
├── exception       # GlobalExceptionHandler + DatabaseErrorSanitizer
└── audit           # AuditService (REQUIRES_NEW transactional persistence)
```

## Frontend Structure

```text
frontend/src
├── api.ts                 # Axios client, token interceptor, typed API helpers
├── types.ts               # Shared TypeScript interfaces matching backend DTOs
├── context/               # AuthContext & ThemeContext (light/dark)
├── components/            # Layout (responsive sidebar), StatusBadge, DbBadge
└── pages/
    ├── LoginPage.tsx
    ├── DashboardPage.tsx
    ├── ConnectionsPage.tsx
    ├── ConnectionFormPage.tsx
    ├── ExplorerPage.tsx   # Catalogs/schemas/tables/views + structure + paginated data
    ├── SqlEditorPage.tsx  # Monaco Editor + history + CSV export
    └── AuditLogsPage.tsx  # Admin-only immutable audit viewer
```
