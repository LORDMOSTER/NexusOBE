@echo off
title Nexus OBE - Frontend (Vite Dev Server)
echo ===================================================
echo   Starting Nexus Frontend (React + Vite)...
echo ===================================================
echo.

cd /d "%~dp0frontend"

echo Checking port 5173...
for /f "tokens=5" %%a in ('netstat -aon 2^>nul ^| findstr /r ":5173[ ]" ^| findstr "LISTENING"') do (
    echo [INFO] Port 5173 is currently occupied by PID %%a. Terminating stale process...
    taskkill /F /PID %%a >nul 2>&1
)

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
