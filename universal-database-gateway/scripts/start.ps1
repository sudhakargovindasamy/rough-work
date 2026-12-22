# Universal Database Gateway - Zero-Stress Automated Windows Launcher
# Modeled after resilient network-download + offline-cache deployment patterns:
#   STEP 1: Ask your setup & login choices (only once - saved in .env)
#   STEP 2: Detect & auto-download/install missing tools from network (or scripts\.cache):
#           - Java 21+ (winget -> direct Oracle JDK 23.0.2 zip fallback)
#           - Node.js 20 LTS (winget -> direct Node.js zip fallback)
#           - Local PostgreSQL (only if Local DB chosen: offline .exe unattended -> winget)
#   STEP 3: Create local DB/user (if Local DB chosen) & ensure service is running
#   STEP 4: Build backend JAR (auto-downloads Maven if missing) & start both servers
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
$CacheDir = Join-Path $PSScriptRoot ".cache"
$JarPath = Join-Path $BackendDir "target\universal-database-gateway-1.0.0.jar"

$JDK_MIN_MAJOR = 21
$JDK_VERSION = "23.0.2"
$JDK_ZIP = "jdk-${JDK_VERSION}_windows-x64_bin.zip"
$JDK_URL = "https://download.oracle.com/java/23/archive/$JDK_ZIP"

$NODE_VERSION = "20.18.1"
$NODE_ZIP = "node-v${NODE_VERSION}-win-x64.zip"
$NODE_URL = "https://nodejs.org/dist/v${NODE_VERSION}/$NODE_ZIP"

$MVN_VERSION = "3.9.9"
$MVN_ZIP = "apache-maven-${MVN_VERSION}-bin.zip"
$MVN_URL = "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${MVN_VERSION}/$MVN_ZIP"

if (-not (Test-Path $CacheDir)) { New-Item -ItemType Directory -Force -Path $CacheDir | Out-Null }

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

function Download-File {
    param([string]$Url, [string]$Dest)
    $part = "$Dest.part"
    $maxRetries = 5
    for ($i = 1; $i -le $maxRetries; $i++) {
        try {
            Write-Info "Downloading ($i/$maxRetries): $Url"
            Invoke-WebRequest -Uri $Url -OutFile $part -TimeoutSec 180 -UseBasicParsing
            Move-Item -LiteralPath $part -Destination $Dest -Force
            return $true
        } catch {
            if (Test-Path -LiteralPath $part) { Remove-Item -LiteralPath $part -Force -ErrorAction SilentlyContinue }
            Write-Warn "Download attempt $i failed: $($_.Exception.Message)"
            if ($i -eq $maxRetries) { return $false }
            Start-Sleep -Seconds 5
        }
    }
    return $false
}

function Has-Winget {
    return [bool](Get-Command winget -ErrorAction SilentlyContinue)
}

function Install-WithWinget([string]$PackageId, [string]$FriendlyName) {
    if (-not (Has-Winget)) { return $false }
    Write-Info "Trying winget install for $FriendlyName..."
    & winget install --id $PackageId -e --source winget --accept-source-agreements --accept-package-agreements
    $ok = ($LASTEXITCODE -eq 0)
    Refresh-ProcessPath
    return $ok
}

function Get-JavaMajorVersion([string]$JavaExePath) {
    try {
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $out = (& $JavaExePath -version 2>&1 | Out-String)
        $ErrorActionPreference = $prevPref
        if ($out -match 'version "(\d+)') { return [int]$Matches[1] }
    } catch {}
    return 0
}

function Find-JavaExe {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe") }
    $machHome = [Environment]::GetEnvironmentVariable("JAVA_HOME", "Machine")
    if ($machHome) { $candidates += (Join-Path $machHome "bin\java.exe") }
    $cmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($cmd) { $candidates += $cmd.Source }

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
            Get-ChildItem $root -Directory -ErrorAction SilentlyContinue | ForEach-Object {
                $candidates += (Join-Path $_.FullName "bin\java.exe")
            }
        }
    }

    $bestPath = $null
    $bestVer = 0
    foreach ($c in ($candidates | Select-Object -Unique)) {
        if (Test-Path -LiteralPath $c) {
            $v = Get-JavaMajorVersion $c
            if ($v -ge $JDK_MIN_MAJOR -and $v -gt $bestVer) {
                $bestVer = $v
                $bestPath = $c
            }
        }
    }
    return $bestPath
}

