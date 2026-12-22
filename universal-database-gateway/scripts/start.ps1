# Universal Database Gateway - Zero-Stress Automated Windows Launcher
# Automatically detects and installs missing tools:
#   - Java 21+ (Eclipse Temurin via winget)
#   - Node.js LTS (via winget)
#   - Apache Maven (downloaded locally if JAR needs building)
#   - Local PostgreSQL (via winget + service start + DB/user setup)
#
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

function Refresh-ProcessPath {
    $machinePath = [Environment]::GetEnvironmentVariable("Path", "Machine")
    $userPath = [Environment]::GetEnvironmentVariable("Path", "User")
    $env:Path = "$machinePath;$userPath"
}

function Has-Winget {
    return [bool](Get-Command winget -ErrorAction SilentlyContinue)
}

function Install-WithWinget([string]$PackageId, [string]$FriendlyName) {
    if (-not (Has-Winget)) {
        Write-Err "Windows Package Manager (winget) is not available on this PC."
        Write-Info "Please install $FriendlyName manually, then re-run this script."
        return $false
    }
    Write-Info "Installing $FriendlyName automatically using winget (this may take 1-3 minutes)..."
    Write-Info "If Windows shows a Yes/No permission popup (UAC), click YES."
    & winget install --id $PackageId -e --source winget --accept-source-agreements --accept-package-agreements
    if ($LASTEXITCODE -ne 0) {
        Write-Warn "winget returned exit code $LASTEXITCODE for $FriendlyName."
    }
    Refresh-ProcessPath
    return $true
}

function Find-JavaExe {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
        return "$env:JAVA_HOME\bin\java.exe"
    }
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $searchRoots = @(
        "C:\Program Files\Java",
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Microsoft",
        "C:\Program Files\Zulu",
        "C:\Program Files\Amazon Corretto",
        (Join-Path $env:USERPROFILE ".jdks")
    )
    foreach ($root in $searchRoots) {
        if (Test-Path $root) {
            $found = Get-ChildItem $root -Directory -ErrorAction SilentlyContinue |
                Sort-Object Name -Descending |
                ForEach-Object { Join-Path $_.FullName "bin\java.exe" } |
                Where-Object { Test-Path $_ } |
                Select-Object -First 1
            if ($found) { return $found }
        }
    }
    return $null
}

function Get-JavaMajorVersion([string]$JavaExePath) {
    try {
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $out = (& $JavaExePath -version 2>&1 | Out-String)
        $ErrorActionPreference = $prevPref
        if ($out -match 'version "(\d+)') {
            return [int]$Matches[1]
        }
    } catch {}
    return 0
}

function Find-PsqlExe {
    $cmd = Get-Command psql -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $pgBin = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($pgBin) { return $pgBin.FullName }
    return $null
}

function Find-PostgresService {
    return Get-Service -Name "postgresql*" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
}

function Ensure-PostgresServiceRunning {
    $svc = Find-PostgresService
    if (-not $svc) { return $false }
    if ($svc.Status -ne "Running") {
        Write-Info "PostgreSQL service '$($svc.Name)' is stopped. Starting it now..."
        try {
            Start-Service -Name $svc.Name -ErrorAction Stop
            Start-Sleep -Seconds 2
            Write-Ok "Started PostgreSQL service '$($svc.Name)'."
        } catch {
            Write-Warn "Could not start '$($svc.Name)' automatically (needs Administrator rights)."
            Write-Info "Trying elevated start prompt (click YES if Windows asks)..."
            try {
                Start-Process powershell -Verb RunAs -Wait -ArgumentList "-NoProfile -Command Start-Service '$($svc.Name)'"
                Start-Sleep -Seconds 2
            } catch {
                Write-Err "Failed to start PostgreSQL service. Open Services (services.msc) and start '$($svc.Name)'."
                return $false
            }
        }
    } else {
        Write-Ok "PostgreSQL service '$($svc.Name)' is running."
    }
    return $true
}

