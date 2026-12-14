@echo off
setlocal

set "DEMO=%~1"

if not defined DEMO (
    echo Usage: %~nx0 ^<demo-name^>
    echo Example: %~nx0 demo-world
    exit /b 2
)

if not "%~2"=="" (
    echo Usage: %~nx0 ^<demo-name^>
    exit /b 2
)

pushd "%~dp0" || exit /b 1

call gradlew.bat ":demos:%DEMO%:desktop:run"

set "RESULT=%ERRORLEVEL%"

popd
exit /b %RESULT%
