
@echo off
setlocal EnableExtensions EnableDelayedExpansion

REM ==================================================
REM CONFIGURATION
REM ==================================================

set "DEMO=%~1"

REM Default demo
if not defined DEMO set "DEMO=demo-world"

REM Validate argument count
if not "%~2"=="" (
    echo Usage: %~nx0 [demo-name]
    exit /b 2
)

REM Normalize demo name
set "DEMO=%DEMO: =%"

REM Dynamic package and activity
set "DEMO_SUFFIX=%DEMO:demo-=%"
set "APP_ID=dev.ember3d.demo.%DEMO_SUFFIX%"
set "ACTIVITY=%APP_ID%.android.AndroidLauncher"

REM ==================================================
REM VALIDATE DEMO
REM ==================================================

if /i "%DEMO%"=="demo-empty" set "DEMO=demo-empty"
if /i "%DEMO%"=="demo-shaders" set "DEMO=demo-shaders"
if /i "%DEMO%"=="demo-world" set "DEMO=demo-world"
if /i "%DEMO%"=="demo-arena" set "DEMO=demo-arena"
if /i "%DEMO%"=="ember-shooter" set "DEMO=ember-shooter"

if not "%DEMO%"=="demo-empty" if not "%DEMO%"=="demo-shaders" if not "%DEMO%"=="demo-world" if not "%DEMO%"=="demo-arena" if not "%DEMO%"=="ember-shooter" (
    echo ERROR: Unsupported demo "%DEMO%".
    echo Supported: demo-empty, demo-shaders, demo-world, demo-arena, ember-shooter
    exit /b 2
)

REM ==================================================
REM ANDROID CONFIGURATION
REM ==================================================

set "AVD_NAME=ember-api23"
set "AVD_HOME=D:\Android\android-avd"
set "DEVICE_SERIAL=emulator-5554"

set "ANDROID_AVD_HOME=%AVD_HOME%"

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
REM HEADER
REM ==================================================

echo.
echo ==========================================
echo       Ember3D Android Launcher
echo ==========================================
echo Demo       : !DEMO!
echo AVD        : !AVD_NAME!
echo AVD Home   : !AVD_HOME!
echo Device     : !DEVICE_SERIAL!
echo Package    : !APP_ID!
echo Activity   : !ACTIVITY!
echo ==========================================
echo.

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
    echo ERROR: ADB not found.
    echo Configure ANDROID_HOME or ANDROID_SDK_ROOT.
    exit /b 1
)

echo ADB      : !ADB!

REM ==================================================
REM FIND EMULATOR
REM ==================================================

set "EMULATOR="

where emulator >nul 2>nul
if not errorlevel 1 set "EMULATOR=emulator"

if not defined EMULATOR if defined ANDROID_HOME if exist "%ANDROID_HOME%\emulator\emulator.exe" (
    set "EMULATOR=%ANDROID_HOME%\emulator\emulator.exe"
)

if not defined EMULATOR if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\emulator\emulator.exe" (
    set "EMULATOR=%ANDROID_SDK_ROOT%\emulator\emulator.exe"
)

if not defined EMULATOR (
    echo ERROR: Emulator executable not found.
    exit /b 1
)

REM ==================================================
REM VERIFY AVD
REM ==================================================

if not exist "%AVD_HOME%\%AVD_NAME%.ini" (
    echo ERROR: Missing AVD configuration:
    echo %AVD_HOME%\%AVD_NAME%.ini
    exit /b 1
)

if not exist "%AVD_HOME%\%AVD_NAME%.avd\" (
    echo ERROR: Missing AVD data directory:
    echo %AVD_HOME%\%AVD_NAME%.avd
    exit /b 1
)

echo Checking AVD registration...

"%EMULATOR%" -list-avds | findstr /x /c:"%AVD_NAME%" >nul

if errorlevel 1 (
    echo ERROR: AVD not registered or not discoverable.
    echo Check ANDROID_AVD_HOME and AVD configuration.
    exit /b 1
)

REM ==================================================
REM START ADB SERVER
REM ==================================================

echo.
echo Starting ADB server...

"%ADB%" start-server >nul 2>nul

REM ==================================================
REM CHECK EXISTING EMULATOR
REM ==================================================

echo.
echo Checking emulator...

"%ADB%" -s !DEVICE_SERIAL! get-state 2>nul | findstr /x /c:"device" >nul

if errorlevel 1 (

    echo Starting emulator: !AVD_NAME!

    start "Ember3D Emulator" "%EMULATOR%" -avd !AVD_NAME! -gpu host -feature GLESDynamicVersion -port 5554

    echo Emulator launch requested.

) else (

    echo Emulator already connected.

)

REM ==================================================
REM WAIT FOR DEVICE CONNECTION
REM ==================================================

echo.
echo Waiting for emulator connection...

for /L %%I in (1,1,180) do (

    "%ADB%" -s !DEVICE_SERIAL! get-state 2>nul | findstr /x /c:"device" >nul

    if not errorlevel 1 goto deviceReady

    timeout /t 1 /nobreak >nul
)

echo.
echo ERROR: Timed out waiting for emulator connection.
echo Check emulator window and ADB logs.
exit /b 1

:deviceReady

echo Emulator connected successfully.

REM ==================================================
REM WAIT FOR ANDROID BOOT
REM ==================================================

echo.
echo Waiting for Android boot...

for /L %%I in (1,1,300) do (

    "%ADB%" -s !DEVICE_SERIAL! shell getprop sys.boot_completed 2>nul | findstr /x "1" >nul

    if not errorlevel 1 goto bootComplete

    if %%I EQU 30 echo Android is still booting...

    if %%I EQU 60 echo Waiting for Android services...

    timeout /t 1 /nobreak >nul
)

echo.
echo ERROR: Android boot timed out.
echo.
echo Diagnostic information:

"%ADB%" -s !DEVICE_SERIAL! shell getprop sys.boot_completed
"%ADB%" -s !DEVICE_SERIAL! shell getprop dev.bootcomplete
"%ADB%" -s !DEVICE_SERIAL! shell getprop init.svc.bootanim

exit /b 1

:bootComplete

echo Android boot completed successfully.

REM ==================================================
REM VERIFY AVD IDENTITY
REM ==================================================

echo.
echo Verifying AVD identity...

"%ADB%" -s !DEVICE_SERIAL! emu avd name | findstr /x /c:"!AVD_NAME!" >nul

if errorlevel 1 (
    echo ERROR: Wrong AVD running on !DEVICE_SERIAL!.
    exit /b 1
)

echo AVD identity verified.

REM ==================================================
REM VERIFY ANDROID PACKAGE CONFIGURATION
REM ==================================================

echo.
echo Target package: !APP_ID!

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

"%ADB%" -s !DEVICE_SERIAL! shell am start -W -n "!APP_ID!/!ACTIVITY!"

if errorlevel 1 (
    echo.
    echo ERROR: Application launch failed.
    echo Check AndroidManifest.xml and launcher activity.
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
