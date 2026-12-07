@echo off
rem Starts the jar built by build.bat (the version named in version.txt).
cd /d "%~dp0"

set /p VERSION=<version.txt
set JAR=target\vrchat-monitor-%VERSION%.jar

if not exist "%JAR%" (
    echo %JAR% not found. Run build.bat first.
    pause
    exit /b 1
)

start "" javaw -jar "%JAR%"