function Ensure-MavenExe {
    $cmd = Get-Command mvn -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $localMvn = Join-Path $env:USERPROFILE ".m2\apache-maven-3.9.9\bin\mvn.cmd"
    if (Test-Path $localMvn) { return $localMvn }

    Write-Info "Apache Maven not found. Downloading portable Maven 3.9.9 automatically..."
    $m2Dir = Join-Path $env:USERPROFILE ".m2"
    if (-not (Test-Path $m2Dir)) { New-Item -ItemType Directory -Force -Path $m2Dir | Out-Null }
    $zip = Join-Path $env:TEMP "apache-maven-3.9.9-bin.zip"
    try {
        Invoke-WebRequest -Uri "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.zip" -OutFile $zip -UseBasicParsing
        Expand-Archive -Path $zip -DestinationPath $m2Dir -Force
        Remove-Item $zip -Force -ErrorAction SilentlyContinue
        if (Test-Path $localMvn) {
            Write-Ok "Maven 3.9.9 ready at $localMvn"
            return $localMvn
        }
    } catch {
        Write-Err "Could not download Maven automatically: $($_.Exception.Message)"
    }
    return $null
}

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

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  UNIVERSAL DATABASE GATEWAY - AUTO SETUP & LAUNCHER" -ForegroundColor Cyan
Write-Host "==============================================================" -ForegroundColor Cyan
Write-Host "  Relax! This script finds missing software (Java, Node.js,"
Write-Host "  Maven, PostgreSQL), installs it for you, guides setup in"
Write-Host "  plain English, and starts the app automatically."

# 1. Auto-find or auto-install Java 21+
Write-Step "1" "Checking Java 21+ (required for backend)"
$JavaExe = Find-JavaExe
$JavaVer = if ($JavaExe) { Get-JavaMajorVersion $JavaExe } else { 0 }

if (-not $JavaExe -or $JavaVer -lt 21) {
    if ($JavaExe) {
        Write-Warn "Found older Java $JavaVer at $JavaExe (need Java 21+)."
    } else {
        Write-Warn "Java was NOT found on this PC. Installing Java 21 automatically..."
    }
    $okInstall = Install-WithWinget "EclipseAdoptium.Temurin.21.JDK" "Java 21 (Eclipse Temurin)"
    if ($okInstall) {
        $JavaExe = Find-JavaExe
        $JavaVer = if ($JavaExe) { Get-JavaMajorVersion $JavaExe } else { 0 }
    }
    if (-not $JavaExe -or $JavaVer -lt 21) {
        Write-Err "Java 21+ could not be installed automatically."
        Write-Info "Download JDK 21 from: https://adoptium.net/temurin/releases/?version=21"
        exit 1
    }
}
$env:JAVA_HOME = Split-Path (Split-Path $JavaExe -Parent) -Parent
Write-Ok "Using Java $JavaVer at: $JavaExe"

# 2. Auto-find or auto-install Node.js / npm
Write-Step "2" "Checking Node.js & npm (required for frontend website)"
$NpmExe = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
if (-not $NpmExe) {
    Write-Warn "Node.js / npm was NOT found. Installing Node.js LTS automatically..."
    Install-WithWinget "OpenJS.NodeJS.LTS" "Node.js LTS" | Out-Null
    $NpmExe = (Get-Command npm.cmd -ErrorAction SilentlyContinue).Source
    if (-not $NpmExe -and (Test-Path "C:\Program Files\nodejs\npm.cmd")) {
        $NpmExe = "C:\Program Files\nodejs\npm.cmd"
        $env:Path = "C:\Program Files\nodejs;$env:Path"
    }
    if (-not $NpmExe) {
        Write-Err "Node.js could not be installed automatically."
        Write-Info "Download Node.js LTS from: https://nodejs.org/"
        exit 1
    }
}
Write-Ok "Using npm at: $NpmExe"

# 3. Guided .env setup OR load existing .env
Write-Step "3" "Database & Login Setup (.env file)"
$PsqlExe = Find-PsqlExe

