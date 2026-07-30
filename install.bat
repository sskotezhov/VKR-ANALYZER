@echo off
rem ===========================================================================
rem  Installer entry point.
rem  NB: keep this file ASCII-only with CRLF line endings. cmd.exe reads batch
rem  files byte by byte and misparses UTF-8 Cyrillic after chcp 65001.
rem ===========================================================================
setlocal

set PS1=%~dp0tools\install.ps1

if not exist "%PS1%" (
    echo [ERROR] Not found: %PS1%
    echo Run this file from the project root folder.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" %*
set RC=%ERRORLEVEL%

echo.
pause
exit /b %RC%