@echo off
title Tribeni Bakery - keep this window open
cd /d "%~dp0"
echo Starting Tribeni Bakery, please wait...
"java\bin\java.exe" -jar app.jar --app.desktop=true
if errorlevel 1 (
  echo.
  echo The app stopped with an error. Send a photo of this window for help.
  pause
)
