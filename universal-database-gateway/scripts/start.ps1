# Universal Database Gateway - Windows Startup Script
# Usage: .\scripts\start.ps1 [-Mode dev|prod] [-SkipDbCheck]

param(
    [ValidateSet("dev", "prod")]
    [string]$Mode = "dev",
    [switch]$SkipDbCheck
)

$ErrorActionPreference = "Stop"
$RootDir = (Resolve-Path "$PSScriptRoot\..").Path
$BackendDir = Join-Path $RootDir "backend"
$FrontendDir = Join-Path $RootDir "frontend"
$EnvFile = Join-Path $RootDir ".env"
$JarPath = Join-Path $BackendDir "target\universal-database-gateway-1.0.0.jar"

function Write-Info($msg) { Write-Host "[INFO] $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "[OK]   $msg" -ForegroundColor Green }
function Write-Warn($msg) { Write-Host "[WARN] $msg" -ForegroundColor Yellow }
function Write-Err($msg)  { Write-Host "[ERR]  $msg" -ForegroundColor Red }

# 1. Locate Java
$JavaExe = $null
if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
    $JavaExe = "$env:JAVA_HOME\bin\java.exe"
} elseif (Get-Command java -ErrorAction SilentlyContinue) {
    $JavaExe = (Get-Command java).Source
} else {
    $found = Get-ChildItem "C:\Program Files\Java","C:\Program Files\Eclipse Adoptium" -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "bin\java.exe" } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1
    if ($found) {
        $JavaExe = $found
        $env:JAVA_HOME = Split-Path (Split-Path $found -Parent) -Parent
    }
}
if (-not $JavaExe) {
    Write-Err "Java 21+ not found. Install JDK 21+ and set JAVA_HOME."
    exit 1
}
Write-Ok "Java: $JavaExe"

# 2. Locate Maven (only needed if JAR does not exist)
function Get-MavenExe {
    if (Get-Command mvn -ErrorAction SilentlyContinue) { return (Get-Command mvn).Source }
    $localMvn = Join-Path $env:USERPROFILE ".m2\apache-maven-3.9.9\bin\mvn.cmd"
    if (Test-Path $localMvn) { return $localMvn }
    return $null
}

# 3. Locate psql
$PsqlExe = (Get-Command psql -ErrorAction SilentlyContinue).Source
if (-not $PsqlExe) {
    $pgBin = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($pgBin) { $PsqlExe = $pgBin.FullName }
}

# 4. Load or create .env (NEVER overwrites existing encryption keys)
function Read-EnvFile($path) {
    Get-Content $path | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $idx = $line.IndexOf("=")
            $k = $line.Substring(0, $idx).Trim()
            $v = $line.Substring($idx + 1).Trim()
            [Environment]::SetEnvironmentVariable($k, $v, "Process")
        }
    }
}

function New-Base64Key($bytesLen) {
    $buf = New-Object byte[] $bytesLen
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    return [Convert]::ToBase64String($buf)
}

if (-not (Test-Path $EnvFile)) {
    Write-Info "No .env file found. Running first-time setup..."
    $dbPassSecure = Read-Host "Enter password for PostgreSQL user 'udg_app'" -AsSecureString
    $dbPass = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($dbPassSecure))
    if ([string]::IsNullOrWhiteSpace($dbPass)) {
        Write-Err "Database password cannot be empty."
        exit 1
    }

    $adminUser = Read-Host "Bootstrap admin username [admin]"
    if ([string]::IsNullOrWhiteSpace($adminUser)) { $adminUser = "admin" }
    $adminEmail = Read-Host "Bootstrap admin email [admin@example.local]"
    if ([string]::IsNullOrWhiteSpace($adminEmail)) { $adminEmail = "admin@example.local" }
    $adminPassSecure = Read-Host "Bootstrap admin password (min 12 chars)" -AsSecureString
    $adminPass = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($adminPassSecure))

    $aesKey = New-Base64Key 32
    $jwtKey = New-Base64Key 48

    @"
