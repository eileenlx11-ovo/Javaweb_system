@echo off
chcp 65001 >nul
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-webapp.ps1" %*
if errorlevel 1 (
  echo.
  echo Startup failed. See .tomcat-rest\logs\startup.stderr.log
  pause
)
