@echo off
title Shop Billing - keep this window open
cd /d "%~dp0"
echo Starting Shop Billing, please wait...
"java\bin\java.exe" -jar app.jar --app.desktop=true
if errorlevel 1 (
  echo.
  echo The app stopped with an error. Send a photo of this window for help.
  pause
)
