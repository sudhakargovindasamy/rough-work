-- Run as PostgreSQL superuser (e.g., postgres) once during initial server setup.
-- Replace CHANGE_ME_STRONG_DB_PASSWORD with a randomly generated password before executing.

CREATE ROLE udg_app WITH LOGIN PASSWORD 'CHANGE_ME_STRONG_DB_PASSWORD';

CREATE DATABASE universal_db_gateway OWNER udg_app;

REVOKE ALL ON DATABASE universal_db_gateway FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE universal_db_gateway TO udg_app;
