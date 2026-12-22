# Universal Database Gateway - Beginner-Friendly Windows Recovery & Reset Tool
# Usage: .\scripts\recover.ps1

$ErrorActionPreference = "Stop"
$RootDir = (Resolve-Path "$PSScriptRoot\..").Path
$EnvFile = Join-Path $RootDir ".env"
$JarPath = Join-Path $RootDir "backend\target\universal-database-gateway-1.0.0.jar"

# Locate Java
$JavaExe = $null
if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) { $JavaExe = "$env:JAVA_HOME\bin\java.exe" }
elseif (Get-Command java -ErrorAction SilentlyContinue) { $JavaExe = (Get-Command java).Source }
else {
    $found = Get-ChildItem "C:\Program Files\Java","C:\Program Files\Eclipse Adoptium" -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName "bin\java.exe" } |
        Where-Object { Test-Path $_ } | Select-Object -First 1
    if ($found) { $JavaExe = $found }
}

# Locate psql
$PsqlExe = (Get-Command psql -ErrorAction SilentlyContinue).Source
if (-not $PsqlExe) {
    $pgBin = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($pgBin) { $PsqlExe = $pgBin.FullName }
}

function Load-Env {
    if (Test-Path $EnvFile) {
        Get-Content $EnvFile | ForEach-Object {
            $l = $_.Trim()
            if ($l -and -not $l.StartsWith("#") -and $l.Contains("=")) {
                $i = $l.IndexOf("=")
                [Environment]::SetEnvironmentVariable($l.Substring(0, $i).Trim(), $l.Substring($i + 1).Trim(), "Process")
            }
        }
    }
}

function Invoke-GatewayPsql([string]$Sql) {
    if (-not $PsqlExe) { throw "psql.exe not found. Install PostgreSQL client tools." }
    $env:PGPASSWORD = $env:DB_PASSWORD
    try {
        $uri = [Uri]($env:DB_URL -replace "^jdbc:", "")
        & $PsqlExe -h $uri.Host -p $uri.Port -U $env:DB_USERNAME -d $uri.AbsolutePath.TrimStart("/") -v ON_ERROR_STOP=1 -c $Sql
    } finally {
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    }
}

