@echo off
setlocal EnableExtensions
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-dev.ps1" -OpenBrowser %*
set ERR=%ERRORLEVEL%
if not "%ERR%"=="0" (
  echo.
  echo [FAILED] exit code %ERR% - check the Spring window log.
  pause
  exit /b %ERR%
)
endlocal
