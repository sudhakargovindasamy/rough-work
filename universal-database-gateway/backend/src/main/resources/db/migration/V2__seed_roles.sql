-- Seed standard RBAC roles.
-- Users and credentials are NEVER hardcoded here; configure bootstrap admin via environment variables.

INSERT INTO roles (id, name, description)
VALUES
    ('00000000-0000-0000-0000-000000000001', 'ROLE_ADMIN', 'Full tenant administration including user management, audit logs, and connection management'),
    ('00000000-0000-0000-0000-000000000002', 'ROLE_USER', 'Manage own database connections, browse metadata, and execute authorized read-only queries'),
    ('00000000-0000-0000-0000-000000000003', 'ROLE_QUERY_EDITOR', 'Execute read-only queries and authorized write queries on permitted connections'),
    ('00000000-0000-0000-0000-000000000004', 'ROLE_READONLY', 'Read-only access to browse schemas and view table data on permitted connections')
ON CONFLICT (name) DO NOTHING;
