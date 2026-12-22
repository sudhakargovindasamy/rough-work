@echo off
title Universal Database Gateway Launcher
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
pause
