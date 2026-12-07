@echo off
setlocal enableextensions
cd /d "%~dp0"

rem Wraps the jar from build.bat into a Windows installer (.exe) with jpackage.
rem Needs JDK 16+ and, for the installer, WiX Toolset v3. Without WiX it falls back
rem to a portable app folder (no installer).

echo ========================================
echo  VRChat Monitor - package for Windows
echo ========================================
echo.

if not exist version.txt (
    echo version.txt not found. Run build.bat first.
    goto :fail
)
set /p VERSION=<version.txt
set JAR=vrchat-monitor-%VERSION%.jar
echo Version: %VERSION%

if not exist "target\%JAR%" (
    echo target\%JAR% not found. Run build.bat first.
    goto :fail
)
where jpackage >nul 2>nul || (echo jpackage not found. Install JDK 16 or newer from https://adoptium.net/ & goto :fail)

rem jpackage wants a folder containing just the jar
if exist target\input rmdir /s /q target\input
if exist target\pkg   rmdir /s /q target\pkg
mkdir target\input
copy /y "target\%JAR%" "target\input\%JAR%" >nul

echo Building installer (this can take a minute)...
jpackage --input target\input --name VRChatMonitor --main-jar %JAR% --main-class vrcmonitor.VRChatMonitor --type exe --dest target\pkg --app-version %VERSION% --description "VRChat friend status monitor" --win-dir-chooser --win-shortcut --win-menu --win-console
if not errorlevel 1 (
    set RESULT=target\pkg\VRChatMonitor-%VERSION%.exe
    goto :success
)

echo.
echo Installer build failed - probably WiX Toolset v3 is missing
echo (https://github.com/wixtoolset/wix3/releases). Building a portable app folder instead...
jpackage --input target\input --name VRChatMonitor --main-jar %JAR% --main-class vrcmonitor.VRChatMonitor --type app-image --dest target\pkg --app-version %VERSION% --description "VRChat friend status monitor" --win-console
if errorlevel 1 goto :fail
set RESULT=target\pkg\VRChatMonitor\VRChatMonitor.exe

:success
rmdir /s /q target\input
echo.
echo ========================================
echo  Packaged: %RESULT%
echo ========================================
call :pause_if_double_clicked
exit /b 0

:fail
echo.
echo Packaging failed.
call :pause_if_double_clicked
exit /b 1

:pause_if_double_clicked
echo %cmdcmdline% | find /i "/c" >nul && pause
exit /b 0
