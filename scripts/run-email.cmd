@echo off
rem Runs the email service in the "iUEP Email" window opened by start.bat. If it exits with an
rem error, tell the launcher through the flag file. It is built with the backend's Maven wrapper.
cd /d "%~dp0..\backend"
call "%~dp0..\backend\mvnw.cmd" -f ..\email-service\pom.xml spring-boot:run
if errorlevel 1 (
    if defined IUEP_EMAIL_FAIL_FLAG echo failed>"%IUEP_EMAIL_FAIL_FLAG%"
    pause
)
