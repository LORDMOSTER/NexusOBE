@echo off
title Nexus Frontend - Vite Dev Server
echo ===================================================
echo   Starting Nexus Frontend (React + Vite)...
echo ===================================================
echo.

cd /d "%~dp0frontend"

if not exist "node_modules" (
    echo [INFO] node_modules not detected. Installing dependencies...
    echo.
    call npm install
    if %ERRORLEVEL% neq 0 (
        echo.
        echo [ERROR] npm install failed.
        pause
        exit /b 1
    )
)

echo Running: npm run dev
echo.
call npm run dev

if %ERRORLEVEL% neq 0 (
    echo.
    echo [ERROR] Frontend server stopped with error code %ERRORLEVEL%.
    pause
)
