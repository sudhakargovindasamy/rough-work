#!/usr/bin/env bash
set -euo pipefail

# PostgreSQL metadata database backup script for Universal Database Gateway.
# Run via cron or systemd timer; keep encrypted backups off-host.

BACKUP_DIR="${BACKUP_DIR:-/var/backups/universal-db-gateway}"
DB_NAME="${DB_NAME:-universal_db_gateway}"
DB_USER="${DB_USER:-udg_app}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/udg_${TIMESTAMP}.dump"

mkdir -p "${BACKUP_DIR}"
chmod 700 "${BACKUP_DIR}"

echo "[$(date -Is)] Starting backup of ${DB_NAME} -> ${OUT_FILE}"
pg_dump -h "${DB_HOST}" -p "${DB_PORT}" -U "${DB_USER}" -F c -f "${OUT_FILE}" "${DB_NAME}"
chmod 600 "${OUT_FILE}"

echo "[$(date -Is)] Pruning backups older than ${RETENTION_DAYS} days"
find "${BACKUP_DIR}" -name "udg_*.dump" -type f -mtime +"${RETENTION_DAYS}" -delete

echo "[$(date -Is)] Backup complete."
