# Rough Work

Personal staging and reference repository containing prototypes, experiments, and reusable modules for future and existing production projects.

## Projects

| Folder | Stack | Description | Reusable Features |
| --- | --- | --- | --- |
| [`universal-database-gateway/`](universal-database-gateway/) | Java, Spring Boot, React, TypeScript, Tailwind, Monaco | Multi-tenant database gateway supporting 11 JDBC engines: PostgreSQL (incl. Supabase), MySQL, Oracle, SQL Server, MariaDB, CockroachDB, ClickHouse, IBM Db2, Amazon Redshift, SQLite & DuckDB | Pluggable JDBC connector factory, isolated HikariCP pool manager, AES-256-GCM credential encryption, SSRF network policy validator, embedded path-traversal guard, SQL read-only/injection guard, JWT logout revocation, paginated table explorer, Monaco SQL editor + CSV export, automated cross-platform start/recover/clean scripts |

## Rules

- Keep each project or experiment in its own top-level folder.
- Never commit `.env` files, API keys, database passwords, or build artifacts (`target/`, `node_modules/`, `dist/`).
