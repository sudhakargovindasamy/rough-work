# Universal Database Gateway - One-Click Fresh Reset / Clean Script (Windows)
# Safely stops running servers, optionally backs up or deletes .env,
# and drops ONLY the gateway's own database ('universal_db_gateway') and role ('udg_app').
# Customer databases and all other PostgreSQL databases are NOT touched.
#
# Usage: Double-click scripts\clean.bat OR run .\scripts\clean.ps1

$ErrorActionPreference = "Stop"
$RootDir = (Resolve-Path "$PSScriptRoot\..").Path
$EnvFile = Join-Path $RootDir ".env"
$CacheDir = Join-Path $PSScriptRoot ".cache"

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

function Find-PsqlExe {
    $cmd = Get-Command psql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $pgBin = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($pgBin) { return $pgBin.FullName }
    return $null
}

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Yellow
Write-Host "  UNIVERSAL DATABASE GATEWAY - FRESH RESET / CLEAN TOOL" -ForegroundColor Yellow
Write-Host "==============================================================" -ForegroundColor Yellow
Write-Host "  This will reset your LOCAL app setup so you can run"
Write-Host "  scripts\start.bat completely fresh:"
Write-Host "    1. Stop running gateway backend (java) & frontend (vite)"
Write-Host "    2. Drop ONLY local DB 'universal_db_gateway' & user 'udg_app'"
Write-Host "       (All other databases & customer DBs stay UNTOUCHED.)"
Write-Host "    3. Remove .env (with optional backup to .env.backup)"
Write-Host ""

$confirm = (Read-Host "  Type 'yes' to continue (or press Enter to cancel)").Trim()
if ($confirm -ne "yes") {
    Write-Info "Cancelled. Nothing was changed."
    exit 0
}

# 1. Stop running gateway processes (NEVER kill current shell $PID)
Write-Host ""
Write-Info "Step 1/4: Stopping running gateway servers..."
$targets = Get-CimInstance Win32_Process | Where-Object {
    $_.ProcessId -ne $PID -and (
        ($_.Name -eq 'java.exe' -and $_.CommandLine -match 'universal-database-gateway') -or
        ($_.Name -eq 'node.exe' -and $_.CommandLine -match 'vite') -or
        ($_.Name -eq 'cmd.exe' -and $_.CommandLine -match 'vite') -or
        ($_.Name -eq 'powershell.exe' -and $_.CommandLine -match 'universal-database-gateway-1\.0\.0\.jar|npm\.cmd run dev|run dev')
    )
}
$stopped = 0
foreach ($p in $targets) {
    Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
    $stopped++
}
Start-Sleep -Seconds 2
Write-Ok "Stopped $stopped gateway process(es)."

# 2. Check if .env points to local PostgreSQL
$isLocalDb = $true
if (Test-Path $EnvFile) {
    $dbLine = Get-Content $EnvFile | Where-Object { $_ -match "^DB_URL=" } | Select-Object -First 1
    if ($dbLine -and ($dbLine -notmatch "localhost:5432|127\.0\.0\.1:5432")) {
        $isLocalDb = $false
    }
}

# 3. Drop local gateway metadata DB & role
Write-Host ""
if ($isLocalDb) {
    $psql = Find-PsqlExe
    if ($psql) {
        Write-Info "Step 2/4: Resetting local PostgreSQL DB 'universal_db_gateway' & user 'udg_app'..."
        $dropDb = Read-Host "  Drop local database 'universal_db_gateway' & role 'udg_app'? (y/n) [default: y]"
        if ([string]::IsNullOrWhiteSpace($dropDb) -or $dropDb -match "^[Yy]$") {
            $dropped = $false
            for ($attempt = 1; $attempt -le 2; $attempt++) {
                $pgPass = Read-PlainSecret "  Enter PostgreSQL 'postgres' master password (hidden)"
                $env:PGPASSWORD = $pgPass
                try {
                    & $psql -U postgres -h localhost -p 5432 -v ON_ERROR_STOP=1 -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'universal_db_gateway' AND pid <> pg_backend_pid();" 2>$null | Out-Null
                    if ($LASTEXITCODE -eq 0) {
                        & $psql -U postgres -h localhost -p 5432 -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS universal_db_gateway;" 2>$null | Out-Null
                        & $psql -U postgres -h localhost -p 5432 -v ON_ERROR_STOP=1 -c "DROP ROLE IF EXISTS udg_app;" 2>$null | Out-Null
                        $dropped = $true
                        Write-Ok "Dropped database 'universal_db_gateway' and role 'udg_app'."
                        break
                    }
                } finally {
                    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
                }
                Write-Warn "Wrong password or PostgreSQL unreachable (attempt $attempt of 2)."
            }
            if (-not $dropped) {
                Write-Warn "Skipped DB drop. Forgot 'postgres' password? Run scripts\recover.bat -> option 8."
            }
        } else {
            Write-Info "Skipped dropping local database."
        }
    } else {
        Write-Warn "Step 2/4: psql.exe not found - skipping local DB drop."
    }
} else {
    Write-Info "Step 2/4: Your .env uses a Cloud DB (like Supabase). Leaving cloud DB untouched."
}

# 4. Remove or back up .env
Write-Host ""
Write-Info "Step 3/4: Removing .env setup file..."
if (Test-Path $EnvFile) {
    $backup = Read-Host "  Keep a backup copy as .env.backup first? (y/n) [default: n]"
    if ($backup -match "^[Yy]$") {
        $backupPath = Join-Path $RootDir ".env.backup"
        Copy-Item $EnvFile $backupPath -Force
        Write-Ok "Backed up to: $backupPath"
    }
    Remove-Item $EnvFile -Force
    Write-Ok "Deleted .env"
} else {
    Write-Info "No .env file found (already clean)."
}

# 5. Optional download cache clear
Write-Host ""
Write-Info "Step 4/4: Download cache check ($CacheDir)"
if (Test-Path $CacheDir) {
    $clearCache = Read-Host "  Also delete downloaded installer cache (scripts\.cache)? (y/n) [default: n]"
    if ($clearCache -match "^[Yy]$") {
        Remove-Item $CacheDir -Recurse -Force -ErrorAction SilentlyContinue
        Write-Ok "Deleted scripts\.cache"
    } else {
        Write-Info "Kept scripts\.cache (faster next setup)."
    }
} else {
    Write-Info "No download cache present."
}

Write-Host ""
Write-Host "==============================================================" -ForegroundColor Green
Write-Host "  CLEAN COMPLETE! READY FOR A FRESH START." -ForegroundColor Green
Write-Host "  Double-click scripts\start.bat to set up & run again." -ForegroundColor White
Write-Host "==============================================================" -ForegroundColor Green
