@echo off
chcp 65001 >nul
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop-webapp.ps1" %*
if errorlevel 1 (
  echo.
  echo Stop failed. Check whether port 18080 is still in use.
  pause
)
