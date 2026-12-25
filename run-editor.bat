@echo off
setlocal

REM Starts the Ember3D editor; with the name of a game or demo, that one is opened at once (F3-102)
set "GAME=%~1"

if not "%~2"=="" (
    echo Usage: %~nx0 [game-or-demo-name]
    echo Example: %~nx0   or   %~nx0 demo-editor
    exit /b 2
)

pushd "%~dp0" || exit /b 1

if not defined GAME goto start
if exist "demos\%GAME%\" goto start
if exist "games\%GAME%\" goto start
echo No game or demo named "%GAME%" in demos\ or games\.
popd
exit /b 2

:start
if defined GAME (
    call "%~dp0gradlew.bat" editor "-Pgame=%GAME%"
) else (
    call "%~dp0gradlew.bat" editor
)
set "RESULT=%ERRORLEVEL%"
popd

if not "%RESULT%"=="0" (
    echo.
    echo The editor did not start or ended with an error; the reason is above.
    echo If it names IncompatibleClassChangeError or a bad class file, two builds ran at the same time. Compile it afresh:
    echo     gradlew.bat :ember-editor:classes --rerun-tasks
    pause
)
exit /b %RESULT%
