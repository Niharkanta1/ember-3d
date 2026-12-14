#!/usr/bin/env bash
# Runs a desktop module's dev build, waits until its window shows, waits SECONDS more, saves a screenshot and closes
# the window.  Usage: tools/dev-scripts/run-desktop.sh <gradle-project> <window-title-part> <seconds> <out.png> [gradle args]
#   e.g. tools/dev-scripts/run-desktop.sh :demos:spike-s3-08:desktop S3-08 22 build/s308.png -Ds308.noCulling=true
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir -p build
project=$1 title=$2 seconds=$3 out=$4; shift 4
here=$(cd "$(dirname "$0")" && pwd)
./gradlew.bat "$project:run" -q "$@" > "build/run-desktop.log" 2>&1 &
gradle=$!
for _ in $(seq 1 90); do
    powershell -NoProfile -Command "if (Get-Process | ? { \$_.MainWindowTitle -like '*$title*' }) { exit 0 } else { exit 1 }" && break
    sleep 2
done
sleep "$seconds"
powershell -NoProfile -ExecutionPolicy Bypass -File "$(cygpath -w "$here/capture-window.ps1")" -Title "$title" -Out "$(cygpath -wa "$out")"
wait "$gradle" || true   # closing the window ends the run with a non-zero code
