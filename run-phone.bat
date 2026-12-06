@echo off
setlocal EnableExtensions EnableDelayedExpansion

set "DEMO=%~1"
if not defined DEMO set "DEMO=demo-viewer"
if not "%~3"=="" (
    echo Usage: %~nx0 [demo-empty^|demo-shaders^|demo-viewer^|demo-arena] [adb-device-serial]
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

set "DEVICE_SERIAL=%~2"
if not defined DEVICE_SERIAL (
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
        echo No connected phone was found. Enable USB debugging and check "adb devices".
        exit /b 1
    )
    if !PHONE_COUNT! GTR 1 (
        echo More than one phone is connected. Pass the target serial as the second argument.
        exit /b 1
    )
)

"%ADB%" -s "!DEVICE_SERIAL!" get-state 2>nul | findstr /x /c:"device" >nul
if errorlevel 1 (
    echo Device "!DEVICE_SERIAL!" is not connected and authorized. Check "adb devices".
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

"%ADB%" -s "!DEVICE_SERIAL!" shell am start -W -n !APP_ID!/!ACTIVITY!
if errorlevel 1 (
    echo Failed to launch !APP_ID! on !DEVICE_SERIAL!.
    exit /b 1
)
exit /b 0
