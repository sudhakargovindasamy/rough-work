# Universal Database Gateway - Beginner-Friendly Windows Startup Script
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

function Write-Step($num, $title) {
    Write-Host ""
    Write-Host "--------------------------------------------------------------" -ForegroundColor DarkCyan
    Write-Host " STEP $num : $title" -ForegroundColor Cyan
    Write-Host "--------------------------------------------------------------" -ForegroundColor DarkCyan
}
function Write-Info($msg) { Write-Host "  [INFO] $msg" -ForegroundColor Gray }
function Write-Ok($msg)   { Write-Host "  [OK]   $msg" -ForegroundColor Green }
function Write-Warn($msg) { Write-Host "  [WARN] $msg" -ForegroundColor Yellow }
function Write-Err($msg)  { Write-Host "  [ERR]  $msg" -ForegroundColor Red }

function Read-PlainSecret([string]$Prompt) {
    $sec = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringAuto($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

function Read-ConfirmedPassword([string]$Prompt, [int]$MinLength) {
    while ($true) {
        $p1 = Read-PlainSecret $Prompt
        if ([string]::IsNullOrWhiteSpace($p1) -or $p1.Length -lt $MinLength) {
            Write-Warn "Please enter at least $MinLength characters (nothing was saved, try again)."
            continue
        }
        $p2 = Read-PlainSecret "  Type the same password again to confirm"
        if ($p1 -ne $p2) {
            Write-Warn "Passwords did not match. Please try again."
            continue
        }
        return $p1
    }
}

function New-Base64Key($bytesLen) {
    $buf = New-Object byte[] $bytesLen
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    return [Convert]::ToBase64String($buf)
}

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

function Get-MavenExe {
    if (Get-Command mvn -ErrorAction SilentlyContinue) { return (Get-Command mvn).Source }
    $localMvn = Join-Path $env:USERPROFILE ".m2\apache-maven-3.9.9\bin\mvn.cmd"
    if (Test-Path $localMvn) { return $localMvn }
    return $null
}

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  UNIVERSAL DATABASE GATEWAY - GUIDED SETUP & LAUNCHER" -ForegroundColor Cyan
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  This script will safely check your tools, guide you through"
Write-Host "  first-time setup in plain English, and start both servers."
Write-Host ""

# 1. Locate Java
Write-Step "1" "Checking Java (required to run the backend server)"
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
    Write-Err "Java 21 or newer was NOT found on this computer."
    Write-Info "How to fix: Install JDK 21+ from https://adoptium.net/ then re-run this script."
    exit 1
}
Write-Ok "Found Java at: $JavaExe"

# Locate psql (optional helper for local PostgreSQL setup)
$PsqlExe = (Get-Command psql -ErrorAction SilentlyContinue).Source
if (-not $PsqlExe) {
    $pgBin = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($pgBin) { $PsqlExe = $pgBin.FullName }
}

# 2. First-time setup OR load existing .env
Write-Step "2" "Configuration (.env file)"
if (-not (Test-Path $EnvFile)) {
    Write-Host ""
    Write-Host "  No setup file (.env) was found yet. Let's create one together!" -ForegroundColor Yellow
    Write-Host "  We only ask these questions ONCE. Next time, the app starts right away."
    Write-Host ""
    Write-Host "  QUESTION A: Where should the app store its own users & saved settings?" -ForegroundColor White
    Write-Host "    (Customer business data stays on customer databases - NOT here.)" -ForegroundColor Gray
    Write-Host "    [1] Local PostgreSQL installed on THIS computer (localhost:5432)"
    Write-Host "    [2] Cloud PostgreSQL (example: Supabase, Neon, AWS RDS, Render)"
    Write-Host ""

    $dbChoice = ""
    while ($dbChoice -notin @("1", "2")) {
        $dbChoice = (Read-Host "  Type 1 or 2 and press Enter [default: 1]").Trim()
        if ([string]::IsNullOrWhiteSpace($dbChoice)) { $dbChoice = "1" }
        if ($dbChoice -notin @("1", "2")) { Write-Warn "Please type only 1 or 2." }
    }

    if ($dbChoice -eq "1") {
        $dbUrl = "jdbc:postgresql://localhost:5432/universal_db_gateway"
        $dbUser = "udg_app"
        Write-Host ""
        Write-Host "  QUESTION B: Choose a password for the app's database user 'udg_app'" -ForegroundColor White
        Write-Host "    - This is NOT your Windows login password." -ForegroundColor Gray
        Write-Host "    - Make up a strong new password (example: Gateway@2026!) and remember it." -ForegroundColor Gray
        Write-Host "    - Characters will stay hidden while typing (normal for security)." -ForegroundColor Gray
        $dbPass = Read-ConfirmedPassword "  Enter password for 'udg_app' (min 8 chars)" 8
    } else {
        Write-Host ""
        Write-Host "  CLOUD POSTGRESQL DETAILS (Example for Supabase):" -ForegroundColor White
        Write-Host "    Open Supabase Dashboard -> click 'Connect' at the top -> URI -> Session pooler." -ForegroundColor Gray
        Write-Host "    Host looks like : aws-0-ap-northeast-1.pooler.supabase.com" -ForegroundColor Gray
        Write-Host "    Port is usually : 5432" -ForegroundColor Gray
        Write-Host "    Database name   : postgres" -ForegroundColor Gray
        Write-Host "    Username        : postgres.<your-project-ref>" -ForegroundColor Gray
        Write-Host ""
        $pgHost = ""
        while ([string]::IsNullOrWhiteSpace($pgHost)) {
            $pgHost = (Read-Host "  Paste Hostname (do NOT include postgresql://)").Trim()
        }
        $pgPort = (Read-Host "  Port [press Enter for 5432]").Trim()
        if ([string]::IsNullOrWhiteSpace($pgPort)) { $pgPort = "5432" }
        $pgDb = (Read-Host "  Database name [press Enter for postgres]").Trim()
        if ([string]::IsNullOrWhiteSpace($pgDb)) { $pgDb = "postgres" }
        $dbUser = ""
        while ([string]::IsNullOrWhiteSpace($dbUser)) {
            $dbUser = (Read-Host "  Database username (e.g. postgres.xxxx)").Trim()
        }
        Write-Host "  Now enter your existing cloud database password (hidden while typing):" -ForegroundColor Gray
        $dbPass = Read-PlainSecret "  Database password"
        while ([string]::IsNullOrWhiteSpace($dbPass)) {
            Write-Warn "Password cannot be empty."
            $dbPass = Read-PlainSecret "  Database password"
        }
        $dbUrl = "jdbc:postgresql://${pgHost}:${pgPort}/${pgDb}?sslmode=require"
    }

    Write-Host ""
    Write-Host "  QUESTION C: Create your first WEBSITE login account (Admin)" -ForegroundColor White
    Write-Host "    - You will type this username & password in your browser at http://localhost:5173" -ForegroundColor Gray
    Write-Host "    - Press Enter to accept the [default] shown in brackets." -ForegroundColor Gray
    Write-Host ""
    $adminUser = (Read-Host "  Admin username [default: admin]").Trim()
    if ([string]::IsNullOrWhiteSpace($adminUser)) { $adminUser = "admin" }
    $adminEmail = (Read-Host "  Admin email [default: admin@example.local]").Trim()
    if ([string]::IsNullOrWhiteSpace($adminEmail)) { $adminEmail = "admin@example.local" }
    Write-Host "  Choose a strong password for the website login (minimum 12 characters)." -ForegroundColor Gray
    Write-Host "  Example format: MyAdminPass!2026 (characters stay hidden while typing)" -ForegroundColor Gray
    $adminPass = Read-ConfirmedPassword "  Admin login password (min 12 chars)" 12

    $aesKey = New-Base64Key 32
    $jwtKey = New-Base64Key 48

    @"
SPRING_PROFILES_ACTIVE=$Mode
SERVER_PORT=8080
DB_URL=$dbUrl
DB_USERNAME=$dbUser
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
"@ | Set-Content -Path $EnvFile -Encoding ASCII

    Write-Ok "Saved settings to: $EnvFile"
    Write-Warn "IMPORTANT: Keep a safe backup of .env (it holds the key that unlocks saved DB passwords)."

    if ($dbChoice -eq "1" -and $PsqlExe) {
        Write-Host ""
        Write-Host "  NEXT: Create the 'udg_app' user and 'universal_db_gateway' DB inside local PostgreSQL?" -ForegroundColor White
        Write-Host "    - Choose 'y' if this is your FIRST time running the app on this computer." -ForegroundColor Gray
        Write-Host "    - You will be asked for your EXISTING PostgreSQL master password (for user 'postgres')." -ForegroundColor Gray
        Write-Host "    - Forgot your 'postgres' password? Type 'n', then run: .\scripts\recover.ps1 (option 8)." -ForegroundColor Gray
        $createDb = Read-Host "  Create local database now? (y/n) [default: y]"
        if ([string]::IsNullOrWhiteSpace($createDb) -or $createDb -match "^[Yy]$") {
            Write-Info "When prompted 'Password for user postgres:', enter your PostgreSQL master password."
            $escPass = $dbPass -replace "'", "''"
            & $PsqlExe -U postgres -c "DO `$`$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='udg_app') THEN CREATE ROLE udg_app WITH LOGIN PASSWORD '$escPass'; END IF; END `$`$;"
            & $PsqlExe -U postgres -c "CREATE DATABASE universal_db_gateway OWNER udg_app;" 2>$null
            Write-Ok "Database setup step finished."
        } else {
            Write-Info "Skipped DB creation. You can create it later using deploy\setup-postgres.sql."
        }
    }
} else {
    Write-Ok "Using your existing setup file: $EnvFile"
    Write-Info "(To reconfigure from scratch, rename or delete .env - back it up first!)"
}

Read-EnvFile $EnvFile
$env:SPRING_PROFILES_ACTIVE = $Mode

# 3. Check PostgreSQL reachability (local only)
Write-Step "3" "Checking Database & Build Files"
if (-not $SkipDbCheck -and $env:DB_URL -match "localhost:5432|127\.0\.0\.1:5432") {
    $tcp = Test-NetConnection -ComputerName "localhost" -Port 5432 -WarningAction SilentlyContinue
    if (-not $tcp.TcpTestSucceeded) {
        Write-Warn "Local PostgreSQL is NOT responding on port 5432."
        Write-Info "How to fix: Open Services (services.msc), start 'postgresql-x64-18', then re-run."
    } else {
        Write-Ok "Local PostgreSQL is running on port 5432."
    }
}

# 4. Build backend JAR if missing
if (-not (Test-Path $JarPath)) {
    $MvnExe = Get-MavenExe
    if (-not $MvnExe) {
        Write-Err "Backend JAR file is missing and Maven was not found."
        Write-Info "How to fix: Install Apache Maven 3.9+ and re-run this script."
        exit 1
    }
    Write-Info "Building the backend server (first time takes ~30 seconds)..."
    & $MvnExe -f "$BackendDir\pom.xml" package -DskipTests -B
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Write-Ok "Backend JAR ready."
}

# 5. Install frontend packages if missing
if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Info "Installing frontend packages (first time takes ~30 seconds)..."
    & npm.cmd --prefix $FrontendDir install
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Write-Ok "Frontend packages ready."
}

