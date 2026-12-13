@echo off
setlocal EnableExtensions
if /i not "%~1"=="backend" title iUEP Stop
cd /d "%~dp0"

rem ===================================================================
rem  iUEP Connect - stop script
rem  Stops whatever is listening on the iUEP port (default 3000), the
rem  "iUEP Backend" and "iUEP Email" windows that start.bat opened, and
rem  the Redis and RabbitMQ containers. Queued email is kept for next time.
rem
rem  "stop.bat backend" stops only the backend. start.bat uses it when the
rem  email service fails, so that service's window stays open with the error.
rem ===================================================================

rem --- Honour a custom PORT from .env, same as start.bat
if exist ".env" (
    for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do if /i "%%A"=="PORT" set "PORT=%%B"
)
if not defined PORT set "PORT=3000"

set "FOUND="
for /f "tokens=5" %%P in ('netstat -ano ^| findstr /R /C:":%PORT% .*LISTENING"') do (
    set "FOUND=1"
    echo Stopping process %%P on port %PORT% ...
    taskkill /PID %%P /T /F >nul 2>&1
)

rem --- Close the launcher's windows if they are still open. They are found by their command
rem     lines: with Windows Terminal the window title belongs to the terminal program, and
rem     ending that would close any other tabs it holds.
set "WINDOWS=run-backend run-email"
if /i "%~1"=="backend" set "WINDOWS=run-backend"
for %%S in (%WINDOWS%) do (
    set "IUEP_RUNNER=%~dp0scripts\%%S.cmd"
    powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'cmd.exe' -and $_.CommandLine -and $_.CommandLine.Contains($env:IUEP_RUNNER) } | ForEach-Object { taskkill /PID $_.ProcessId /T /F }" >nul 2>&1
)

if /i "%~1"=="backend" exit /b 0

rem Stopping needs no settings, so a line in .env that Docker Compose dislikes must not block it
set "COMPOSE_DISABLE_ENV_FILE=1"
docker info >nul 2>&1
if not errorlevel 1 docker compose stop

if defined FOUND (
    echo iUEP stopped.
) else (
    echo Nothing was listening on port %PORT% - iUEP was not running.
)
timeout /t 2 >nul
endlocal