function Ensure-Java21 {
    $found = Find-JavaExe
    if ($found) { return $found }

    Write-Warn "No JDK $JDK_MIN_MAJOR+ found. Auto-downloading/installing now..."
    # 1. Check offline zip/exe in scripts\ or scripts\.cache\
    $offlineExe = Get-ChildItem $PSScriptRoot -Filter "jdk-*.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($offlineExe) {
        Write-Info "Running offline JDK installer: $($offlineExe.Name)"
        Start-Process -FilePath $offlineExe.FullName -ArgumentList "/s" -Wait
        $found = Find-JavaExe
        if ($found) { return $found }
    }

    # 2. Try winget first (fast when available on Windows 10/11)
    if (Install-WithWinget "EclipseAdoptium.Temurin.21.JDK" "Java 21 (Eclipse Temurin)") {
        $found = Find-JavaExe
        if ($found) { return $found }
    }

    # 3. Direct network download fallback (works on Windows Server without winget!)
    $localZip = Join-Path $PSScriptRoot $JDK_ZIP
    $cacheZip = Join-Path $CacheDir $JDK_ZIP
    $zipPath = if (Test-Path -LiteralPath $localZip) { $localZip } else { $cacheZip }
    if (-not (Test-Path -LiteralPath $zipPath)) {
        if (-not (Download-File $JDK_URL $zipPath)) {
            Write-Err "Could not download JDK $JDK_VERSION from network."
            Write-Info "Manual option: Download $JDK_ZIP into $PSScriptRoot and re-run."
            exit 1
        }
    }
    $installDir = Join-Path $env:USERPROFILE ".jdks\jdk-$JDK_VERSION"
    Write-Info "Extracting JDK $JDK_VERSION to $installDir ..."
    $tmp = Join-Path $CacheDir "jdk-extract"
    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
    Expand-Archive -LiteralPath $zipPath -DestinationPath $tmp -Force
    $inner = @(Get-ChildItem -LiteralPath $tmp -Directory)
    if ($inner.Count -eq 1) {
        $parent = Split-Path -Parent $installDir
        if (-not (Test-Path $parent)) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
        if (Test-Path $installDir) { Remove-Item $installDir -Recurse -Force }
        Move-Item -LiteralPath $inner[0].FullName -Destination $installDir
    }
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
    $javaExe = Join-Path $installDir "bin\java.exe"
    if (-not (Test-Path $javaExe)) {
        Write-Err "JDK extraction failed."
        exit 1
    }
    return $javaExe
}

function Find-NpmExe {
    $cmd = Get-Command npm.cmd -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($c in @("C:\Program Files\nodejs\npm.cmd", (Join-Path $env:USERPROFILE ".udg-tools\node\npm.cmd"))) {
        if (Test-Path $c) { return $c }
    }
    return $null
}

function Ensure-NodeNpm {
    $npm = Find-NpmExe
    if ($npm) { return $npm }

    Write-Warn "Node.js / npm not found. Auto-downloading/installing now..."
    if (Install-WithWinget "OpenJS.NodeJS.LTS" "Node.js LTS") {
        $npm = Find-NpmExe
        if ($npm) { return $npm }
    }

    # Direct network download fallback (works on Windows Server without winget or admin!)
    $localZip = Join-Path $PSScriptRoot $NODE_ZIP
    $cacheZip = Join-Path $CacheDir $NODE_ZIP
    $zipPath = if (Test-Path -LiteralPath $localZip) { $localZip } else { $cacheZip }
    if (-not (Test-Path -LiteralPath $zipPath)) {
        if (-not (Download-File $NODE_URL $zipPath)) {
            Write-Err "Could not download Node.js $NODE_VERSION from network."
            Write-Info "Manual option: Download $NODE_ZIP from nodejs.org into $PSScriptRoot and re-run."
            exit 1
        }
    }
    $nodeDir = Join-Path $env:USERPROFILE ".udg-tools\node"
    Write-Info "Extracting Node.js $NODE_VERSION to $nodeDir ..."
    $tmp = Join-Path $CacheDir "node-extract"
    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
    Expand-Archive -LiteralPath $zipPath -DestinationPath $tmp -Force
    $inner = @(Get-ChildItem -LiteralPath $tmp -Directory)
    if ($inner.Count -eq 1) {
        $parent = Split-Path -Parent $nodeDir
        if (-not (Test-Path $parent)) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
        if (Test-Path $nodeDir) { Remove-Item $nodeDir -Recurse -Force }
        Move-Item -LiteralPath $inner[0].FullName -Destination $nodeDir
    }
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
    $npm = Join-Path $nodeDir "npm.cmd"
    if (-not (Test-Path $npm)) {
        Write-Err "Node.js extraction failed."
        exit 1
    }
    return $npm
}