if (-not (Test-Path $EnvFile)) {
    Write-Host ""
    Write-Host "  First-time setup! We only ask these questions ONCE." -ForegroundColor Yellow
    Write-Host "  Next time you run this script, it starts automatically."
    Write-Host ""
    Write-Host "  QUESTION A: Where should the app store its users & saved connections?" -ForegroundColor White
    Write-Host "    (Customer data always stays on customer databases - NOT here.)" -ForegroundColor Gray
    Write-Host "    [1] Local PostgreSQL on THIS PC (script installs it if missing!)"
    Write-Host "    [2] Cloud PostgreSQL (Supabase, Neon, AWS RDS, Render)"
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

        # Auto-install PostgreSQL if missing on this PC
        if (-not (Find-PostgresService) -and -not $PsqlExe) {
            Write-Host ""
            Write-Warn "PostgreSQL is NOT installed on this PC yet."
            $installPg = Read-Host "  Install PostgreSQL 17 automatically now? (y/n) [default: y]"
            if ([string]::IsNullOrWhiteSpace($installPg) -or $installPg -match "^[Yy]$") {
                Install-WithWinget "PostgreSQL.PostgreSQL.17" "PostgreSQL 17" | Out-Null
                $PsqlExe = Find-PsqlExe
            } else {
                Write-Err "Local PostgreSQL is required for option 1. Re-run and choose option 2 for Cloud DB (Supabase)."
                exit 1
            }
        }
        Ensure-PostgresServiceRunning | Out-Null
        $PsqlExe = Find-PsqlExe

        Write-Host ""
        Write-Host "  QUESTION B: Choose a password for the app's database user 'udg_app'" -ForegroundColor White
        Write-Host "    - This is NOT your Windows password. Make up a new one (example: Gateway@2026!)." -ForegroundColor Gray
        Write-Host "    - Characters stay hidden while typing (normal for security)." -ForegroundColor Gray
        $dbPass = Read-ConfirmedPassword "  Enter password for 'udg_app' (min 8 chars)" 8
    } else {
        Write-Host ""
        Write-Host "  CLOUD POSTGRESQL DETAILS (Example for Supabase):" -ForegroundColor White
        Write-Host "    Supabase Dashboard -> click 'Connect' at the top -> URI -> Session pooler." -ForegroundColor Gray
        Write-Host "    Host looks like : aws-0-ap-northeast-1.pooler.supabase.com" -ForegroundColor Gray
        Write-Host "    Port            : 5432" -ForegroundColor Gray
        Write-Host "    Database name   : postgres" -ForegroundColor Gray
        Write-Host "    Username        : postgres.<your-project-ref>" -ForegroundColor Gray
        Write-Host ""
        $pgHost = ""
        while ([string]::IsNullOrWhiteSpace($pgHost)) {
            $pgHost = (Read-Host "  Paste Hostname (do NOT include postgresql://)").Trim()
        }
        $pgPort = (Read-Host "  Port [default: 5432]").Trim()
        if ([string]::IsNullOrWhiteSpace($pgPort)) { $pgPort = "5432" }
        $pgDb = (Read-Host "  Database name [default: postgres]").Trim()
        if ([string]::IsNullOrWhiteSpace($pgDb)) { $pgDb = "postgres" }
        $dbUser = ""
        while ([string]::IsNullOrWhiteSpace($dbUser)) {
            $dbUser = (Read-Host "  Database username (e.g. postgres.xxxx)").Trim()
        }
        Write-Host "  Enter your existing cloud database password (hidden while typing):" -ForegroundColor Gray
        $dbPass = Read-PlainSecret "  Database password"
        while ([string]::IsNullOrWhiteSpace($dbPass)) {
            Write-Warn "Password cannot be empty."
            $dbPass = Read-PlainSecret "  Database password"
        }
        $dbUrl = "jdbc:postgresql://${pgHost}:${pgPort}/${pgDb}?sslmode=require"
    }

    Write-Host ""
    Write-Host "  QUESTION C: Create your first WEBSITE login account (Admin)" -ForegroundColor White
    Write-Host "    - Use these details to sign in at http://localhost:5173" -ForegroundColor Gray
    Write-Host "    - Press Enter to accept the [default] in brackets." -ForegroundColor Gray
    $adminUser = (Read-Host "  Admin username [default: admin]").Trim()
    if ([string]::IsNullOrWhiteSpace($adminUser)) { $adminUser = "admin" }
    $adminEmail = (Read-Host "  Admin email [default: admin@example.local]").Trim()
    if ([string]::IsNullOrWhiteSpace($adminEmail)) { $adminEmail = "admin@example.local" }
    Write-Host "  Choose a website login password (min 12 chars, example: MyAdminPass!2026)" -ForegroundColor Gray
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
    Write-Warn "Keep a safe backup of .env (it holds the key that unlocks saved DB passwords)."

    if ($dbChoice -eq "1" -and $PsqlExe) {
        Write-Host ""
        Write-Host "  AUTO-SETUP: Creating 'udg_app' user & 'universal_db_gateway' database..." -ForegroundColor White
        Write-Info "Enter your existing PostgreSQL 'postgres' master password below (hidden)."
        Write-Info "(Forgot it? Press Ctrl+C and run: .\scripts\recover.ps1 -> option 8)"
        $escPass = $dbPass -replace "'", "''"
        $dbCreated = $false
        for ($attempt = 1; $attempt -le 2; $attempt++) {
            $pgMaster = Read-PlainSecret "  Password for PostgreSQL user 'postgres'"
            $env:PGPASSWORD = $pgMaster
            try {
                & $PsqlExe -U postgres -h localhost -p 5432 -v ON_ERROR_STOP=1 -c "DO `$`$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='udg_app') THEN CREATE ROLE udg_app WITH LOGIN PASSWORD '$escPass'; END IF; END `$`$;" 2>$null
                if ($LASTEXITCODE -eq 0) {
                    & $PsqlExe -U postgres -h localhost -p 5432 -c "CREATE DATABASE universal_db_gateway OWNER udg_app;" 2>$null
                    $dbCreated = $true
                    Write-Ok "Local PostgreSQL user 'udg_app' and database 'universal_db_gateway' are ready!"
                    break
                }
            } finally {
                Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
            }
            Write-Warn "Could not authenticate as 'postgres' (attempt $attempt of 2)."
        }
        if (-not $dbCreated) {
            Write-Warn "Database auto-creation was skipped. Once you have the 'postgres' password, run deploy\setup-postgres.sql or option 8 in .\scripts\recover.ps1."
        }
    }
} else {
    Write-Ok "Using existing setup file: $EnvFile"
    Write-Info "(To start completely fresh, delete .env and drop universal_db_gateway DB.)"
}