SPRING_PROFILES_ACTIVE=$Mode
SERVER_PORT=8080
DB_URL=jdbc:postgresql://localhost:5432/universal_db_gateway
DB_USERNAME=udg_app
DB_PASSWORD=$dbPass
GATEWAY_ENCRYPTION_KEY=$aesKey
GATEWAY_ENCRYPTION_KEY_VERSION=v1
JWT_SECRET=$jwtKey
CORS_ALLOWED_ORIGINS=http://localhost:5173,http://localhost:3000
GATEWAY_BOOTSTRAP_ENABLED=true
GATEWAY_BOOTSTRAP_TENANT=Default Organization
GATEWAY_BOOTSTRAP_TENANT_SLUG=default
GATEWAY_BOOTSTRAP_ADMIN_USERNAME=$adminUser
GATEWAY_BOOTSTRAP_ADMIN_EMAIL=$adminEmail
GATEWAY_BOOTSTRAP_ADMIN_PASSWORD=$adminPass
"@ | Set-Content -Path $EnvFile -Encoding UTF8

    Write-Ok "Created $EnvFile (keep this file safe - never commit to Git!)"
    if ($PsqlExe) {
        $createDb = Read-Host "Create PostgreSQL role 'udg_app' & database 'universal_db_gateway' now? (y/N)"
        if ($createDb -match "^[Yy]$") {
            Write-Info "You will be prompted for the PostgreSQL 'postgres' superuser password."
            & $PsqlExe -U postgres -c "DO `$`$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='udg_app') THEN CREATE ROLE udg_app WITH LOGIN PASSWORD '$($dbPass -replace "'","''")'; END IF; END `$`$;"
            & $PsqlExe -U postgres -c "CREATE DATABASE universal_db_gateway OWNER udg_app;" 2>$null
            Write-Ok "Database setup attempted."
        }
    }
} else {
    Write-Ok "Loaded existing .env file."
}

Read-EnvFile $EnvFile
$env:SPRING_PROFILES_ACTIVE = $Mode

# 5. Quick PostgreSQL reachability check
if (-not $SkipDbCheck) {
    $tcp = Test-NetConnection -ComputerName "localhost" -Port 5432 -WarningAction SilentlyContinue
    if (-not $tcp.TcpTestSucceeded) {
        Write-Warn "PostgreSQL does not appear reachable on localhost:5432. Start postgresql service first or pass -SkipDbCheck."
    } else {
        Write-Ok "PostgreSQL reachable on localhost:5432"
    }
}

# 6. Build backend JAR if missing
if (-not (Test-Path $JarPath)) {
    $MvnExe = Get-MavenExe
    if (-not $MvnExe) {
        Write-Err "Backend JAR missing and Maven not found. Install Maven 3.9+ and run: mvn -f backend\pom.xml package -DskipTests"
        exit 1
    }
    Write-Info "Building backend JAR..."
    & $MvnExe -f "$BackendDir\pom.xml" package -DskipTests -B
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

# 7. Ensure frontend dependencies exist
if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Info "Installing frontend dependencies..."
    & npm.cmd --prefix $FrontendDir install
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

# 8. Launch Backend & Frontend in separate PowerShell windows
Write-Info "Starting Spring Boot backend on http://localhost:$($env:SERVER_PORT) ..."
$backendCmd = "Set-Location '$BackendDir'; " +
    "`$env:SPRING_PROFILES_ACTIVE='$Mode'; " +
    "Get-Content '$EnvFile' | ForEach-Object { `$l=`$_.Trim(); if (`$l -and -not `$l.StartsWith('#') -and `$l.Contains('=')) { `$i=`$l.IndexOf('='); [Environment]::SetEnvironmentVariable(`$l.Substring(0,`$i).Trim(), `$l.Substring(`$i+1).Trim(), 'Process') } }; " +
    "& '$JavaExe' -jar '$JarPath'"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $backendCmd

Start-Sleep -Seconds 3
Write-Info "Starting React frontend on http://localhost:5173 ..."
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$FrontendDir'; npm.cmd run dev"

Write-Ok "Started! Open http://localhost:5173 (health: http://localhost:8080/actuator/health)"
Write-Info "Forgot a password or need config help? Run: .\scripts\recover.ps1"
