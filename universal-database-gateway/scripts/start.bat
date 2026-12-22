@echo off
setlocal
title Universal Database Gateway - Auto Setup ^& Launcher
cd /d "%~dp0"

echo ==============================================================
echo   UNIVERSAL DATABASE GATEWAY - WINDOWS LAUNCHER
echo ==============================================================
echo   Launching automated setup ^& startup script...
echo   (Auto-finds/installs Java 21+, Node.js, Maven, PostgreSQL)
echo.

where powershell >nul 2>&1
if errorlevel 1 (
    echo [ERR] Windows PowerShell was not found on this PC.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if "%EXIT_CODE%"=="0" (
    echo [OK] Launcher finished successfully. You can close this window.
) else (
    echo [ERR] Launcher stopped with error code %EXIT_CODE%.
    echo       Scroll up to see the exact message and fix hint.
)
pause
exit /b %EXIT_CODE%
