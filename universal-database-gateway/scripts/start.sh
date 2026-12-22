#!/usr/bin/env bash
set -euo pipefail

# Universal Database Gateway - Zero-Stress Automated Linux / Ubuntu Launcher
# Automatically detects and installs missing tools:
#   - Java 21+ (openjdk-21-jdk via apt)
#   - Node.js 20 LTS & npm
#   - Apache Maven (if JAR needs building)
#   - Local PostgreSQL (if chosen & missing) + service start + DB/user setup
#
# Usage: ./scripts/start.sh [dev|prod]

MODE="${1:-dev}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKEND_DIR="${ROOT_DIR}/backend"
FRONTEND_DIR="${ROOT_DIR}/frontend"
ENV_FILE="${ROOT_DIR}/.env"
JAR_PATH="${BACKEND_DIR}/target/universal-database-gateway-1.0.0.jar"

step() {
  echo
  printf '\033[36m--------------------------------------------------------------\033[0m\n'
  printf '\033[36m STEP %s : %s\033[0m\n' "$1" "$2"
  printf '\033[36m--------------------------------------------------------------\033[0m\n'
}
info() { printf '  \033[36m[INFO]\033[0m %s\n' "$*"; }
ok()   { printf '  \033[32m[OK]\033[0m   %s\n' "$*"; }
warn() { printf '  \033[33m[WARN]\033[0m %s\n' "$*"; }
err()  { printf '  \033[31m[ERR]\033[0m  %s\n' "$*" >&2; }

apt_install() {
  if command -v apt-get >/dev/null 2>&1; then
    info "Installing $* using apt-get (you may be asked for your sudo password)..."
    sudo apt-get update -y
    sudo apt-get install -y "$@"
    return 0
  fi
  return 1
}

get_java_major() {
  java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -n1
}

