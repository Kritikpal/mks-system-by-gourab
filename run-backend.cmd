@echo off
setlocal
set PORT=8080

rem If something is already listening on PORT, show its PID and offer to kill it.
set PID=
for /f "tokens=5" %%p in ('netstat -ano ^| findstr /R /C:":%PORT% .*LISTENING"') do set PID=%%p
if not defined PID goto start

echo Port %PORT% is already in use by PID %PID%:
tasklist /FI "PID eq %PID%" | findstr /V "INFO:"
choice /C YN /M "Kill PID %PID% and continue"
if errorlevel 2 exit /b 1
taskkill /PID %PID% /F || exit /b 1

:start
cd /d "%~dp0backend"
if exist mvnw.cmd (call mvnw.cmd spring-boot:run) else (mvn spring-boot:run)
