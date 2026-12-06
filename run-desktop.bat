@echo off
setlocal

set "DEMO=%~1"
if not defined DEMO set "DEMO=demo-viewer"
if not "%~2"=="" (
    echo Usage: %~nx0 [demo-empty^|demo-shaders^|demo-viewer]
    exit /b 2
)

if /i "%DEMO%"=="demo-empty" set "DEMO=demo-empty"
if /i "%DEMO%"=="demo-shaders" set "DEMO=demo-shaders"
if /i "%DEMO%"=="demo-viewer" set "DEMO=demo-viewer"
if not "%DEMO%"=="demo-empty" if not "%DEMO%"=="demo-shaders" if not "%DEMO%"=="demo-viewer" (
    echo Unsupported demo "%DEMO%". Use demo-empty, demo-shaders or demo-viewer.
    exit /b 2
)

pushd "%~dp0" || exit /b 1
call gradlew.bat ":demos:%DEMO%:desktop:run"
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
