@echo off
chcp 65001 >nul
setlocal

rem GUI mode. Needs the javafx-libs folder next to this script (mvn package creates it).
rem NB: keep this file ASCII-only with CRLF line endings -- see run.bat for why.

set JAR=%~dp0extractor-1.0.0.jar
set JAVAFX=%~dp0javafx-libs

if not exist "%JAVAFX%" (
    echo [ERROR] Folder javafx-libs not found next to this script.
    echo Build it first:  mvn clean package
    pause
    exit /b 1
)

java -Dfile.encoding=UTF-8 --module-path "%JAVAFX%" --add-modules javafx.controls,javafx.fxml -cp "%JAR%" com.thesis.extractor.Main

if errorlevel 1 pause