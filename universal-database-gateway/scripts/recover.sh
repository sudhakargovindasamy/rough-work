#!/usr/bin/env bash
set -euo pipefail

# Universal Database Gateway - Beginner-Friendly Linux / Ubuntu Recovery & Reset Tool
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
  command -v psql >/dev/null 2>&1 || { echo "ERR: psql not installed (run: sudo apt install -y postgresql-client)"; exit 1; }
  parse_pg_uri
  PGPASSWORD="${DB_PASSWORD:-}" psql -h "$PG_HOST" -p "$PG_PORT" -U "${DB_USERNAME:-udg_app}" -d "$PG_DB" -v ON_ERROR_STOP=1 "$@"
}

echo
echo "=============================================================="
echo "  UNIVERSAL DATABASE GATEWAY - PASSWORD & INFO RECOVERY TOOL"
echo "=============================================================="
echo "  Pick the situation that matches your problem:"
echo
echo "  1) Check my setup details (.env file)"
echo "     -> Use if you forgot which database host/username/email is configured."
echo "  2) Reset my WEBSITE login password (admin or any user)"
echo "     -> Use if you cannot log in at http://localhost:5173."
echo "  3) Unlock a locked website user account"
echo "     -> Use if you entered the wrong password 5 times and got locked out."
echo "  4) List all saved customer database connections (no passwords shown)"
echo "     -> Shows ID, name, database type, host, port, and username."
echo "  5) Recover (show) a saved customer database password"
echo "     -> Decrypts it using GATEWAY_ENCRYPTION_KEY from your .env file."
echo "  6) Save a NEW password for an existing database connection"
echo "     -> Use if you changed the password on Supabase/MySQL/Oracle/etc."
echo "  7) Reset local metadata database password ('udg_app') & update .env"
echo "     -> Use if the backend fails with password authentication failed for udg_app."
echo "  8) Forgot your main DB server password (postgres / root / sa / oracle)?"
echo "     -> Shows step-by-step official instructions to reset it safely."
echo "  0) Exit"
echo
read -r -p "  Enter a number from 0 to 8 and press Enter: " CHOICE