Read-EnvFile $EnvFile
$env:SPRING_PROFILES_ACTIVE = $Mode

# Ensure local PostgreSQL is running on repeat launches too
if (-not $SkipDbCheck -and $env:DB_URL -match "localhost:5432|127\.0\.0\.1:5432") {
    Ensure-PostgresServiceRunning | Out-Null
}

# 4. Build backend JAR if missing (auto-downloads Maven if needed!)
Write-Step "4" "Preparing & Starting Servers"
if (-not (Test-Path $JarPath)) {
    $MvnExe = Ensure-MavenExe
    if (-not $MvnExe) {
        Write-Err "Could not prepare Maven automatically."
        exit 1
    }
    Write-Info "Building backend server (first time takes ~1 minute)..."
    & $MvnExe -f "$BackendDir\pom.xml" package -DskipTests -B
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Write-Ok "Backend JAR ready."
}

# Install frontend deps if missing
if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Info "Installing frontend packages (first time takes ~30 seconds)..."
    & $NpmExe --prefix $FrontendDir install
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Write-Ok "Frontend packages ready."
}

# Launch Backend & Frontend
$port = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { "8080" }
Write-Info "Opening BACKEND window (http://localhost:$port)..."
$backendCmd = "Set-Location '$BackendDir'; " +
    "`$env:SPRING_PROFILES_ACTIVE='$Mode'; " +
    "Get-Content '$EnvFile' | ForEach-Object { `$l=`$_.Trim(); if (`$l -and -not `$l.StartsWith('#') -and `$l.Contains('=')) { `$i=`$l.IndexOf('='); [Environment]::SetEnvironmentVariable(`$l.Substring(0,`$i).Trim(), `$l.Substring(`$i+1).Trim(), 'Process') } }; " +
    "& '$JavaExe' -jar '$JarPath'"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $backendCmd

Start-Sleep -Seconds 3
Write-Info "Opening FRONTEND window (http://localhost:5173)..."
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$FrontendDir'; & '$NpmExe' run dev"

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
