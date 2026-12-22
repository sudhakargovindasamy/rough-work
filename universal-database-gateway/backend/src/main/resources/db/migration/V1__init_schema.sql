-- Universal Database Gateway - Initial Metadata Schema (PostgreSQL)
-- Stores ONLY gateway metadata, users, encrypted credentials, query history, and audit logs.
-- Customer database records are NEVER stored in this database.

CREATE TABLE tenants (
    id              UUID PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    slug            VARCHAR(100) NOT NULL UNIQUE,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    max_connections INTEGER NOT NULL DEFAULT 25,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE roles (
    id          UUID PRIMARY KEY,
    name        VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255)
);

CREATE TABLE users (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL REFERENCES tenants(id) ON DELETE RESTRICT,
    username              VARCHAR(100) NOT NULL UNIQUE,
    email                 VARCHAR(255) NOT NULL UNIQUE,
    full_name             VARCHAR(150),
    password_hash         VARCHAR(255) NOT NULL,
    enabled               BOOLEAN NOT NULL DEFAULT TRUE,
    locked                BOOLEAN NOT NULL DEFAULT FALSE,
    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    token_version         INTEGER NOT NULL DEFAULT 0,
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_users_tenant_id ON users(tenant_id);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE database_connections (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    created_by              UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    name                    VARCHAR(150) NOT NULL,
    description             VARCHAR(500),
    db_type                 VARCHAR(30) NOT NULL,
    host                    VARCHAR(255) NOT NULL,
    port                    INTEGER NOT NULL,
    database_name           VARCHAR(255) NOT NULL,
    oracle_connection_mode  VARCHAR(20),
    username                VARCHAR(255) NOT NULL,
    encrypted_password      TEXT NOT NULL,
    encryption_key_version  VARCHAR(20) NOT NULL DEFAULT 'v1',
    ssl_enabled             BOOLEAN NOT NULL DEFAULT FALSE,
    ssl_mode                VARCHAR(40),
    ssl_trust_server_cert   BOOLEAN NOT NULL DEFAULT FALSE,
    connection_timeout_ms   INTEGER NOT NULL DEFAULT 10000,
    query_timeout_seconds   INTEGER NOT NULL DEFAULT 30,
    max_pool_size           INTEGER NOT NULL DEFAULT 5,
    read_only               BOOLEAN NOT NULL DEFAULT TRUE,
    extra_options_json      TEXT,
    status                  VARCHAR(30) NOT NULL DEFAULT 'DISCONNECTED',
    last_connected_at       TIMESTAMPTZ,
    last_tested_at          TIMESTAMPTZ,
    last_error_message      VARCHAR(1000),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_tenant_connection_name UNIQUE (tenant_id, name),
    CONSTRAINT chk_db_type CHECK (db_type IN ('POSTGRESQL', 'MYSQL', 'ORACLE', 'SQL_SERVER', 'MARIADB')),
    CONSTRAINT chk_port_range CHECK (port BETWEEN 1 AND 65535),
    CONSTRAINT chk_pool_size CHECK (max_pool_size BETWEEN 1 AND 25),
    CONSTRAINT chk_oracle_mode CHECK (oracle_connection_mode IS NULL OR oracle_connection_mode IN ('SERVICE_NAME', 'SID')),
    CONSTRAINT chk_conn_status CHECK (status IN ('CONNECTED', 'DISCONNECTED', 'FAILED', 'TESTING'))
);

CREATE INDEX idx_db_conn_tenant_id ON database_connections(tenant_id);
CREATE INDEX idx_db_conn_status ON database_connections(status);

CREATE TABLE connection_permissions (
    id              UUID PRIMARY KEY,
    connection_id   UUID NOT NULL REFERENCES database_connections(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    can_view        BOOLEAN NOT NULL DEFAULT TRUE,
    can_query_read  BOOLEAN NOT NULL DEFAULT TRUE,
    can_query_write BOOLEAN NOT NULL DEFAULT FALSE,
    can_manage      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_connection_user_perm UNIQUE (connection_id, user_id)
);

CREATE INDEX idx_conn_perm_user_id ON connection_permissions(user_id);

CREATE TABLE query_history (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    connection_id     UUID NOT NULL REFERENCES database_connections(id) ON DELETE CASCADE,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sql_text          TEXT NOT NULL,
    statement_type    VARCHAR(30) NOT NULL,
    status            VARCHAR(20) NOT NULL,
    row_count         INTEGER NOT NULL DEFAULT 0,
    execution_time_ms BIGINT NOT NULL DEFAULT 0,
    error_message     VARCHAR(1000),
    executed_at       TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_qh_status CHECK (status IN ('SUCCESS', 'FAILED', 'BLOCKED', 'TIMEOUT'))
);

CREATE INDEX idx_query_history_conn_time ON query_history(connection_id, executed_at DESC);
CREATE INDEX idx_query_history_tenant_time ON query_history(tenant_id, executed_at DESC);

CREATE TABLE audit_logs (
    id            UUID PRIMARY KEY,
    tenant_id     UUID REFERENCES tenants(id) ON DELETE SET NULL,
    user_id       UUID REFERENCES users(id) ON DELETE SET NULL,
    username      VARCHAR(100),
    action        VARCHAR(80) NOT NULL,
    resource_type VARCHAR(50),
    resource_id   VARCHAR(100),
    status        VARCHAR(20) NOT NULL,
    ip_address    VARCHAR(64),
    user_agent    VARCHAR(500),
    details       VARCHAR(2000),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_audit_status CHECK (status IN ('SUCCESS', 'FAILURE', 'DENIED'))
);

CREATE INDEX idx_audit_logs_tenant_time ON audit_logs(tenant_id, created_at DESC);
CREATE INDEX idx_audit_logs_action ON audit_logs(action);

CREATE TABLE revoked_tokens (
    jti        VARCHAR(128) PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_revoked_tokens_expires ON revoked_tokens(expires_at);