case "$CHOICE" in
  1)
    [[ -f "$ENV_FILE" ]] || { echo "  No .env file found at $ENV_FILE. Run ./scripts/start.sh first."; exit 0; }
    echo
    while IFS= read -r line; do
      if [[ "$line" =~ ^(DB_PASSWORD|GATEWAY_ENCRYPTION_KEY|JWT_SECRET|GATEWAY_BOOTSTRAP_ADMIN_PASSWORD)=(.*)$ ]]; then
        k="${BASH_REMATCH[1]}"; v="${BASH_REMATCH[2]}"
        if (( ${#v} > 6 )); then echo "  ${k}=${v:0:3}***${v: -3}"; else echo "  ${k}=***"; fi
      else
        echo "  $line"
      fi
    done < "$ENV_FILE"
    echo
    read -r -p "  Show FULL unmasked passwords & keys on screen? (type 'yes' to confirm): " REVEAL
    if [[ "$REVEAL" == "yes" ]]; then
      echo "  WARNING: Make sure nobody is looking at your screen. Clear terminal afterward!"
      cat "$ENV_FILE"
    fi
    ;;
  2)
    [[ -f "$JAR_PATH" ]] || { echo "  ERR: Backend JAR missing at $JAR_PATH. Run ./scripts/start.sh first."; exit 1; }
    echo
    echo "  Note: Website login passwords use one-way BCrypt hashing."
    echo "  We cannot show the old password, so let's set a new one."
    read -r -p "  Enter website username or email (example: admin): " USER_ID
    read -r -s -p "  Enter NEW password (minimum 8 chars, hidden while typing): " NEW_PW; echo
    (( ${#NEW_PW} >= 8 )) || { echo "  ERR: Password must be at least 8 characters."; exit 1; }
    HASH="$(printf '%s\n' "$NEW_PW" | java -jar "$JAR_PATH" --udg-bcrypt-hash)"
    ESC_USER="${USER_ID//\'/\'\'}"
    run_psql -c "UPDATE users SET password_hash = '${HASH}', failed_login_attempts = 0, locked = FALSE, locked_until = NULL, token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('${ESC_USER}') OR LOWER(email) = LOWER('${ESC_USER}');"
    echo "  [OK] Done! Password reset, account unlocked, and old sessions logged out for '${USER_ID}'."
    ;;
  3)
    read -r -p "  Enter locked website username or email (example: admin): " USER_ID
    ESC_USER="${USER_ID//\'/\'\'}"
    run_psql -c "UPDATE users SET failed_login_attempts = 0, locked = FALSE, locked_until = NULL, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('${ESC_USER}') OR LOWER(email) = LOWER('${ESC_USER}');"
    echo "  [OK] Account '${USER_ID}' is unlocked. You can log in again."
    ;;
  4)
    run_psql -c "SELECT id, name, db_type, host, port, database_name, username, status FROM database_connections ORDER BY name;"
    ;;
  5)
    [[ -f "$JAR_PATH" ]] || { echo "  ERR: Backend JAR missing at $JAR_PATH"; exit 1; }
    run_psql -c "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
    echo "  Copy the 'id' value (UUID) from the first column above."
    read -r -p "  Paste connection ID: " CONN_ID
    if [[ -z "${GATEWAY_ENCRYPTION_KEY:-}" ]]; then
      read -r -p "  Paste GATEWAY_ENCRYPTION_KEY from your backup .env: " GATEWAY_ENCRYPTION_KEY
      export GATEWAY_ENCRYPTION_KEY
    fi
    ENC="$(run_psql -t -A -c "SELECT encrypted_password FROM database_connections WHERE id = '${CONN_ID}'::uuid;")"
    [[ -n "$ENC" ]] || { echo "  ERR: Connection ID not found."; exit 1; }
    echo "  WARNING: Decrypted password shown below. Clear your terminal after reading!"
    printf '%s\n' "$ENC" | java -jar "$JAR_PATH" --udg-decrypt
    ;;
  6)
    [[ -f "$JAR_PATH" ]] || { echo "  ERR: Backend JAR missing at $JAR_PATH"; exit 1; }
    run_psql -c "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
    echo "  Copy the 'id' value (UUID) from the first column above."
    read -r -p "  Paste connection ID to update: " CONN_ID
    read -r -s -p "  Enter NEW database password (hidden while typing): " NEW_DB_PW; echo
    ENC="$(printf '%s\n' "$NEW_DB_PW" | java -jar "$JAR_PATH" --udg-encrypt)"
    VER="${GATEWAY_ENCRYPTION_KEY_VERSION:-v1}"
    run_psql -c "UPDATE database_connections SET encrypted_password = '${ENC}', encryption_key_version = '${VER}', status = 'DISCONNECTED', last_error_message = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = '${CONN_ID}'::uuid;"
    echo "  [OK] Updated & encrypted! Now click Connect again in the web app."
    ;;
  7)
    read -r -s -p "  Enter NEW password for PostgreSQL role 'udg_app' (hidden while typing): " NEW_PG_PW; echo
    ESC="${NEW_PG_PW//\'/\'\'}"
    sudo -u postgres psql -c "ALTER ROLE udg_app WITH PASSWORD '${ESC}';"
    if [[ -f "$ENV_FILE" ]]; then
      sed -i "s|^DB_PASSWORD=.*|DB_PASSWORD=${NEW_PG_PW}|" "$ENV_FILE"
      chmod 600 "$ENV_FILE"
      echo "  [OK] Updated PostgreSQL role AND ${ENV_FILE}."
    fi
    ;;
  8)
    cat <<'EOF'

=== Official Database Admin Password Recovery Steps ===

1. PostgreSQL (postgres user on Ubuntu):
   sudo -u postgres psql -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"

2. Supabase PostgreSQL:
   Open Supabase Dashboard -> Project Settings -> Database -> Reset database password.

3. MySQL / MariaDB (root password):
   Stop service -> start with --skip-grant-tables --skip-networking ->
   FLUSH PRIVILEGES; ALTER USER 'root'@'localhost' IDENTIFIED BY 'NewPassword!';
   Restart service normally.

4. Oracle Database:
   su - oracle -c "sqlplus / as sysdba"
   ALTER USER <username> IDENTIFIED BY "NewPassword!";

5. Microsoft SQL Server (sa password):
   Stop mssql-server -> sudo /opt/mssql/bin/mssql-conf set-sa-password -> start mssql-server.

NOTE: Gateway web login passwords use one-way BCrypt hashing and cannot be reversed - use Option 2 to reset them.
EOF
    ;;
  0) exit 0 ;;
  *) echo "  Invalid option. Please enter a number from 0 to 8." ;;
esac
