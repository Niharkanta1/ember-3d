#!/usr/bin/env bash
# Plays demo-rpg3d on a phone by a script and holds its frame times against F3-137's budgets, as phone-fps.sh does.
# "quest" plays the main quest to its end in both maps and also says how long the way through each door took.
# Usage: tools/dev-scripts/phone-rpg.sh [walk|talk|fight|day|quest] [device]
# The phone must be unlocked. Build the APK first: ./gradlew.bat :demos:demo-rpg3d:android:assembleDebug -q
export EMBER_DEMO=demo-rpg3d EMBER_PACKAGE=dev.ember3d.demo.rpg
run=${1:-fight}
[ $# -gt 0 ] && shift
exec "$(dirname "$0")/phone-fps.sh" "$run" "$@"
