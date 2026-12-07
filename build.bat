@echo off
setlocal enableextensions
cd /d "%~dp0"

rem Builds target\vrchat-monitor-<version>.jar (a single runnable jar).
rem
rem   build.bat          build the version in version.txt
rem   build.bat patch    bump x.y.Z first, then build
rem   build.bat minor    bump x.Y.0 first, then build
rem   build.bat major    bump X.0.0 first, then build   (-mv is accepted as an alias)
rem
rem Needs a JDK (javac and jar on PATH). Libraries listed in deps.txt are
rem downloaded into lib\ the first time and reused afterwards.

echo ========================================
echo  VRChat Monitor - build
echo ========================================
echo.

rem ---- version ---------------------------------------------------------------
if not exist version.txt >version.txt echo 1.0.0
set /p VERSION=<version.txt
for /f "tokens=1-3 delims=." %%a in ("%VERSION%") do (
    set MAJOR=%%a
    set MINOR=%%b
    set PATCH=%%c
)

set BUMP=%~1
if /i "%BUMP%"=="-mv" set BUMP=major
if not defined BUMP goto :version_done
if /i "%BUMP%"=="patch" (
    set /a PATCH+=1
) else if /i "%BUMP%"=="minor" (
    set /a MINOR+=1
    set PATCH=0
) else if /i "%BUMP%"=="major" (
    set /a MAJOR+=1
    set MINOR=0
    set PATCH=0
) else (
    echo Unknown option "%BUMP%". Use: patch, minor or major.
    goto :fail
)
set VERSION=%MAJOR%.%MINOR%.%PATCH%
>version.txt echo %VERSION%
:version_done
echo Version: %VERSION%
echo.

rem ---- tools -----------------------------------------------------------------
where javac >nul 2>nul || (echo javac not found. Install a JDK from https://adoptium.net/ & goto :fail)
where jar   >nul 2>nul || (echo jar not found. Install a JDK from https://adoptium.net/ & goto :fail)

rem ---- libraries -------------------------------------------------------------
echo Checking libraries...
if not exist lib mkdir lib
for /f "usebackq eol=# tokens=1,2" %%a in ("deps.txt") do (
    if not exist "lib\%%a" (
        echo   downloading %%a
        powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri '%%b' -OutFile 'lib\%%a'"
        if errorlevel 1 (
            del "lib\%%a" >nul 2>nul
            echo Failed to download %%a
            goto :fail
        )
    )
)

rem ---- compile ---------------------------------------------------------------
echo Compiling...
if exist build rmdir /s /q build
mkdir build\classes
javac -encoding UTF-8 -cp "lib\*" -d build\classes src\vrcmonitor\*.java
if errorlevel 1 goto :fail

rem ---- package: classes + all libraries in one jar ----------------------------
echo Packaging...
pushd build\classes
for %%j in ("%~dp0lib\*.jar") do jar xf "%%~fj"
popd
del /q build\classes\META-INF\*.SF build\classes\META-INF\*.DSA build\classes\META-INF\*.RSA >nul 2>nul
del /q build\classes\META-INF\MANIFEST.MF build\classes\module-info.class >nul 2>nul

>build\manifest.txt echo Main-Class: vrcmonitor.VRChatMonitor
>>build\manifest.txt echo Implementation-Version: %VERSION%

if not exist target mkdir target
jar --create --file "target\vrchat-monitor-%VERSION%.jar" --manifest build\manifest.txt -C build\classes .
if errorlevel 1 goto :fail

rmdir /s /q build
echo.
echo ========================================
echo  Build successful: v%VERSION%
echo ========================================
echo  target\vrchat-monitor-%VERSION%.jar
echo  Run it with run.bat
echo.
call :pause_if_double_clicked
exit /b 0

:fail
echo.
echo Build failed.
call :pause_if_double_clicked
exit /b 1

:pause_if_double_clicked
echo %cmdcmdline% | find /i "/c" >nul && pause
exit /b 0