function Find-PsqlExe {
    $cmd = Get-Command psql.exe -ErrorAction SilentlyContinue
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
        Write-Info "PostgreSQL service '$($svc.Name)' is stopped. Starting it..."
        try {
            Start-Service -Name $svc.Name -ErrorAction Stop
            Start-Sleep -Seconds 2
            Write-Ok "Started PostgreSQL service '$($svc.Name)'."
        } catch {
            Write-Info "Requesting Administrator prompt to start '$($svc.Name)'..."
            try {
                Start-Process powershell -Verb RunAs -Wait -ArgumentList "-NoProfile -Command Start-Service '$($svc.Name)'"
                Start-Sleep -Seconds 2
            } catch {
                Write-Err "Could not start '$($svc.Name)'. Start it from services.msc."
                return $false
            }
        }
    } else {
        Write-Ok "PostgreSQL service '$($svc.Name)' is running."
    }
    return $true
}

function Ensure-MavenExe {
    $cmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $localMvn = Join-Path $env:USERPROFILE ".m2\apache-maven-${MVN_VERSION}\bin\mvn.cmd"
    if (Test-Path $localMvn) { return $localMvn }

    $cacheZip = Join-Path $CacheDir $MVN_ZIP
    if (-not (Test-Path $cacheZip)) {
        if (-not (Download-File $MVN_URL $cacheZip)) {
            Write-Err "Could not download Apache Maven $MVN_VERSION."
            return $null
        }
    }
    $m2Dir = Join-Path $env:USERPROFILE ".m2"
    if (-not (Test-Path $m2Dir)) { New-Item -ItemType Directory -Force -Path $m2Dir | Out-Null }
    Expand-Archive -LiteralPath $cacheZip -DestinationPath $m2Dir -Force
    if (Test-Path $localMvn) { return $localMvn }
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
Write-Host "  First, answer a few quick questions (only ONCE)."
Write-Host "  Then relax while this script detects & downloads any missing"
Write-Host "  tools (Java, Node.js, Maven, PostgreSQL) and starts the app!"

# ==============================================================
# STEP 1: Ask User Setup & Login Choices FIRST
# ==============================================================
Write-Step "1" "Your Database & Login Details (.env setup)"
$isFirstRun = -not (Test-Path $EnvFile)
$useLocalDb = $false

if ($isFirstRun) {
    Write-Host ""
    Write-Host "  First-time setup! We only ask these questions ONCE." -ForegroundColor Yellow
    Write-Host "  Next time you click start.bat, it starts right away."
    Write-Host ""
    Write-Host "  QUESTION A: Where should the app store its users & saved connections?" -ForegroundColor White
    Write-Host "    (Customer business data stays on customer databases - NOT here.)" -ForegroundColor Gray
    Write-Host "    [1] Local PostgreSQL on THIS PC (auto-installs if missing!)"
    Write-Host "    [2] Cloud PostgreSQL (Supabase, Neon, AWS RDS, Render)"
    Write-Host ""

    $dbChoice = ""
    while ($dbChoice -notin @("1", "2")) {
        $dbChoice = (Read-Host "  Type 1 or 2 and press Enter [default: 1]").Trim()
        if ([string]::IsNullOrWhiteSpace($dbChoice)) { $dbChoice = "1" }
        if ($dbChoice -notin @("1", "2")) { Write-Warn "Please type only 1 or 2." }
    }

    if ($dbChoice -eq "1") {
        $useLocalDb = $true
        $dbUrl = "jdbc:postgresql://localhost:5432/universal_db_gateway"
        $dbUser = "udg_app"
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
    Write-Host "    - You will type this username & password in your browser at http://localhost:5173" -ForegroundColor Gray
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

    Write-Ok "Saved your setup details to: $EnvFile"
    Write-Warn "Keep a safe backup of .env (it holds the key that unlocks saved DB passwords)."
} else {
    Write-Ok "Using existing setup file: $EnvFile"
    Write-Info "(To start completely fresh, delete .env and drop universal_db_gateway DB.)"
}

Read-EnvFile $EnvFile
$env:SPRING_PROFILES_ACTIVE = $Mode
if ($env:DB_URL -match "localhost:5432|127\.0\.0\.1:5432") {
    $useLocalDb = $true
}

# ==============================================================
# STEP 2: Auto-Detect & Auto-Download Missing Software
# ==============================================================
Write-Step "2" "Checking & Downloading Required Software"

$JavaExe = Ensure-Java21
$env:JAVA_HOME = Split-Path (Split-Path $JavaExe -Parent) -Parent
Write-Ok "Java $(Get-JavaMajorVersion $JavaExe) ready: $JavaExe"

$NpmExe = Ensure-NodeNpm
$nodeDir = Split-Path -Parent $NpmExe
if ($env:Path -notlike "*$nodeDir*") { $env:Path = "$nodeDir;$env:Path" }
Write-Ok "Node.js / npm ready: $NpmExe"

$installedPgMasterPass = $null
if ($useLocalDb -and -not $SkipDbCheck) {
    $PsqlExe = Find-PsqlExe
    if (-not (Find-PostgresService) -and -not $PsqlExe) {
        Write-Warn "Local PostgreSQL is NOT installed on this PC yet."
        $offlinePg = Get-ChildItem $PSScriptRoot -Filter "postgresql-*.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($offlinePg) {
            Write-Info "Found offline installer: $($offlinePg.Name)"
            $newPgSuper = Read-ConfirmedPassword "  Choose a new PostgreSQL 'postgres' master password (min 8 chars)" 8
            Write-Info "Installing PostgreSQL unattended (may take 2-3 minutes)..."
            Start-Process -FilePath $offlinePg.FullName -ArgumentList "--mode unattended --unattendedmodeui none --superpassword `"$newPgSuper`" --serverport 5432" -Wait
            $installedPgMasterPass = $newPgSuper
            $PsqlExe = Find-PsqlExe
        } else {
            $installPg = Read-Host "  Install PostgreSQL 17 automatically via winget now? (y/n) [default: y]"
            if ([string]::IsNullOrWhiteSpace($installPg) -or $installPg -match "^[Yy]$") {
                if (-not (Install-WithWinget "PostgreSQL.PostgreSQL.17" "PostgreSQL 17")) {
                    Write-Err "winget unavailable. Download PostgreSQL installer from: https://www.enterprisedb.com/downloads/postgres-postgresql-downloads"
                    Write-Info "Save it as scripts\postgresql-*-windows-x64.exe and re-run for automatic unattended install."
                    exit 1
                }
                $PsqlExe = Find-PsqlExe
            } else {
                Write-Err "Local PostgreSQL is required for your saved DB_URL."
                exit 1
            }
        }
    }
    Ensure-PostgresServiceRunning | Out-Null
    $PsqlExe = Find-PsqlExe
    Write-Ok "Local PostgreSQL checked."
} else {
    Write-Info "Using Cloud PostgreSQL (skipping local PostgreSQL check/install)."
}

# ==============================================================
# STEP 3: Setup Local PostgreSQL User & Database (First Run Only)
# ==============================================================
if ($isFirstRun -and $useLocalDb -and $PsqlExe) {
    Write-Step "3" "Creating App Database & User in Local PostgreSQL"
    $escPass = $env:DB_PASSWORD -replace "'", "''"
    $dbCreated = $false
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        $pgMaster = if ($installedPgMasterPass -and $attempt -eq 1) {
            $installedPgMasterPass
        } else {
            Write-Info "Enter your existing PostgreSQL 'postgres' master password (hidden)."
            Write-Info "(Forgot it? Press Ctrl+C and run scripts\recover.bat -> option 8)"
            Read-PlainSecret "  Password for PostgreSQL user 'postgres'"
        }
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
        Write-Warn "Database auto-creation skipped. Run deploy\setup-postgres.sql later or scripts\recover.bat -> option 8."
    }
}

# ==============================================================
# STEP 4: Build (if missing) & Start Servers
# ==============================================================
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

if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Info "Installing frontend packages (first time takes ~30 seconds)..."
    & $NpmExe --prefix $FrontendDir install
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Write-Ok "Frontend packages ready."
}

$port = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { "8080" }
Write-Info "Opening BACKEND window (http://localhost:$port)..."
$backendCmd = "Set-Location '$BackendDir'; " +
    "`$env:SPRING_PROFILES_ACTIVE='$Mode'; " +
    "Get-Content '$EnvFile' | ForEach-Object { `$l=`$_.Trim(); if (`$l -and -not `$l.StartsWith('#') -and `$l.Contains('=')) { `$i=`$l.IndexOf('='); [Environment]::SetEnvironmentVariable(`$l.Substring(0,`$i).Trim(), `$l.Substring(`$i+1).Trim(), 'Process') } }; " +
    "& '$JavaExe' -jar '$JarPath'"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $backendCmd

Start-Sleep -Seconds 3
Write-Info "Opening FRONTEND window (http://localhost:5173)..."
Start-Process powershell -ArgumentList "-NoExit", "-Command", "Set-Location '$FrontendDir'; `$env:Path='$nodeDir;'+`$env:Path; & '$NpmExe' run dev"

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Green
Write-Host "  ALL SET! WAIT ~10 SECONDS, THEN OPEN:" -ForegroundColor Green
Write-Host "    Website      : http://localhost:5173" -ForegroundColor White
Write-Host "    Health Check : http://localhost:$port/actuator/health" -ForegroundColor White
Write-Host "    Login user   : $($env:GATEWAY_BOOTSTRAP_ADMIN_USERNAME)" -ForegroundColor White
Write-Host ""
Write-Host "  Forgot a password or need help?" -ForegroundColor Yellow
Write-Host "    Double-click scripts\recover.bat" -ForegroundColor Gray
Write-Host "==============================================================" -ForegroundColor Green
