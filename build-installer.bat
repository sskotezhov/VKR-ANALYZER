@echo off
rem Builds the Windows distributable: self-contained app image plus ZIP archive.
rem NB: ASCII-only with CRLF line endings -- see run.bat for the reason.
setlocal

set PS1=%~dp0tools\package.ps1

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