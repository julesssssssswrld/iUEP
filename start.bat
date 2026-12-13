@echo off
setlocal EnableExtensions
title iUEP Launcher
cd /d "%~dp0"

rem ===================================================================
rem  iUEP Connect - start script
rem  Checks that the database server (MariaDB/MySQL, e.g. from XAMPP) is running -
rem  start it yourself first - creates the iUEP database and user if they are
rem  missing, opens Docker Desktop if it is not running, starts the Redis and
rem  RabbitMQ containers, then launches the Spring Boot backend (which creates the tables and also serves
rem  the frontend) and the email service, each in its own window. The site opens
rem  once both are ready.
rem  Nothing is launched if the database or Docker is not ready, and the backend is
rem  stopped again if the email service does not come up. See README.md.
rem
rem  Optional secrets live in a git-ignored ".env" file in this folder:
rem      APIFY_TOKEN=your_apify_token     (needed for the FB scraper)
rem      SMTP_USERNAME=you@gmail.com      (needed for OTP emails)
rem      SMTP_PASSWORD=app_password       (Gmail App Password, not your login)
rem      SMTP_HOST / SMTP_PORT / SMTP_FROM / SMTP_SSL / SMTP_STARTTLS (optional)
rem      JWT_SECRET=your_long_secret
rem      PORT=3000
rem      DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASSWORD (optional)
rem      DB_ADMIN_USER / DB_ADMIN_PASSWORD (optional, default root with no password)
rem      RABBITMQ_USER / RABBITMQ_PASSWORD (optional)
rem ===================================================================

rem --- Load .env (KEY=VALUE per line, lines starting with # are ignored)
if exist ".env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do set "%%A=%%B"
)
if not defined PORT set "PORT=3000"

rem The values above are already in the environment. Docker Compose would read .env again
rem with its own rules and refuse lines that are fine here.
set "COMPOSE_DISABLE_ENV_FILE=1"

rem --- Java check
where java >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Java was not found on PATH. Install Java 21 or higher and try again.
    pause
    exit /b 1
)

rem --- Already running?
netstat -ano | findstr /R /C:":%PORT% .*LISTENING" >nul
if not errorlevel 1 (
    echo [INFO] Something is already listening on port %PORT%.
    echo        If it is iUEP, it is already running: http://localhost:%PORT%
    echo        Run stop.bat first if you want to restart it.
    pause
    exit /b 1
)

echo ==============================================
echo   iUEP Connect
echo ==============================================
if defined APIFY_TOKEN (
    echo   Scraper : ON  ^(APIFY_TOKEN found^)
) else (
    echo   Scraper : switch is ON but APIFY_TOKEN is not set.
    echo             Add APIFY_TOKEN=... to a .env file next to start.bat
    echo             for live Facebook posts.
)
echo   Port    : %PORT%
echo ==============================================
echo.
rem --- Database: create it if missing; refuse to continue unless it is ready
echo Checking the database...
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\db.ps1" ensure
if errorlevel 1 (
    echo.
    echo [ERROR] The database is not ready, so iUEP was NOT started.
    pause
    exit /b 1
)
echo.

rem --- Redis (cache) and RabbitMQ (queues) run in Docker
where docker >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Docker was not found. Install Docker Desktop and try again.
    pause
    exit /b 1
)
docker info >nul 2>&1
if errorlevel 1 (
    echo Opening Docker Desktop. This can take a minute or two...
    docker desktop start --timeout 300
)
docker info >nul 2>&1
if errorlevel 1 (
    echo.
    echo [ERROR] Docker Desktop did not start. Open it yourself, finish anything it asks, then try again.
    pause
    exit /b 1
)
echo Starting Redis and RabbitMQ...
docker compose up -d --wait
if errorlevel 1 (
    echo.
    echo [ERROR] Redis and RabbitMQ did not start, so iUEP was NOT started.
    pause
    exit /b 1
)
echo.

echo Starting backend in a new window ^(first run downloads Maven + dependencies, so it may take a while^)...

set "IUEP_FAIL_FLAG=%TEMP%\iuep-backend-%PORT%.failed"
if exist "%IUEP_FAIL_FLAG%" del "%IUEP_FAIL_FLAG%"
start "iUEP Backend" cmd /c ""%~dp0scripts\run-backend.cmd""

echo Waiting for the server to become ready...
powershell -NoProfile -Command "$u='http://localhost:%PORT%/api/health'; for($i=0;$i -lt 300;$i++){ if(Test-Path -LiteralPath $env:IUEP_FAIL_FLAG){ exit 2 }; try{ if((Invoke-WebRequest $u -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200){ exit 0 } }catch{}; Start-Sleep 1 }; exit 1"
if errorlevel 2 (
    echo.
    echo [ERROR] The backend refused to start. See the error in the "iUEP Backend" window
    echo         ^(for database problems, search it for "ERROR" or "[DB]"^).
    del "%IUEP_FAIL_FLAG%"
    pause
    exit /b 1
)
if errorlevel 1 (
    echo.
    echo [WARN] Server did not respond within 5 minutes. Check the "iUEP Backend" window for errors.
    pause
    exit /b 1
)

rem --- Started after the backend, so two Maven runs never download at the same time
echo Starting the email service in a new window...
set "IUEP_EMAIL_FAIL_FLAG=%TEMP%\iuep-email-%PORT%.failed"
if exist "%IUEP_EMAIL_FAIL_FLAG%" del "%IUEP_EMAIL_FAIL_FLAG%"
start "iUEP Email" cmd /c ""%~dp0scripts\run-email.cmd""

rem The service is ready once it is reading its queue
powershell -NoProfile -Command "$end=(Get-Date).AddMinutes(5); while((Get-Date) -lt $end){ if(Test-Path -LiteralPath $env:IUEP_EMAIL_FAIL_FLAG){ exit 2 }; if(docker compose exec -T rabbitmq rabbitmqctl -q list_queues name consumers 2>$null | Select-String '^iuep\.email\s+[1-9]'){ exit 0 }; Start-Sleep 1 }; exit 1"
if errorlevel 2 (
    echo.
    echo [ERROR] The email service refused to start. See the error in the "iUEP Email" window.
    del "%IUEP_EMAIL_FAIL_FLAG%"
    call "%~dp0stop.bat" backend
    echo         The backend was stopped, so iUEP is NOT running. Run stop.bat before trying again.
    pause
    exit /b 1
)
if errorlevel 1 (
    echo.
    echo [ERROR] The email service did not start within 5 minutes. Check the "iUEP Email" window.
    call "%~dp0stop.bat" backend
    echo         The backend was stopped, so iUEP is NOT running. Run stop.bat before trying again.
    pause
    exit /b 1
)

echo.
echo iUEP is up at http://localhost:%PORT%
start "" "http://localhost:%PORT%"
echo Use stop.bat to shut it down.
timeout /t 3 >nul
endlocal