# 6. Start Backend and Frontend
Write-Step "4" "Starting Backend & Frontend Servers"
$port = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { "8080" }

Write-Info "Opening a new window for the BACKEND server (http://localhost:$port)..."
$backendCmd = "Set-Location '$BackendDir'; " +
    "`$env:SPRING_PROFILES_ACTIVE='$Mode'; " +
    "Get-Content '$EnvFile' | ForEach-Object { `$l=`$_.Trim(); if (`$l -and -not `$l.StartsWith('#') -and `$l.Contains('=')) { `$i=`$l.IndexOf('='); [Environment]::SetEnvironmentVariable(`$l.Substring(0,`$i).Trim(), `$l.Substring(`$i+1).Trim(), 'Process') } }; " +
    "& '$JavaExe' -jar '$JarPath'"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $backendCmd

Start-Sleep -Seconds 3
Write-Info "Opening a new window for the FRONTEND website (http://localhost:5173)..."
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$FrontendDir'; npm.cmd run dev"

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Green
Write-Host "  ALL SET! WAIT ~10 SECONDS, THEN OPEN:" -ForegroundColor Green
Write-Host "    Website      : http://localhost:5173" -ForegroundColor White
Write-Host "    Health Check : http://localhost:$port/actuator/health" -ForegroundColor White
Write-Host "    Login user   : $($env:GATEWAY_BOOTSTRAP_ADMIN_USERNAME)" -ForegroundColor White
Write-Host ""
Write-Host "  Forgot a password or need help?" -ForegroundColor Yellow
Write-Host "    Run: powershell -ExecutionPolicy Bypass -File .\scripts\recover.ps1" -ForegroundColor Gray
Write-Host "==============================================================" -ForegroundColor Green
