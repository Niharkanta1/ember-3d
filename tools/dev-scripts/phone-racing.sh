#!/usr/bin/env bash
# Plays demo-racing on a phone by a script and holds its frame times against F3-142's budgets, as phone-fps.sh does.
# "harbour" and "pass" drive three laps with six cars to the result, "crowd" the start of a race.
# Usage: tools/dev-scripts/phone-racing.sh [harbour|pass|crowd] [device]
# The phone must be unlocked. Build the APK first: ./gradlew.bat :demos:demo-racing:android:assembleDebug -q
export EMBER_DEMO=demo-racing EMBER_PACKAGE=dev.ember3d.demo.racing
run=${1:-crowd}
[ $# -gt 0 ] && shift
exec "$(dirname "$0")/phone-fps.sh" "$run" "$@"
