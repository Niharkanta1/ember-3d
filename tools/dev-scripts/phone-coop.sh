#!/usr/bin/env bash
# Plays demo-coop on a phone by a script and holds its frame times against F3-182's limit, as phone-fps.sh does: at most
# 2% of the pictures over 20 ms with two people, one picture and 30 enemies ("measure-2"). "split-2" gives each a part of
# the screen, "play-2" plays a whole game (about 7 minutes).
# Usage: tools/dev-scripts/phone-coop.sh [measure-2|split-2|play-2] [device]
# The phone must be unlocked. It takes the release build; build it first:
# ./gradlew.bat :demos:demo-coop:android:assembleRelease -q
export EMBER_BUILD=release EMBER_DEMO=demo-coop EMBER_PACKAGE=dev.ember3d.demo.coop EMBER_LATE=2 EMBER_LOOKS=120
run=${1:-measure-2}
[ $# -gt 0 ] && shift
exec "$(dirname "$0")/phone-fps.sh" "$run" "$@"
