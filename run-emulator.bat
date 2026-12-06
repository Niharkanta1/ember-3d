@echo off
setlocal EnableExtensions EnableDelayedExpansion

set "DEMO=%~1"
if not defined DEMO set "DEMO=demo-viewer"
if not "%~2"=="" (
    echo Usage: %~nx0 [demo-empty^|demo-shaders^|demo-viewer^|demo-arena]
    exit /b 2
)

if /i "%DEMO%"=="demo-empty" set "DEMO=demo-empty"
if /i "%DEMO%"=="demo-shaders" set "DEMO=demo-shaders"
if /i "%DEMO%"=="demo-viewer" set "DEMO=demo-viewer"
if /i "%DEMO%"=="demo-arena" set "DEMO=demo-arena"
if not "%DEMO%"=="demo-empty" if not "%DEMO%"=="demo-shaders" if not "%DEMO%"=="demo-viewer" if not "%DEMO%"=="demo-arena" (
    echo Unsupported demo "%DEMO%". Use demo-empty, demo-shaders, demo-viewer or demo-arena.
    exit /b 2
)

set "ADB="
where adb >nul 2>nul
if not errorlevel 1 set "ADB=adb"
if not defined ADB if defined ANDROID_HOME if exist "%ANDROID_HOME%\platform-tools\adb.exe" set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not defined ADB if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\platform-tools\adb.exe" set "ADB=%ANDROID_SDK_ROOT%\platform-tools\adb.exe"
if not defined ADB (
    echo adb was not found. Add platform-tools to PATH or set ANDROID_HOME or ANDROID_SDK_ROOT.
    exit /b 1
)

set "EMULATOR="
where emulator >nul 2>nul
if not errorlevel 1 set "EMULATOR=emulator"
if not defined EMULATOR if defined ANDROID_HOME if exist "%ANDROID_HOME%\emulator\emulator.exe" set "EMULATOR=%ANDROID_HOME%\emulator\emulator.exe"
if not defined EMULATOR if defined ANDROID_SDK_ROOT if exist "%ANDROID_SDK_ROOT%\emulator\emulator.exe" set "EMULATOR=%ANDROID_SDK_ROOT%\emulator\emulator.exe"
if not defined EMULATOR (
    echo emulator was not found. Add the Android SDK emulator directory to PATH or set ANDROID_HOME or ANDROID_SDK_ROOT.
    exit /b 1
)

"%EMULATOR%" -list-avds | findstr /x /c:"ember-api23" >nul
if errorlevel 1 (
    echo AVD "ember-api23" was not found. Create it using the API 23 x86_64 image.
    exit /b 1
)

set "DEVICE_SERIAL=emulator-5554"
"%ADB%" -s !DEVICE_SERIAL! get-state >nul 2>nul
if errorlevel 1 (
    start "" "%EMULATOR%" -avd ember-api23 -gpu host -feature GLESDynamicVersion -port 5554
    if errorlevel 1 (
        echo Failed to start the ember-api23 emulator.
        exit /b 1
    )
)

for /L %%I in (1,1,180) do (
    adb -s !DEVICE_SERIAL! get-state 2>nul | findstr /x /c:"device" >nul
    if not errorlevel 1 (
        goto deviceReady
    )
    timeout /t 1 /nobreak >nul
)
echo Timed out waiting for !DEVICE_SERIAL! to connect.
exit /b 1

:deviceReady
set "BOOT_COMPLETE="
for /L %%I in (1,1,180) do (
    set "BOOT_COMPLETE="
    for /f "delims=" %%B in ('"%ADB%" -s !DEVICE_SERIAL! shell getprop sys.boot_completed 2^>nul') do set "BOOT_COMPLETE=%%B"
    if "!BOOT_COMPLETE!"=="1" goto bootComplete
    timeout /t 1 /nobreak >nul
)
echo Timed out waiting for ember-api23 to finish booting.
exit /b 1

:bootComplete
"%ADB%" -s !DEVICE_SERIAL! emu avd name | findstr /x /c:"ember-api23" >nul
if errorlevel 1 (
    echo !DEVICE_SERIAL! is not running the ember-api23 AVD.
    exit /b 1
)

if /i "%DEMO%"=="demo-empty" (
    set "APP_ID=dev.ember3d.demo.empty"
    set "ACTIVITY=dev.ember3d.demo.empty.android.AndroidLauncher"
)
if /i "%DEMO%"=="demo-shaders" (
    set "APP_ID=dev.ember3d.demo.shaders"
    set "ACTIVITY=dev.ember3d.demo.shaders.android.AndroidLauncher"
)
if /i "%DEMO%"=="demo-viewer" (
    set "APP_ID=dev.ember3d.demo.viewer"
    set "ACTIVITY=dev.ember3d.demo.viewer.android.AndroidLauncher"
)
if /i "%DEMO%"=="demo-arena" (
    set "APP_ID=dev.ember3d.demo.arena"
    set "ACTIVITY=dev.ember3d.demo.arena.android.AndroidLauncher"
)

pushd "%~dp0" || exit /b 1
set "ANDROID_SERIAL=!DEVICE_SERIAL!"
call gradlew.bat ":demos:%DEMO%:android:installDebug"
if errorlevel 1 (
    set "RESULT=!ERRORLEVEL!"
    popd
    exit /b !RESULT!
)
popd

"%ADB%" -s !DEVICE_SERIAL! shell am start -W -n !APP_ID!/!ACTIVITY!
if errorlevel 1 (
    echo Failed to launch !APP_ID! on !DEVICE_SERIAL!.
    exit /b 1
)
exit /b 0
