@echo off
setlocal EnableDelayedExpansion
title Nexus OBE - Launch All Services
echo ===================================================
echo   Launching Nexus OBE Full Stack...
echo ===================================================
echo.

:: 1. Check / Start PostgreSQL (port 5432)
echo [1/5] Checking PostgreSQL (port 5432)...
netstat -aon 2>nul | findstr /r ":5432[ ]" | findstr "LISTENING" >nul
if %ERRORLEVEL% neq 0 (
    echo [INFO] Port 5432 not listening. Attempting to start PostgreSQL service...
    for %%s in (postgresql-x64-17 postgresql-x64-16 postgresql-x64-15 postgresql-x64-14 postgresql) do (
        net start %%s >nul 2>&1
    )
    timeout /t 2 /nobreak >nul
    netstat -aon 2>nul | findstr /r ":5432[ ]" | findstr "LISTENING" >nul
    if %ERRORLEVEL% neq 0 (
        echo [WARN] PostgreSQL is not listening on port 5432. Please ensure PostgreSQL is running.
    ) else (
        echo [OK] PostgreSQL started on port 5432.
    )
) else (
    echo [OK] PostgreSQL already running on port 5432.
)

:: 2. Check / Start Ollama (port 11434)
echo [2/5] Checking Ollama LLM server (port 11434)...
netstat -aon 2>nul | findstr /r ":11434[ ]" | findstr "LISTENING" >nul
if %ERRORLEVEL% neq 0 (
    where ollama >nul 2>&1
    if %ERRORLEVEL% equ 0 (
        echo [INFO] Starting Ollama in background...
        start "Nexus - Ollama" /min cmd /c "ollama serve"
        timeout /t 2 /nobreak >nul
        echo [OK] Ollama launched.
    ) else (
        echo [WARN] 'ollama' not found in PATH. AI tagging/generation will be unavailable.
    )
) else (
    echo [OK] Ollama already running on port 11434.
)

:: 3. Check / Start ChromaDB (port 8000, optional)
echo [3/5] Checking ChromaDB (port 8000)...
netstat -aon 2>nul | findstr /r ":8000[ ]" | findstr "LISTENING" >nul
if %ERRORLEVEL% neq 0 (
    where chroma >nul 2>&1
    if %ERRORLEVEL% equ 0 (
        echo [INFO] Starting ChromaDB in background...
        start "Nexus - ChromaDB" /min cmd /c "chroma run --path "%~dp0chroma_db" --port 8000"
        timeout /t 2 /nobreak >nul
        echo [OK] ChromaDB launched.
    ) else (
        echo [INFO] ChromaDB CLI not installed (vector anti-duplication optional).
    )
) else (
    echo [OK] ChromaDB already running on port 8000.
)

:: 4. Start Spring Boot Backend (port 8080) and wait until ready
echo [4/5] Starting Backend in new window...
start "Nexus OBE - Backend" cmd /k "call "%~dp0start_backend.bat""

echo [WAIT] Waiting for Backend to listen on port 8080...
set /a WAIT_COUNT=0
:wait_backend
netstat -aon 2>nul | findstr /r ":8080[ ]" | findstr "LISTENING" >nul
if %ERRORLEVEL% equ 0 goto backend_ready
set /a WAIT_COUNT+=1
if %WAIT_COUNT% geq 45 (
    echo [WARN] Backend is still starting after 90s. Check the Backend terminal window.
    goto start_frontend_step
)
timeout /t 2 /nobreak >nul
goto wait_backend

:backend_ready
echo [OK] Backend is listening on http://localhost:8080

:: 5. Start Vite Frontend (port 5173)
:start_frontend_step
echo [5/5] Starting Frontend in new window...
start "Nexus OBE - Frontend" cmd /k "call "%~dp0start_frontend.bat""

set /a FE_WAIT=0
:wait_frontend
netstat -aon 2>nul | findstr /r ":5173[ ]" | findstr "LISTENING" >nul
if %ERRORLEVEL% equ 0 goto frontend_ready
set /a FE_WAIT+=1
if %FE_WAIT% geq 20 goto done
timeout /t 1 /nobreak >nul
goto wait_frontend

:frontend_ready
echo [OK] Frontend is listening on http://localhost:5173

:done
echo.
echo ===================================================
echo   All Nexus OBE services launched!
echo   Frontend : http://localhost:5173
echo   Backend  : http://localhost:8080
echo ===================================================
timeout /t 4 >nul
