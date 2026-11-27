@echo off
setlocal EnableExtensions
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0app-control.ps1" Start
exit /b %ERRORLEVEL%
