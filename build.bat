@echo off
echo ========================================
echo  VRChat Monitor - Simple Build (No Maven)
echo ========================================
echo.

REM ── Version management ───────────────────────────────────────────────────────
REM version.txt stores MAJOR.MINOR.PATCH e.g. 1.0.0
REM Running without args increments PATCH (and resets nothing)
REM Running with -mv increments MAJOR and resets MINOR + PATCH to 0

set VERSION_FILE=version.txt

REM Seed version file if it doesn't exist yet
if not exist "%VERSION_FILE%" echo 1.0.0> "%VERSION_FILE%"

REM Read current version
set /p CURRENT_VERSION=<%VERSION_FILE%
for /f "tokens=1,2,3 delims=." %%a in ("%CURRENT_VERSION%") do (
    set VER_MAJOR=%%a
    set VER_MINOR=%%b
    set VER_PATCH=%%c
)

REM Determine bump type
set BUMP_MAJOR=0
if /i "%~1"=="-mv" set BUMP_MAJOR=1

if "%BUMP_MAJOR%"=="1" (
    set /a VER_MAJOR=%VER_MAJOR%+1
    set VER_MINOR=0
    set VER_PATCH=0
) else (
    set /a VER_PATCH=%VER_PATCH%+1
    REM Roll PATCH into MINOR at 10
    if %VER_PATCH% GEQ 10 (
        set /a VER_MINOR=%VER_MINOR%+1
        set VER_PATCH=0
    )
)

set NEW_VERSION=%VER_MAJOR%.%VER_MINOR%.%VER_PATCH%
echo %NEW_VERSION%> "%VERSION_FILE%"
echo Version: %CURRENT_VERSION% ^-^> %NEW_VERSION%
echo.

REM ── Java check ───────────────────────────────────────────────────────────────
where java >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Java is not installed or not in PATH
    echo Please install Java from https://adoptium.net/
    pause
    exit /b 1
)

echo Step 1: Cleaning old files...
if exist "lib" (
    echo Removing old library files...
    rmdir /s /q lib
)
if exist "build" (
    rmdir /s /q build
)

echo.
echo Step 2: Creating directories...
mkdir lib
mkdir build
if not exist "target" mkdir target

echo.
echo Step 3: Downloading dependencies...
echo This may take a minute on first run...
echo.

REM Download dependencies using PowerShell
echo Downloading OkHttp...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/4.9.3/okhttp-4.9.3.jar' -OutFile 'lib\okhttp-4.9.3.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download OkHttp
    pause
    exit /b 1
)

echo Downloading Gson...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar' -OutFile 'lib\gson-2.10.1.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download Gson
    pause
    exit /b 1
)

echo Downloading Okio...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/com/squareup/okio/okio/2.8.0/okio-2.8.0.jar' -OutFile 'lib\okio-2.8.0.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download Okio
    pause
    exit /b 1
)

echo Downloading Kotlin stdlib...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/1.4.10/kotlin-stdlib-1.4.10.jar' -OutFile 'lib\kotlin-stdlib-1.4.10.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download Kotlin stdlib
    pause
    exit /b 1
)

echo Downloading Kotlin stdlib-common...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib-common/1.4.10/kotlin-stdlib-common-1.4.10.jar' -OutFile 'lib\kotlin-stdlib-common-1.4.10.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download Kotlin stdlib-common
    pause
    exit /b 1
)

echo Downloading JetBrains annotations...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/jetbrains/annotations/13.0/annotations-13.0.jar' -OutFile 'lib\annotations-13.0.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download JetBrains annotations
    pause
    exit /b 1
)

echo Downloading FlatLaf...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/com/formdev/flatlaf/3.4/flatlaf-3.4.jar' -OutFile 'lib\flatlaf-3.4.jar' }"
if %ERRORLEVEL% NEQ 0 (
    echo ERROR: Failed to download FlatLaf
    pause
    exit /b 1
)

echo All dependencies downloaded successfully!

echo.
echo Verifying downloaded libraries:
dir lib\*.jar /b

echo.
echo Step 4: Compiling Java code...
javac -cp "lib\*" -d build VRChatMonitor.java

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo ========================================
    echo  Compilation Failed!
    echo ========================================
    pause
    exit /b 1
)

echo.
echo Step 5: Creating JAR file...

REM Create manifest file
echo Main-Class: VRChatMonitor > manifest.txt

REM Extract dependency JARs
cd build
for %%f in (..\lib\*.jar) do (
    jar xf "%%f"
)

REM Remove signature files that cause issues
if exist "META-INF\*.SF" del /Q "META-INF\*.SF"
if exist "META-INF\*.DSA" del /Q "META-INF\*.DSA"
if exist "META-INF\*.RSA" del /Q "META-INF\*.RSA"

REM Create the final JAR using the new version
jar cfm ..\target\vrchat-monitor-%NEW_VERSION%.jar ..\manifest.txt *

cd ..

REM Cleanup
del manifest.txt

if %ERRORLEVEL% EQU 0 (
    echo.
    echo ========================================
    echo  Build Successful!  v%NEW_VERSION%
    echo ========================================
    echo.
    echo JAR: target\vrchat-monitor-%NEW_VERSION%.jar
    dir target\vrchat-monitor-%NEW_VERSION%.jar | find "vrchat-monitor"
    echo.
    echo To run: java -jar target\vrchat-monitor-%NEW_VERSION%.jar
    echo.
    REM Update run.bat to point at the new version
    echo @echo off> run.bat
    echo start "" javaw -jar "%~dp0target\vrchat-monitor-%NEW_VERSION%.jar">> run.bat
    echo Updated run.bat to v%NEW_VERSION%
) else (
    echo.
    echo ========================================
    echo  Build Failed!
    echo ========================================
    echo.
)

pause
