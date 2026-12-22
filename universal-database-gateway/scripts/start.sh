#!/usr/bin/env bash
set -euo pipefail

# Universal Database Gateway - Linux / Ubuntu Startup Script
# Usage: ./scripts/start.sh [dev|prod]

MODE="${1:-dev}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKEND_DIR="${ROOT_DIR}/backend"
FRONTEND_DIR="${ROOT_DIR}/frontend"
ENV_FILE="${ROOT_DIR}/.env"
JAR_PATH="${BACKEND_DIR}/target/universal-database-gateway-1.0.0.jar"

info() { printf '\033[36m[INFO]\033[0m %s\n' "$*"; }
ok()   { printf '\033[32m[OK]\033[0m   %s\n' "$*"; }
warn() { printf '\033[33m[WARN]\033[0m %s\n' "$*"; }
err()  { printf '\033[31m[ERR]\033[0m  %s\n' "$*" >&2; }

# 1. Check prereqs
command -v java >/dev/null 2>&1 || { err "Java 21+ not installed. Run: sudo apt install openjdk-21-jdk"; exit 1; }
command -v npm  >/dev/null 2>&1 || { err "Node.js/npm not installed. Install Node 20+."; exit 1; }
ok "Java: $(java -version 2>&1 | head -n1)"

gen_key() {
  local bytes="$1"
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -base64 "$bytes" | tr -d '\n'
  else
    head -c "$bytes" /dev/urandom | base64 | tr -d '\n'
  fi
}

# 2. Load or initialize .env (never overwrite existing encryption key!)
if [[ ! -f "$ENV_FILE" ]]; then
  info "No .env found. Running first-time setup..."
  read -r -s -p "Enter password for PostgreSQL user 'udg_app': " DB_PASS; echo
  [[ -n "$DB_PASS" ]] || { err "Database password cannot be empty."; exit 1; }

  read -r -p "Bootstrap admin username [admin]: " ADMIN_USER
  ADMIN_USER="${ADMIN_USER:-admin}"
  read -r -p "Bootstrap admin email [admin@example.local]: " ADMIN_EMAIL
  ADMIN_EMAIL="${ADMIN_EMAIL:-admin@example.local}"
  read -r -s -p "Bootstrap admin password (min 12 chars): " ADMIN_PASS; echo

  AES_KEY="$(gen_key 32)"
  JWT_KEY="$(gen_key 48)"

  umask 077
  cat > "$ENV_FILE" <<EOF
SPRING_PROFILES_ACTIVE=${MODE}
SERVER_PORT=8080
DB_URL=jdbc:postgresql://localhost:5432/universal_db_gateway
DB_USERNAME=udg_app
DB_PASSWORD=${DB_PASS}
GATEWAY_ENCRYPTION_KEY=${AES_KEY}
GATEWAY_ENCRYPTION_KEY_VERSION=v1
JWT_SECRET=${JWT_KEY}
CORS_ALLOWED_ORIGINS=http://localhost:5173,http://localhost:3000
GATEWAY_BOOTSTRAP_ENABLED=true
GATEWAY_BOOTSTRAP_TENANT=Default Organization
GATEWAY_BOOTSTRAP_TENANT_SLUG=default
GATEWAY_BOOTSTRAP_ADMIN_USERNAME=${ADMIN_USER}
GATEWAY_BOOTSTRAP_ADMIN_EMAIL=${ADMIN_EMAIL}
GATEWAY_BOOTSTRAP_ADMIN_PASSWORD=${ADMIN_PASS}
EOF
  chmod 600 "$ENV_FILE"
  ok "Created ${ENV_FILE} (chmod 600). Keep a secure backup of GATEWAY_ENCRYPTION_KEY!"

  if command -v psql >/dev/null 2>&1; then
    read -r -p "Create PostgreSQL role 'udg_app' & DB 'universal_db_gateway' now? (y/N): " CREATE_DB
    if [[ "$CREATE_DB" =~ ^[Yy]$ ]]; then
      ESC_PASS="${DB_PASS//\'/\'\'}"
      sudo -u postgres psql -c "DO \$\$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='udg_app') THEN CREATE ROLE udg_app WITH LOGIN PASSWORD '${ESC_PASS}'; END IF; END \$\$;"
      sudo -u postgres psql -c "CREATE DATABASE universal_db_gateway OWNER udg_app;" || true
      ok "PostgreSQL database setup complete."
    fi
  fi
fi

# Export .env safely
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a
export SPRING_PROFILES_ACTIVE="$MODE"

# 3. Build backend JAR if missing
if [[ ! -f "$JAR_PATH" ]]; then
  command -v mvn >/dev/null 2>&1 || { err "Maven not found and JAR missing. Run: sudo apt install maven"; exit 1; }
  info "Building backend JAR..."
  mvn -f "${BACKEND_DIR}/pom.xml" package -DskipTests -B
fi

# 4. Install frontend dependencies if missing
if [[ ! -d "${FRONTEND_DIR}/node_modules" ]]; then
  info "Installing frontend dependencies..."
  npm --prefix "$FRONTEND_DIR" install
fi

# 5. Start backend + frontend and clean up both on Ctrl+C
BACKEND_PID=""
FRONTEND_PID=""
cleanup() {
  info "Stopping services..."
  [[ -n "$FRONTEND_PID" ]] && kill "$FRONTEND_PID" 2>/dev/null || true
  [[ -n "$BACKEND_PID"  ]] && kill "$BACKEND_PID"  2>/dev/null || true
}
trap cleanup EXIT INT TERM

info "Starting Spring Boot backend on http://localhost:${SERVER_PORT:-8080} ..."
java -jar "$JAR_PATH" &
BACKEND_PID=$!

sleep 3
info "Starting React frontend on http://localhost:5173 ..."
npm --prefix "$FRONTEND_DIR" run dev &
FRONTEND_PID=$!

ok "Universal Database Gateway running! Open http://localhost:5173"
info "Forgot a password? Run: ./scripts/recover.sh"
wait "$BACKEND_PID" "$FRONTEND_PID"
