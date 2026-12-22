@echo off
setlocal
title Universal Database Gateway - Password ^& Info Recovery
cd /d "%~dp0"

echo ==============================================================
echo   UNIVERSAL DATABASE GATEWAY - RECOVERY ^& RESET TOOL
echo ==============================================================
echo.

where powershell >nul 2>&1
if errorlevel 1 (
    echo [ERR] Windows PowerShell was not found on this PC.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0recover.ps1" %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
pause
exit /b %EXIT_CODE%
