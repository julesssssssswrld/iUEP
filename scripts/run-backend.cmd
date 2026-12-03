@echo off
rem Runs the backend in the "iUEP Backend" window opened by start.bat. If it exits with an
rem error (for example a database that fails verification), tell the launcher through the flag file.
cd /d "%~dp0..\backend"
call "%~dp0..\backend\mvnw.cmd" spring-boot:run
if errorlevel 1 (
    if defined IUEP_FAIL_FLAG echo failed>"%IUEP_FAIL_FLAG%"
    pause
)
