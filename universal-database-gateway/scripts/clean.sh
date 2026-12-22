#!/usr/bin/env bash
set -euo pipefail

# Universal Database Gateway - One-Click Fresh Reset / Clean Script (Linux / Ubuntu)
# Safely stops running servers, optionally backs up or deletes .env,
# and drops ONLY the gateway's own database ('universal_db_gateway') and role ('udg_app').
# Customer databases and all other PostgreSQL databases are NOT touched.
#
# Usage: ./scripts/clean.sh

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env"
CACHE_DIR="${SCRIPT_DIR}/.cache"

info() { printf '  \033[36m[INFO]\033[0m %s\n' "$*"; }
ok()   { printf '  \033[32m[OK]\033[0m   %s\n' "$*"; }
warn() { printf '  \033[33m[WARN]\033[0m %s\n' "$*"; }

echo
echo "=============================================================="
echo "  UNIVERSAL DATABASE GATEWAY - FRESH RESET / CLEAN TOOL"
echo "=============================================================="
echo "  This will reset your LOCAL app setup so you can run"
echo "  ./scripts/start.sh completely fresh:"
echo "    1. Stop running gateway backend (java) & frontend (vite)"
echo "    2. Drop ONLY local DB 'universal_db_gateway' & user 'udg_app'"
echo "       (All other databases & customer DBs stay UNTOUCHED.)"
echo "    3. Remove .env (with optional backup to .env.backup)"
echo

read -r -p "  Type 'yes' to continue (or press Enter to cancel): " CONFIRM
if [[ "$CONFIRM" != "yes" ]]; then
  info "Cancelled. Nothing was changed."
  exit 0
fi

echo
info "Step 1/4: Stopping running gateway servers..."
pkill -f "universal-database-gateway-1.0.0.jar" 2>/dev/null || true
pkill -f "vite" 2>/dev/null || true
sleep 1
ok "Stop signals sent."

IS_LOCAL_DB=1
if [[ -f "$ENV_FILE" ]]; then
  DB_LINE="$(grep -E '^DB_URL=' "$ENV_FILE" || true)"
  if [[ -n "$DB_LINE" && "$DB_LINE" != *"localhost:5432"* && "$DB_LINE" != *"127.0.0.1:5432"* ]]; then
    IS_LOCAL_DB=0
  fi
fi

echo
if (( IS_LOCAL_DB == 1 )) && command -v psql >/dev/null 2>&1; then
  info "Step 2/4: Resetting local PostgreSQL DB 'universal_db_gateway' & user 'udg_app'..."
  read -r -p "  Drop local database 'universal_db_gateway' & role 'udg_app'? (y/n) [default: y]: " DROP_DB
  DROP_DB="${DROP_DB:-y}"
  if [[ "$DROP_DB" =~ ^[Yy]$ ]]; then
    sudo -u postgres psql -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'universal_db_gateway' AND pid <> pg_backend_pid();" >/dev/null || true
    sudo -u postgres psql -c "DROP DATABASE IF EXISTS universal_db_gateway;"
    sudo -u postgres psql -c "DROP ROLE IF EXISTS udg_app;"
    ok "Dropped database 'universal_db_gateway' and role 'udg_app'."
  else
    info "Skipped dropping local database."
  fi
else
  info "Step 2/4: Skipping local DB drop (Cloud DB configured or psql not installed)."
fi

echo
info "Step 3/4: Removing .env setup file..."
if [[ -f "$ENV_FILE" ]]; then
  read -r -p "  Keep a backup copy as .env.backup first? (y/n) [default: n]: " BACKUP
  if [[ "$BACKUP" =~ ^[Yy]$ ]]; then
    cp -f "$ENV_FILE" "${ROOT_DIR}/.env.backup"
    chmod 600 "${ROOT_DIR}/.env.backup"
    ok "Backed up to: ${ROOT_DIR}/.env.backup"
  fi
  rm -f "$ENV_FILE"
  ok "Deleted .env"
else
  info "No .env file found (already clean)."
fi

echo
info "Step 4/4: Download cache check (${CACHE_DIR})"
if [[ -d "$CACHE_DIR" ]]; then
  read -r -p "  Also delete downloaded installer cache (scripts/.cache)? (y/n) [default: n]: " CLEAR_CACHE
  if [[ "$CLEAR_CACHE" =~ ^[Yy]$ ]]; then
    rm -rf "$CACHE_DIR"
    ok "Deleted scripts/.cache"
  else
    info "Kept scripts/.cache (faster next setup)."
  fi
else
  info "No download cache present."
fi

echo
echo "=============================================================="
echo "  CLEAN COMPLETE! READY FOR A FRESH START."
echo "  Run ./scripts/start.sh to set up & start again."
echo "=============================================================="
