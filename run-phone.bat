
@echo off
setlocal EnableExtensions EnableDelayedExpansion

REM ==================================================
REM CONFIGURATION
REM ==================================================

set "DEMO=%~1"

REM Default demo
if not defined DEMO set "DEMO=demo-world"

REM Validate argument count
if not "%~3"=="" (
    echo Usage: %~nx0 [demo-name] [adb-device-serial]
    exit /b 2
)

REM Normalize demo name
set "DEMO=%DEMO: =%"

REM Add demo- prefix if missing (not for a game in games\ or a folder in demos\, such as a spike)
if not exist "%~dp0games\!DEMO!\" if not exist "%~dp0demos\!DEMO!\" if /i not "!DEMO:~0,5!"=="demo-" (
    set "DEMO=demo-!DEMO!"
)

REM Dynamic package and activity
set "DEMO_SUFFIX=!DEMO:demo-=!"
REM Demos are in demos\, games in games\ (F3-044); the package comes from the module's emberApp block
set "GROUP=demos"
if exist "%~dp0games\!DEMO!\android\build.gradle" set "GROUP=games"
set "APP_ID="
for /f "tokens=2 delims='" %%a in ('findstr /c:"applicationId:" "%~dp0!GROUP!\!DEMO!\android\build.gradle" 2^>nul') do set "APP_ID=%%a"
if not defined APP_ID set "APP_ID=dev.ember3d.demo.!DEMO_SUFFIX!"
set "ACTIVITY=!APP_ID!.android.AndroidLauncher"

REM ==================================================
REM FIND ADB
REM ==================================================

set "ADB="

where adb >nul 2>nul
if not errorlevel 1 set "ADB=adb"

if not defined ADB if defined ANDROID_HOME if exist "%ANDROID_HOME%\platform-tools\adb.exe" (
    set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
)

if not defined ADB if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\platform-tools\adb.exe" (
    set "ADB=%ANDROID_SDK_ROOT%\platform-tools\adb.exe"
)

if not defined ADB (
    echo ERROR: ADB was not found.
    echo Configure ANDROID_HOME or ANDROID_SDK_ROOT.
    exit /b 1
)

REM ==================================================
REM FIND TARGET DEVICE
REM ==================================================

set "DEVICE_SERIAL=%~2"

if not defined DEVICE_SERIAL (

    echo Detecting connected Android devices...

    set /a PHONE_COUNT=0

    for /f "skip=1 tokens=1,2" %%A in ('"%ADB%" devices') do (

        if "%%B"=="device" (

            echo(%%A| findstr /b /c:"emulator-" >nul

            if errorlevel 1 (
                set /a PHONE_COUNT+=1
                set "DEVICE_SERIAL=%%A"
            )
        )
    )

    if !PHONE_COUNT! EQU 0 (
        echo ERROR: No connected physical phone found.
        echo Enable USB debugging and check adb devices.
        exit /b 1
    )

    if !PHONE_COUNT! GTR 1 (
        echo ERROR: Multiple physical phones detected.
        echo Pass the target serial as the second argument.
        exit /b 1
    )
)

REM ==================================================
REM VERIFY DEVICE
REM ==================================================

echo.
echo ==========================================
echo       Ember3D Android Device Launcher
echo ==========================================
echo Demo       : !DEMO!
echo Device     : !DEVICE_SERIAL!
echo Package    : !APP_ID!
echo Activity   : !ACTIVITY!
echo ==========================================
echo.

"%ADB%" -s "!DEVICE_SERIAL!" get-state 2>nul | findstr /x /c:"device" >nul

if errorlevel 1 (
    echo ERROR: Device "!DEVICE_SERIAL!" is not connected or authorized.
    echo Check adb devices.
    exit /b 1
)

echo Device connected successfully.

REM ==================================================
REM VERIFY ANDROID BOOT
REM ==================================================

echo.
echo Waiting for Android boot...

for /L %%I in (1,1,120) do (

    "%ADB%" -s "!DEVICE_SERIAL!" shell getprop sys.boot_completed 2>nul | findstr /x "1" >nul

    if not errorlevel 1 goto bootComplete

    timeout /t 1 /nobreak >nul
)

echo ERROR: Android boot timed out.
exit /b 1

:bootComplete

echo Android boot completed.

REM ==================================================
REM INSTALL DEMO
REM ==================================================

echo.
echo ==========================================
echo Installing !DEMO!
echo ==========================================

pushd "%~dp0" || exit /b 1

set "ANDROID_SERIAL=!DEVICE_SERIAL!"

call gradlew.bat ":!GROUP!:%DEMO%:android:installDebug"

set "RESULT=!ERRORLEVEL!"

popd

if not "!RESULT!"=="0" (
    echo.
    echo ERROR: Gradle installation failed.
    exit /b !RESULT!
)

echo.
echo Demo installed successfully.

REM ==================================================
REM LAUNCH APPLICATION
REM ==================================================

echo.
echo ==========================================
echo Launching application
echo ==========================================

echo Package  : !APP_ID!
echo Activity : !ACTIVITY!

"%ADB%" -s "!DEVICE_SERIAL!" shell am start -W -n "!APP_ID!/!ACTIVITY!"

if errorlevel 1 (
    echo.
    echo ERROR: Failed to launch !APP_ID!.
    exit /b 1
)

REM ==================================================
REM SUCCESS
REM ==================================================

echo.
echo ==========================================
echo       DEMO LAUNCHED SUCCESSFULLY
echo ==========================================
echo Demo   : !DEMO!
echo Device : !DEVICE_SERIAL!
echo ==========================================

exit /b 0
