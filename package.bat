@echo off
echo ========================================
echo  VRChat Monitor - Package as EXE
echo ========================================
echo.

REM Read version from version.txt
set VERSION_FILE=version.txt
if not exist "%VERSION_FILE%" (
    echo ERROR: version.txt not found. Run build.bat first.
    pause
    exit /b 1
)
set /p APP_VERSION=<%VERSION_FILE%
echo Version: %APP_VERSION%
echo.

REM Check JAR exists
if not exist "target\vrchat-monitor-%APP_VERSION%.jar" (
    echo ERROR: target\vrchat-monitor-%APP_VERSION%.jar not found. Run build.bat first.
    pause
    exit /b 1
)

REM Check jpackage is available (JDK 14+)
where jpackage >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: jpackage not found.
    echo Make sure you have JDK 14 or newer installed and JAVA_HOME is set.
    echo Download from: https://adoptium.net/
    pause
    exit /b 1
)

echo Step 1: Cleaning old output...
if exist "target\pkg"   call :nuke "target\pkg"
if exist "target\input" call :nuke "target\input"

echo.
echo Step 2: Staging JAR into clean input folder...
mkdir "target\input"
copy /Y "target\vrchat-monitor-%APP_VERSION%.jar" "target\input\vrchat-monitor-%APP_VERSION%.jar" >nul

echo.
echo Step 3: Running jpackage...
echo This may take a minute...
echo.

jpackage ^
  --input "target\input" ^
  --name "VRChatMonitor" ^
  --main-jar vrchat-monitor-%APP_VERSION%.jar ^
  --main-class VRChatMonitor ^
  --type exe ^
  --dest "target\pkg" ^
  --app-version %APP_VERSION% ^
  --description "VRChat friend status monitor" ^
  --win-dir-chooser ^
  --win-shortcut ^
  --win-menu ^
  --win-console

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo Packaging as installer failed. Trying app-image fallback...
    echo (If you want a proper installer, install WiX v3: https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314.exe)
    echo.

    jpackage ^
      --input "target\input" ^
      --name "VRChatMonitor" ^
      --main-jar vrchat-monitor-%APP_VERSION%.jar ^
      --main-class VRChatMonitor ^
      --type app-image ^
      --dest "target\pkg" ^
      --app-version %APP_VERSION% ^
      --description "VRChat friend status monitor" ^
      --win-console

    if %ERRORLEVEL% NEQ 0 (
        echo.
        echo ========================================
        echo  Packaging Failed (both methods).
        echo ========================================
        pause
        exit /b 1
    )

    echo.
    echo ========================================
    echo  Packaged as app-image (no installer)
    echo ========================================
    echo.
    echo Output: target\pkg\VRChatMonitor\VRChatMonitor.exe
    echo.
) else (
    echo.
    echo ========================================
    echo  Packaging Successful!
    echo ========================================
    echo.
    echo Installer: target\pkg\VRChatMonitor-%APP_VERSION%.exe
    echo.
)

REM Clean up staging folder
call :nuke "target\input"

pause
goto :eof

:nuke
    REM Fast deep-tree delete via robocopy empty-dir mirror trick
    mkdir "%~1_empty" >nul 2>nul
    robocopy "%~1_empty" "%~1" /MIR /NFL /NDL /NJH /NJS /NC /NS >nul 2>nul
    rmdir /s /q "%~1"      >nul 2>nul
    rmdir /s /q "%~1_empty" >nul 2>nul
    exit /b 0
