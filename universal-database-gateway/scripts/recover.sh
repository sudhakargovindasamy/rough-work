#!/usr/bin/env bash
set -euo pipefail

# Universal Database Gateway - Linux / Ubuntu Recovery & Password Reset Tool
# Usage: ./scripts/recover.sh

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env"
JAR_PATH="${ROOT_DIR}/backend/target/universal-database-gateway-1.0.0.jar"

if [[ -f "$ENV_FILE" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "$ENV_FILE"
  set +a
fi

parse_pg_uri() {
  local clean="${DB_URL#jdbc:postgresql://}"
  local hostport="${clean%%/*}"
  PG_DB="${clean#*/}"
  PG_DB="${PG_DB%%\?*}"
  PG_HOST="${hostport%%:*}"
  PG_PORT="${hostport#*:}"
  [[ "$PG_PORT" == "$PG_HOST" ]] && PG_PORT="5432"
}

run_psql() {
  command -v psql >/dev/null 2>&1 || { echo "ERR: psql not installed (sudo apt install postgresql-client)"; exit 1; }
  parse_pg_uri
  PGPASSWORD="${DB_PASSWORD:-}" psql -h "$PG_HOST" -p "$PG_PORT" -U "${DB_USERNAME:-udg_app}" -d "$PG_DB" -v ON_ERROR_STOP=1 "$@"
}

echo
echo "====================================================="
echo " Universal Database Gateway - Recovery & Reset Tool"
echo "====================================================="
echo "1) Show local .env configuration summary (masked)"
echo "2) Reset Gateway web login user password (BCrypt)"
echo "3) Unlock a locked Gateway user account"
echo "4) List saved customer database connections (no passwords)"
echo "5) Recover (decrypt) a saved DB connection password (requires GATEWAY_ENCRYPTION_KEY)"
echo "6) Update/reset a saved DB connection password (re-encrypt)"
echo "7) Reset gateway PostgreSQL metadata user password (udg_app) & update .env"
echo "8) Show official recovery steps for PostgreSQL / MySQL / Oracle / SQL Server / MariaDB"
echo "0) Exit"
echo
read -r -p "Select option [0-8]: " CHOICE

case "$CHOICE" in
  1)
    [[ -f "$ENV_FILE" ]] || { echo ".env not found at $ENV_FILE"; exit 0; }
    while IFS= read -r line; do
      if [[ "$line" =~ ^(DB_PASSWORD|GATEWAY_ENCRYPTION_KEY|JWT_SECRET|GATEWAY_BOOTSTRAP_ADMIN_PASSWORD)=(.*)$ ]]; then
        k="${BASH_REMATCH[1]}"; v="${BASH_REMATCH[2]}"
        if (( ${#v} > 6 )); then echo "${k}=${v:0:3}***${v: -3}"; else echo "${k}=***"; fi
      else
        echo "$line"
      fi
    done < "$ENV_FILE"
    read -r -p $'\nReveal full DB_PASSWORD & keys on screen? (yes/NO): ' REVEAL
    if [[ "$REVEAL" == "yes" ]]; then
      echo "WARNING: Clear your terminal after reading!"
      cat "$ENV_FILE"
    fi
    ;;
  2)
    [[ -f "$JAR_PATH" ]] || { echo "ERR: JAR missing at $JAR_PATH"; exit 1; }
    read -r -p "Enter Gateway username or email to reset: " USER_ID
    read -r -s -p "Enter NEW password (min 8 chars): " NEW_PW; echo
    (( ${#NEW_PW} >= 8 )) || { echo "ERR: Password must be at least 8 chars."; exit 1; }
    HASH="$(printf '%s\n' "$NEW_PW" | java -jar "$JAR_PATH" --udg-bcrypt-hash)"
    ESC_USER="${USER_ID//\'/\'\'}"
    run_psql -c "UPDATE users SET password_hash = '${HASH}', failed_login_attempts = 0, locked = FALSE, locked_until = NULL, token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('${ESC_USER}') OR LOWER(email) = LOWER('${ESC_USER}');"
    echo "[OK] Password reset, account unlocked, and old sessions revoked for '${USER_ID}'."
    ;;
  3)
    read -r -p "Enter Gateway username or email to unlock: " USER_ID
    ESC_USER="${USER_ID//\'/\'\'}"
    run_psql -c "UPDATE users SET failed_login_attempts = 0, locked = FALSE, locked_until = NULL, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('${ESC_USER}') OR LOWER(email) = LOWER('${ESC_USER}');"
    echo "[OK] Account unlocked."
    ;;
  4)
    run_psql -c "SELECT id, name, db_type, host, port, database_name, username, status FROM database_connections ORDER BY name;"
    ;;
  5)
    [[ -f "$JAR_PATH" ]] || { echo "ERR: JAR missing at $JAR_PATH"; exit 1; }
    run_psql -c "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
    read -r -p "Enter connection ID (UUID) to decrypt: " CONN_ID
    if [[ -z "${GATEWAY_ENCRYPTION_KEY:-}" ]]; then
      read -r -p "Enter GATEWAY_ENCRYPTION_KEY (Base64): " GATEWAY_ENCRYPTION_KEY
      export GATEWAY_ENCRYPTION_KEY
    fi
    ENC="$(run_psql -t -A -c "SELECT encrypted_password FROM database_connections WHERE id = '${CONN_ID}'::uuid;")"
    [[ -n "$ENC" ]] || { echo "ERR: Connection not found."; exit 1; }
    echo "WARNING: Password will display below. Clear terminal after viewing!"
    printf '%s\n' "$ENC" | java -jar "$JAR_PATH" --udg-decrypt
    ;;
  6)
    [[ -f "$JAR_PATH" ]] || { echo "ERR: JAR missing at $JAR_PATH"; exit 1; }
    run_psql -c "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
    read -r -p "Enter connection ID (UUID) to update: " CONN_ID
    read -r -s -p "Enter NEW database password: " NEW_DB_PW; echo
    ENC="$(printf '%s\n' "$NEW_DB_PW" | java -jar "$JAR_PATH" --udg-encrypt)"
    VER="${GATEWAY_ENCRYPTION_KEY_VERSION:-v1}"
    run_psql -c "UPDATE database_connections SET encrypted_password = '${ENC}', encryption_key_version = '${VER}', status = 'DISCONNECTED', last_error_message = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = '${CONN_ID}'::uuid;"
    echo "[OK] Saved connection password updated and re-encrypted."
    ;;
  7)
    read -r -s -p "Enter NEW password for PostgreSQL role 'udg_app': " NEW_PG_PW; echo
    ESC="${NEW_PG_PW//\'/\'\'}"
    sudo -u postgres psql -c "ALTER ROLE udg_app WITH PASSWORD '${ESC}';"
    if [[ -f "$ENV_FILE" ]]; then
      sed -i "s|^DB_PASSWORD=.*|DB_PASSWORD=${NEW_PG_PW}|" "$ENV_FILE"
      chmod 600 "$ENV_FILE"
      echo "[OK] Updated PostgreSQL role AND ${ENV_FILE}."
    fi
    ;;
  8)
    cat <<'EOF'
=== Official Database Admin Password Recovery Steps ===

1. PostgreSQL (postgres user on Ubuntu):
   sudo -u postgres psql -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"

2. MySQL / MariaDB (root password):
   Stop service -> start with --skip-grant-tables --skip-networking ->
   FLUSH PRIVILEGES; ALTER USER 'root'@'localhost' IDENTIFIED BY 'NewPassword!';
   Restart service normally.

3. Oracle Database:
   su - oracle -c "sqlplus / as sysdba"
   ALTER USER <username> IDENTIFIED BY "NewPassword!";

4. Microsoft SQL Server (sa password):
   Stop mssql-server -> sudo /opt/mssql/bin/mssql-conf set-sa-password -> start mssql-server.

NOTE: Gateway web login passwords use one-way BCrypt hashing and cannot be reversed — use Option 2 to reset them.
EOF
    ;;
  0) exit 0 ;;
  *) echo "Invalid option." ;;
esac
