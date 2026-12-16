@echo off
title Nexus OBE - Backend Server
echo ===================================================
echo   Starting Nexus OBE Backend (Spring Boot)...
echo ===================================================
echo.

cd /d "%~dp0nexusobe"

if not exist "gradlew.bat" (
    echo [ERROR] gradlew.bat not found in "%~dp0nexusobe"!
    echo.
    pause
    exit /b 1
)

echo Checking port 8080...
for /f "tokens=5" %%a in ('netstat -aon 2^>nul ^| findstr /r ":8080[ ]" ^| findstr "LISTENING"') do (
    echo [INFO] Port 8080 is currently occupied by PID %%a. Terminating stale process...
    taskkill /F /PID %%a >nul 2>&1
)

echo Running: gradlew.bat bootRun
echo.
call gradlew.bat bootRun

if %ERRORLEVEL% neq 0 (
    echo.
    echo [ERROR] Backend failed to start or stopped with error code %ERRORLEVEL%.
    pause
)
