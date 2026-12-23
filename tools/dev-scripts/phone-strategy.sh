#!/usr/bin/env bash
# Plays demo-strategy on a phone by a script and holds its frame times against F3-151's budgets, as phone-fps.sh does.
# "crowd" is 200 units at war, "match" a whole match to its result (measured for 30 s, fast before and after), "build"
# fingers that build barracks, make five swordsmen and attack.
# Usage: tools/dev-scripts/phone-strategy.sh [crowd|match|build] [device]
# The phone must be unlocked. It takes the release build, as S3-05 did; build it first:
# ./gradlew.bat :demos:demo-strategy:android:assembleRelease -q
export EMBER_BUILD=release EMBER_DEMO=demo-strategy EMBER_PACKAGE=dev.ember3d.demo.strategy
run=${1:-crowd}
[ $# -gt 0 ] && shift
exec "$(dirname "$0")/phone-fps.sh" "$run" "$@"