function Read-PlainSecret([string]$Prompt) {
    $sec = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringAuto($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

Load-Env

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  UNIVERSAL DATABASE GATEWAY - PASSWORD & INFO RECOVERY TOOL" -ForegroundColor Cyan
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  Pick the situation that matches your problem:"
Write-Host ""
Write-Host "  1) Check my setup details (.env file)"
Write-Host "     -> Use if you forgot which database host/username/email is configured."
Write-Host "  2) Reset my WEBSITE login password (admin or any user)"
Write-Host "     -> Use if you cannot log in at http://localhost:5173."
Write-Host "  3) Unlock a locked website user account"
Write-Host "     -> Use if you entered the wrong password 5 times and got locked out."
Write-Host "  4) List all saved customer database connections (no passwords shown)"
Write-Host "     -> Shows ID, name, database type, host, port, and username."
Write-Host "  5) Recover (show) a saved customer database password"
Write-Host "     -> Decrypts it using GATEWAY_ENCRYPTION_KEY from your .env file."
Write-Host "  6) Save a NEW password for an existing database connection"
Write-Host "     -> Use if you changed the password on Supabase/MySQL/Oracle/etc."
Write-Host "  7) Reset local metadata database password ('udg_app') & update .env"
Write-Host "     -> Use if the backend fails with password authentication failed for udg_app."
Write-Host "  8) Forgot your main DB server password (postgres / root / sa / oracle)?"
Write-Host "     -> Shows step-by-step official instructions to reset it safely."
Write-Host "  0) Exit"
Write-Host ""

$choice = Read-Host "  Enter a number from 0 to 8 and press Enter"

switch ($choice) {
    "1" {
        if (-not (Test-Path $EnvFile)) { Write-Host "  No .env file found at $EnvFile. Run scripts\start.ps1 first." -ForegroundColor Yellow; exit 0 }
        Write-Host ""
        Get-Content $EnvFile | ForEach-Object {
            if ($_ -match "^(DB_PASSWORD|GATEWAY_ENCRYPTION_KEY|JWT_SECRET|GATEWAY_BOOTSTRAP_ADMIN_PASSWORD)=(.*)$") {
                $val = $Matches[2]
                $mask = if ($val.Length -gt 6) { $val.Substring(0,3) + "***" + $val.Substring($val.Length-3) } else { "***" }
                Write-Host "  $($Matches[1])=$mask"
            } else {
                Write-Host "  $_"
            }
        }
        Write-Host ""
        $reveal = Read-Host "  Want to show the FULL unmasked passwords & keys on screen? (type 'yes' to confirm)"
        if ($reveal -eq "yes") {
            Write-Host "  WARNING: Make sure nobody is looking at your screen. Clear terminal afterward!" -ForegroundColor Yellow
            Get-Content $EnvFile
        }
    }
    "2" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or backend JAR not found. Run scripts\start.ps1 first." }
        Write-Host ""
        Write-Host "  Note: Website login passwords are stored as one-way BCrypt hashes." -ForegroundColor Gray
        Write-Host "  We cannot show the old password, so let's set a new one." -ForegroundColor Gray
        $user = Read-Host "  Enter the website username or email (example: admin)"
        $newPw = Read-PlainSecret "  Enter your NEW password (minimum 8 characters, hidden while typing)"
        if ($newPw.Length -lt 8) { throw "Password must be at least 8 characters." }
        $hash = $newPw | & $JavaExe -jar $JarPath --udg-bcrypt-hash
        if ($LASTEXITCODE -ne 0 -or -not $hash) { throw "Failed to generate BCrypt hash." }
        $escUser = $user -replace "'", "''"
        $sql = "UPDATE users SET password_hash = '$hash', failed_login_attempts = 0, locked = FALSE, locked_until = NULL, token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('$escUser') OR LOWER(email) = LOWER('$escUser');"
        Invoke-GatewayPsql $sql
        Write-Host "  [OK] Done! Password reset, account unlocked, and old sessions logged out for '$user'." -ForegroundColor Green
    }
    "3" {
        $user = Read-Host "  Enter the locked website username or email (example: admin)"
        $escUser = $user -replace "'", "''"
        Invoke-GatewayPsql "UPDATE users SET failed_login_attempts = 0, locked = FALSE, locked_until = NULL, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('$escUser') OR LOWER(email) = LOWER('$escUser');"
        Write-Host "  [OK] Account '$user' is unlocked. You can log in again." -ForegroundColor Green
    }
    "4" {
        Invoke-GatewayPsql "SELECT id, name, db_type, host, port, database_name, username, status FROM database_connections ORDER BY name;"
    }
    "5" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or backend JAR not found." }
        Write-Host ""
        Write-Host "  Saved connections:" -ForegroundColor Cyan
        Invoke-GatewayPsql "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
        Write-Host "  Copy the 'id' value (UUID) from the first column above." -ForegroundColor Gray
        $connId = (Read-Host "  Paste connection ID").Trim()
        if ([string]::IsNullOrWhiteSpace($env:GATEWAY_ENCRYPTION_KEY)) {
            $env:GATEWAY_ENCRYPTION_KEY = (Read-Host "  Paste GATEWAY_ENCRYPTION_KEY from your backup .env").Trim()
        }
        $env:PGPASSWORD = $env:DB_PASSWORD
        $uri = [Uri]($env:DB_URL -replace "^jdbc:", "")
        $enc = & $PsqlExe -h $uri.Host -p $uri.Port -U $env:DB_USERNAME -d $uri.AbsolutePath.TrimStart("/") -t -A -c "SELECT encrypted_password FROM database_connections WHERE id = '$connId'::uuid;"
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
        if ([string]::IsNullOrWhiteSpace($enc)) { throw "Connection ID not found." }
        Write-Host "  WARNING: Decrypted password shown below. Clear your terminal after reading!" -ForegroundColor Yellow
        $enc.Trim() | & $JavaExe -jar $JarPath --udg-decrypt
    }
    "6" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or backend JAR not found." }
        Write-Host ""
        Invoke-GatewayPsql "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
        Write-Host "  Copy the 'id' value (UUID) from the first column above." -ForegroundColor Gray
        $connId = (Read-Host "  Paste connection ID to update").Trim()
        $newDbPw = Read-PlainSecret "  Enter the NEW database password (hidden while typing)"
        $enc = $newDbPw | & $JavaExe -jar $JarPath --udg-encrypt
        if ($LASTEXITCODE -ne 0 -or -not $enc) { throw "Encryption failed." }
        $ver = if ($env:GATEWAY_ENCRYPTION_KEY_VERSION) { $env:GATEWAY_ENCRYPTION_KEY_VERSION } else { "v1" }
        Invoke-GatewayPsql "UPDATE database_connections SET encrypted_password = '$enc', encryption_key_version = '$ver', status = 'DISCONNECTED', last_error_message = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = '$connId'::uuid;"
        Write-Host "  [OK] Updated & encrypted! Now click Connect again in the web app." -ForegroundColor Green
    }
    "7" {
        if (-not $PsqlExe) { throw "psql.exe not found." }
        $newPgPw = Read-PlainSecret "  Enter NEW password for metadata DB user 'udg_app' (hidden while typing)"
        $esc = $newPgPw -replace "'", "''"
        Write-Host "  When prompted, enter your PostgreSQL master password (for user 'postgres')." -ForegroundColor Cyan
        & $PsqlExe -U postgres -c "ALTER ROLE udg_app WITH PASSWORD '$esc';"
        if (Test-Path $EnvFile) {
            (Get-Content $EnvFile) -replace "^DB_PASSWORD=.*$", "DB_PASSWORD=$newPgPw" | Set-Content $EnvFile -Encoding ASCII
            Write-Host "  [OK] Updated PostgreSQL role AND .env file." -ForegroundColor Green
        }
    }
    "8" {
        Write-Host @"

=== Official Database Admin Password Recovery Steps ===

1. PostgreSQL (if you forgot the 'postgres' password):
   - Windows: Open Notepad as Administrator and open:
     C:\Program Files\PostgreSQL\18\data\pg_hba.conf
     Temporarily change 'scram-sha-256' to 'trust' on the 127.0.0.1/32 and ::1/128 lines.
     Run in Admin PowerShell: Restart-Service postgresql-x64-18
     Run: psql -U postgres -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"
     IMMEDIATELY change 'trust' back to 'scram-sha-256' and restart PostgreSQL again!
   - Ubuntu:  sudo -u postgres psql -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"

2. Supabase PostgreSQL:
   - Open Supabase Dashboard -> Project Settings -> Database -> Reset database password.

3. MySQL / MariaDB (root password):
   - Stop service, start mysqld/mariadbd with --skip-grant-tables --skip-networking,
     run FLUSH PRIVILEGES; ALTER USER 'root'@'localhost' IDENTIFIED BY 'NewPassword!';
     then stop and restart the service normally.

4. Oracle Database:
   - As OS oracle user: sqlplus / as sysdba
     ALTER USER <username> IDENTIFIED BY "NewPassword!";

5. Microsoft SQL Server (sa password):
   - Use Windows Authentication in SSMS/sqlcmd:
     ALTER LOGIN sa WITH PASSWORD = 'NewStrongPassword!';

NOTE: Bcrypt user passwords in the gateway cannot be reversed - use Option 2 to reset them.
"@
    }
    "0" { exit 0 }
    default { Write-Host "  Invalid option. Please enter a number from 0 to 8." -ForegroundColor Yellow }
}
