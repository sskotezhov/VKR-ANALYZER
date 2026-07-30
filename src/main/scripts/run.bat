@echo off
chcp 65001 >nul
setlocal

rem Batch extraction of VKR title-page fields. No JavaFX and no model required.
rem NB: keep this file ASCII-only with CRLF line endings -- cmd.exe misparses
rem UTF-8 Cyrillic after chcp 65001, and refuses LF-only batch files.

set JAR=%~dp0extractor-1.0.0.jar

if not exist "%JAR%" (
    echo [ERROR] Not found: %JAR%
    echo Build it first:  mvn clean package
    pause
    exit /b 1
)

if "%~1"=="" (
    echo Usage:   run.bat ^<folder-with-works^> [options]
    echo Example: run.bat VKP --verbose
    echo.
    java -Dfile.encoding=UTF-8 -jar "%JAR%" --help
    pause
    exit /b 0
)

java -Dfile.encoding=UTF-8 -jar "%JAR%" --dir %*

if errorlevel 1 pause