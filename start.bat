@echo off
setlocal EnableExtensions
title iUEP Launcher
cd /d "%~dp0"

rem ===================================================================
rem  iUEP Connect - start script
rem  Checks that the database server (MariaDB/MySQL, e.g. from XAMPP) is
rem  running - start it yourself first - creates the iUEP database and user
rem  if they are missing, then launches the Spring Boot backend (which creates
rem  the tables and also serves the frontend) in its own window, waits until it
rem  is healthy, then opens the site.
rem  Nothing is launched if the database is not ready. See "Database" in README.md.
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
rem ===================================================================

rem --- Load .env (KEY=VALUE per line, lines starting with # are ignored)
if exist ".env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do set "%%A=%%B"
)
if not defined PORT set "PORT=3000"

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

echo.
echo iUEP is up at http://localhost:%PORT%
start "" "http://localhost:%PORT%"
echo Use stop.bat to shut it down.
timeout /t 3 >nul
endlocal
