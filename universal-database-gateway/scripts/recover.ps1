# Universal Database Gateway - Windows Recovery & Password Reset Tool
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
    return [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
}

Load-Env

Write-Host ""
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host " Universal Database Gateway - Recovery & Reset Tool"   -ForegroundColor Cyan
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "1) Show local .env configuration summary (masked)"
Write-Host "2) Reset Gateway web login user password (BCrypt)"
Write-Host "3) Unlock a locked Gateway user account"
Write-Host "4) List saved customer database connections (no passwords)"
Write-Host "5) Recover (decrypt) a saved DB connection password (requires GATEWAY_ENCRYPTION_KEY)"
Write-Host "6) Update/reset a saved DB connection password (re-encrypt)"
Write-Host "7) Reset gateway PostgreSQL metadata user password (udg_app) & update .env"
Write-Host "8) Show official recovery steps for PostgreSQL / MySQL / Oracle / SQL Server / MariaDB"
Write-Host "0) Exit"
Write-Host ""

$choice = Read-Host "Select option [0-8]"

switch ($choice) {
    "1" {
        if (-not (Test-Path $EnvFile)) { Write-Host ".env not found at $EnvFile" -ForegroundColor Yellow; exit 0 }
        Get-Content $EnvFile | ForEach-Object {
            if ($_ -match "^(DB_PASSWORD|GATEWAY_ENCRYPTION_KEY|JWT_SECRET|GATEWAY_BOOTSTRAP_ADMIN_PASSWORD)=(.*)$") {
                $val = $Matches[2]
                $mask = if ($val.Length -gt 6) { $val.Substring(0,3) + "***" + $val.Substring($val.Length-3) } else { "***" }
                Write-Host "$($Matches[1])=$mask"
            } else {
                Write-Host $_
            }
        }
        $reveal = Read-Host "`nReveal full DB_PASSWORD & keys on screen? (yes/NO)"
        if ($reveal -eq "yes") {
            Write-Host "`nWARNING: Clear your terminal after reading!" -ForegroundColor Yellow
            Get-Content $EnvFile
        }
    }
    "2" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or packaged JAR not found. Run scripts\start.ps1 first." }
        $user = Read-Host "Enter Gateway username or email to reset"
        $newPw = Read-PlainSecret "Enter NEW password (min 8 chars)"
        if ($newPw.Length -lt 8) { throw "Password must be at least 8 characters." }
        $hash = $newPw | & $JavaExe -jar $JarPath --udg-bcrypt-hash
        if ($LASTEXITCODE -ne 0 -or -not $hash) { throw "Failed to generate BCrypt hash." }
        $escUser = $user -replace "'", "''"
        $sql = "UPDATE users SET password_hash = '$hash', failed_login_attempts = 0, locked = FALSE, locked_until = NULL, token_version = token_version + 1, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('$escUser') OR LOWER(email) = LOWER('$escUser');"
        Invoke-GatewayPsql $sql
        Write-Host "[OK] Password reset, account unlocked, and old sessions invalidated for '$user'." -ForegroundColor Green
    }
    "3" {
        $user = Read-Host "Enter Gateway username or email to unlock"
        $escUser = $user -replace "'", "''"
        Invoke-GatewayPsql "UPDATE users SET failed_login_attempts = 0, locked = FALSE, locked_until = NULL, updated_at = CURRENT_TIMESTAMP WHERE LOWER(username) = LOWER('$escUser') OR LOWER(email) = LOWER('$escUser');"
        Write-Host "[OK] Account unlocked." -ForegroundColor Green
    }
    "4" {
        Invoke-GatewayPsql "SELECT id, name, db_type, host, port, database_name, username, status FROM database_connections ORDER BY name;"
    }
    "5" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or packaged JAR not found." }
        Write-Host "Listing saved connections first:" -ForegroundColor Cyan
        Invoke-GatewayPsql "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
        $connId = Read-Host "Enter connection ID (UUID) to decrypt"
        if ([string]::IsNullOrWhiteSpace($env:GATEWAY_ENCRYPTION_KEY)) {
            $env:GATEWAY_ENCRYPTION_KEY = Read-Host "Enter GATEWAY_ENCRYPTION_KEY (Base64)"
        }
        $env:PGPASSWORD = $env:DB_PASSWORD
        $uri = [Uri]($env:DB_URL -replace "^jdbc:", "")
        $enc = & $PsqlExe -h $uri.Host -p $uri.Port -U $env:DB_USERNAME -d $uri.AbsolutePath.TrimStart("/") -t -A -c "SELECT encrypted_password FROM database_connections WHERE id = '$connId'::uuid;"
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
        if ([string]::IsNullOrWhiteSpace($enc)) { throw "Connection ID not found." }
        Write-Host "WARNING: Password will display below. Clear terminal after viewing!" -ForegroundColor Yellow
        $enc.Trim() | & $JavaExe -jar $JarPath --udg-decrypt
    }
    "6" {
        if (-not $JavaExe -or -not (Test-Path $JarPath)) { throw "Java or packaged JAR not found." }
        Invoke-GatewayPsql "SELECT id, name, db_type, host, username FROM database_connections ORDER BY name;"
        $connId = Read-Host "Enter connection ID (UUID) to update"
        $newDbPw = Read-PlainSecret "Enter NEW database password"
        $enc = $newDbPw | & $JavaExe -jar $JarPath --udg-encrypt
        if ($LASTEXITCODE -ne 0 -or -not $enc) { throw "Encryption failed." }
        $ver = if ($env:GATEWAY_ENCRYPTION_KEY_VERSION) { $env:GATEWAY_ENCRYPTION_KEY_VERSION } else { "v1" }
        Invoke-GatewayPsql "UPDATE database_connections SET encrypted_password = '$enc', encryption_key_version = '$ver', status = 'DISCONNECTED', last_error_message = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = '$connId'::uuid;"
        Write-Host "[OK] Saved connection password updated and re-encrypted." -ForegroundColor Green
    }
    "7" {
        if (-not $PsqlExe) { throw "psql.exe not found." }
        $newPgPw = Read-PlainSecret "Enter NEW password for metadata DB user 'udg_app'"
        $esc = $newPgPw -replace "'", "''"
        Write-Host "You will be prompted for the PostgreSQL 'postgres' superuser password." -ForegroundColor Cyan
        & $PsqlExe -U postgres -c "ALTER ROLE udg_app WITH PASSWORD '$esc';"
        if (Test-Path $EnvFile) {
            (Get-Content $EnvFile) -replace "^DB_PASSWORD=.*$", "DB_PASSWORD=$newPgPw" | Set-Content $EnvFile -Encoding UTF8
            Write-Host "[OK] Updated PostgreSQL role AND $EnvFile." -ForegroundColor Green
        }
    }
    "8" {
        Write-Host @"
=== Official Database Admin Password Recovery Steps ===

1. PostgreSQL (if you forgot the 'postgres' password):
   - Windows: Edit C:\Program Files\PostgreSQL\18\data\pg_hba.conf temporarily,
     change scram-sha-256 to trust on 127.0.0.1/32, restart service postgresql-x64-18,
     run: psql -U postgres -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"
     THEN IMMEDIATELY restore scram-sha-256 and restart PostgreSQL!
   - Ubuntu:  sudo -u postgres psql -c "ALTER USER postgres WITH PASSWORD 'NewStrongPassword!';"

2. MySQL / MariaDB (root password):
   - Stop service, start mysqld/mariadbd with --skip-grant-tables --skip-networking,
     run FLUSH PRIVILEGES; ALTER USER 'root'@'localhost' IDENTIFIED BY 'NewPassword!';
     then stop and restart the service normally.

3. Oracle Database:
   - As OS oracle user: sqlplus / as sysdba
     ALTER USER <username> IDENTIFIED BY "NewPassword!";

4. Microsoft SQL Server (sa password):
   - Use Windows Authentication in SSMS/sqlcmd:
     ALTER LOGIN sa WITH PASSWORD = 'NewStrongPassword!';

NOTE: Bcrypt user passwords in the gateway cannot be reversed - use Option 2 to reset them.
"@
    }
    "0" { exit 0 }
    default { Write-Host "Invalid option." -ForegroundColor Yellow }
}
