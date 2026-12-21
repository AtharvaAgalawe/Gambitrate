@echo off
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-gambitrate.ps1"
set "RC=%ERRORLEVEL%"
echo.
pause
exit /b %RC%
