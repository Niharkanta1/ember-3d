#!/usr/bin/env bash
# Plays demo-sim on a phone by a script and holds its frame times against F3-152's budgets, as phone-fps.sh does.
# "village" is 60 people and 60 buildings at speed 1, saved meanwhile, "speed" the same at speed 3, "season" a
# script that builds at speed 3 from the start to the first summer (six minutes, measured for 30 s near its end).
# Usage: tools/dev-scripts/phone-sim.sh [village|speed|season] [device]
# The phone must be unlocked. It takes the release build, as S3-05 did; build it first:
# ./gradlew.bat :demos:demo-sim:android:assembleRelease -q
export EMBER_BUILD=release EMBER_DEMO=demo-sim EMBER_PACKAGE=dev.ember3d.demo.sim EMBER_LOOKS=100
run=${1:-village}
[ $# -gt 0 ] && shift
exec "$(dirname "$0")/phone-fps.sh" "$run" "$@"