read_confirmed_pw() {
  local prompt="$1" min_len="$2" p1 p2
  while true; do
    read -r -s -p "  ${prompt}: " p1; echo
    if (( ${#p1} < min_len )); then
      warn "Please enter at least ${min_len} characters (nothing was saved, try again)."
      continue
    fi
    read -r -s -p "  Type the same password again to confirm: " p2; echo
    if [[ "$p1" != "$p2" ]]; then
      warn "Passwords did not match. Please try again."
      continue
    fi
    REPLY="$p1"
    return 0
  done
}

gen_key() {
  local bytes="$1"
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -base64 "$bytes" | tr -d '\n'
  else
    head -c "$bytes" /dev/urandom | base64 | tr -d '\n'
  fi
}

echo
echo "=============================================================="
echo "  UNIVERSAL DATABASE GATEWAY - AUTO SETUP & LAUNCHER"
echo "=============================================================="
echo "  Relax! This script finds missing software (Java, Node.js,"
echo "  Maven, PostgreSQL), installs it for you, guides setup in"
echo "  plain English, and starts the app automatically."

# 1. Auto-find or auto-install Java 21+
step "1" "Checking Java 21+ (required for backend)"
JAVA_OK=0
if command -v java >/dev/null 2>&1; then
  JV="$(get_java_major || echo 0)"
  if [[ -n "$JV" ]] && (( JV >= 21 )); then
    JAVA_OK=1
    ok "Found Java ${JV}: $(command -v java)"
  else
    warn "Found older Java ${JV}. Need Java 21+."
  fi
fi

if (( JAVA_OK == 0 )); then
  warn "Installing OpenJDK 21 automatically..."
  apt_install openjdk-21-jdk || { err "Please install Java 21+ manually and re-run."; exit 1; }
  JV="$(get_java_major || echo 0)"
  ok "Java ${JV} installed and ready."
fi

# 2. Auto-find or auto-install Node.js & npm
step "2" "Checking Node.js & npm (required for frontend website)"
if ! command -v npm >/dev/null 2>&1; then
  warn "Node.js / npm not found. Installing Node.js 20 LTS automatically..."
  if command -v apt-get >/dev/null 2>&1; then
    apt_install curl ca-certificates || true
    curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash - || true
    apt_install nodejs || apt_install nodejs npm
  else
    err "Please install Node.js 20+ manually and re-run."
    exit 1
  fi
fi
ok "Using Node $(node -v) / npm $(npm -v)"

# 3. Guided .env setup OR load existing .env
step "3" "Database & Login Setup (.env file)"
if [[ ! -f "$ENV_FILE" ]]; then
  echo
  warn "First-time setup! We only ask these questions ONCE."
  echo "  Next time you run this script, it starts automatically."
  echo
  echo "  QUESTION A: Where should the app store its users & saved connections?"
  echo "    (Customer data always stays on customer databases - NOT here.)"
  echo "    [1] Local PostgreSQL on THIS server (script installs it if missing!)"
  echo "    [2] Cloud PostgreSQL (Supabase, Neon, AWS RDS, Render)"
  echo

  DB_CHOICE=""
  while [[ "$DB_CHOICE" != "1" && "$DB_CHOICE" != "2" ]]; do
    read -r -p "  Type 1 or 2 and press Enter [default: 1]: " DB_CHOICE
    DB_CHOICE="${DB_CHOICE:-1}"
    [[ "$DB_CHOICE" == "1" || "$DB_CHOICE" == "2" ]] || warn "Please type only 1 or 2."
  done

  if [[ "$DB_CHOICE" == "1" ]]; then
    DB_URL="jdbc:postgresql://localhost:5432/universal_db_gateway"
    DB_USER="udg_app"

    # Auto-install PostgreSQL if missing
    if ! command -v psql >/dev/null 2>&1 || ! systemctl list-unit-files 'postgresql*.service' >/dev/null 2>&1; then
      warn "Local PostgreSQL is NOT installed yet. Installing automatically..."
      apt_install postgresql postgresql-client || { err "Install PostgreSQL manually or choose option 2 (Cloud DB)."; exit 1; }
    fi
    if command -v systemctl >/dev/null 2>&1; then
      info "Ensuring PostgreSQL service is running..."
      sudo systemctl enable --now postgresql || true
      ok "PostgreSQL service active."
    fi

    echo
    echo "  QUESTION B: Choose a password for the app's database user 'udg_app'"
    echo "    - This is NOT your Ubuntu login password."
    echo "    - Make up a new strong password (example: Gateway@2026!) and remember it."
    echo "    - Characters stay hidden while typing (normal for security)."
    read_confirmed_pw "Enter password for 'udg_app' (min 8 chars)" 8
    DB_PASS="$REPLY"
  else
    echo
    echo "  CLOUD POSTGRESQL DETAILS (Example for Supabase):"
    echo "    Supabase Dashboard -> click 'Connect' at the top -> URI -> Session pooler."
    echo "    Host looks like : aws-0-ap-northeast-1.pooler.supabase.com"
    echo "    Port            : 5432"
    echo "    Database name   : postgres"
    echo "    Username        : postgres.<your-project-ref>"
    echo
    PG_HOST=""
    while [[ -z "$PG_HOST" ]]; do
      read -r -p "  Paste Hostname (do NOT include postgresql://): " PG_HOST
    done
    read -r -p "  Port [default: 5432]: " PG_PORT
    PG_PORT="${PG_PORT:-5432}"
    read -r -p "  Database name [default: postgres]: " PG_DB
    PG_DB="${PG_DB:-postgres}"
    DB_USER=""
    while [[ -z "$DB_USER" ]]; do
      read -r -p "  Database username (e.g. postgres.xxxx): " DB_USER
    done
    echo "  Enter your existing cloud database password (hidden while typing):"
    DB_PASS=""
    while [[ -z "$DB_PASS" ]]; do
      read -r -s -p "  Database password: " DB_PASS; echo
      [[ -n "$DB_PASS" ]] || warn "Password cannot be empty."
    done
    DB_URL="jdbc:postgresql://${PG_HOST}:${PG_PORT}/${PG_DB}?sslmode=require"
  fi

  echo
  echo "  QUESTION C: Create your first WEBSITE login account (Admin)"
  echo "    - Use these details to sign in at http://localhost:5173"
  echo "    - Press Enter to accept the [default] in brackets."
  read -r -p "  Admin username [default: admin]: " ADMIN_USER
  ADMIN_USER="${ADMIN_USER:-admin}"
  read -r -p "  Admin email [default: admin@example.local]: " ADMIN_EMAIL
  ADMIN_EMAIL="${ADMIN_EMAIL:-admin@example.local}"
  echo "  Choose a website login password (min 12 chars, example: MyAdminPass!2026)"
  read_confirmed_pw "Admin login password (min 12 chars)" 12
  ADMIN_PASS="$REPLY"

  AES_KEY="$(gen_key 32)"
  JWT_KEY="$(gen_key 48)"

  umask 077
  cat > "$ENV_FILE" <<EOF
SPRING_PROFILES_ACTIVE=${MODE}
SERVER_PORT=8080
DB_URL=${DB_URL}
DB_USERNAME=${DB_USER}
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
  ok "Saved settings to: ${ENV_FILE} (chmod 600)"
  warn "Keep a safe backup of .env (it holds the key that unlocks saved DB passwords)."

  if [[ "$DB_CHOICE" == "1" ]]; then
    info "Creating local PostgreSQL user 'udg_app' & database 'universal_db_gateway'..."
    ESC_PASS="${DB_PASS//\'/\'\'}"
    sudo -u postgres psql -c "DO \$\$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='udg_app') THEN CREATE ROLE udg_app WITH LOGIN PASSWORD '${ESC_PASS}'; END IF; END \$\$;"
    sudo -u postgres psql -c "CREATE DATABASE universal_db_gateway OWNER udg_app;" 2>/dev/null || true
    ok "Local PostgreSQL database setup complete."
  fi
else
  ok "Using existing setup file: ${ENV_FILE}"
  info "(To start completely fresh, delete .env and drop universal_db_gateway DB.)"
fi

set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a
export SPRING_PROFILES_ACTIVE="$MODE"

if [[ "${DB_URL:-}" == *"localhost:5432"* || "${DB_URL:-}" == *"127.0.0.1:5432"* ]] && command -v systemctl >/dev/null 2>&1; then
  sudo systemctl start postgresql 2>/dev/null || true
fi

# 4. Build backend JAR & install frontend packages automatically if missing
step "4" "Preparing & Starting Servers"
if [[ ! -f "$JAR_PATH" ]]; then
  if ! command -v mvn >/dev/null 2>&1; then
    warn "Maven not found. Installing automatically..."
    apt_install maven || { err "Install Maven 3.9+ manually and re-run."; exit 1; }
  fi
  info "Building backend server (first time takes ~1 minute)..."
  mvn -f "${BACKEND_DIR}/pom.xml" package -DskipTests -B
else
  ok "Backend JAR ready."
fi

if [[ ! -d "${FRONTEND_DIR}/node_modules" ]]; then
  info "Installing frontend packages (first time takes ~30 seconds)..."
  npm --prefix "$FRONTEND_DIR" install
else
  ok "Frontend packages ready."
fi

BACKEND_PID=""
FRONTEND_PID=""
cleanup() {
  info "Stopping servers..."
  [[ -n "$FRONTEND_PID" ]] && kill "$FRONTEND_PID" 2>/dev/null || true
  [[ -n "$BACKEND_PID"  ]] && kill "$BACKEND_PID"  2>/dev/null || true
}
trap cleanup EXIT INT TERM

info "Starting backend server on http://localhost:${SERVER_PORT:-8080} ..."
java -jar "$JAR_PATH" &
BACKEND_PID=$!

sleep 3
info "Starting frontend website on http://localhost:5173 ..."
npm --prefix "$FRONTEND_DIR" run dev &
FRONTEND_PID=$!

echo
echo "=============================================================="
echo "  ALL SET! WAIT ~10 SECONDS, THEN OPEN:"
echo "    Website      : http://localhost:5173"
echo "    Health Check : http://localhost:${SERVER_PORT:-8080}/actuator/health"
echo "    Login user   : ${GATEWAY_BOOTSTRAP_ADMIN_USERNAME:-admin}"
echo
echo "  Press Ctrl+C to stop both servers."
echo "  Forgot a password? Run: ./scripts/recover.sh"
echo "=============================================================="
wait "$BACKEND_PID" "$FRONTEND_PID"
