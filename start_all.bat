@echo off
title Nexus - Launch All Services
echo ===================================================
echo   Launching Nexus Backend and Frontend Services...
echo ===================================================
echo.

echo [1/2] Starting Backend in new window...
start "Nexus OBE - Backend" cmd /k "call "%~dp0start_backend.bat""

timeout /t 2 /nobreak >nul

echo [2/2] Starting Frontend in new window...
start "Nexus - Frontend" cmd /k "call "%~dp0start_frontend.bat""

echo.
echo Both services have been launched in separate terminal windows.
echo You may close this window.
timeout /t 5
