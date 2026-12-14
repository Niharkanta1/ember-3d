@echo off
setlocal

set "DEMO=%~1"

if not defined DEMO (
    echo Usage: %~nx0 ^<demo-name^>
    echo Example: %~nx0 demo-world   or   %~nx0 ember-shooter
    exit /b 2
)

if not "%~2"=="" (
    echo Usage: %~nx0 ^<demo-name^>
    exit /b 2
)

pushd "%~dp0" || exit /b 1

REM Demos are in demos\, games in games\ (F3-044)
set "GROUP=demos"
if exist "games\%DEMO%\desktop\build.gradle" set "GROUP=games"

call gradlew.bat ":%GROUP%:%DEMO%:desktop:run"

set "RESULT=%ERRORLEVEL%"

popd
exit /b %RESULT%
