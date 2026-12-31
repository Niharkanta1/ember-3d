#!/usr/bin/env bash
# Plays demo-wilds on a phone by a script and holds its frame times against F3-183's limits, as phone-fps.sh does: at
# most 2 % of the pictures over 20 ms, over two minutes.
# "drive" goes round the road twice, "walk" to all beacons, "far" to and fro over the same edges.
# Usage: tools/dev-scripts/phone-wilds.sh [drive|walk|far] [device]
# The phone must be unlocked. Build the APK first: ./gradlew.bat :demos:demo-wilds:android:assembleRelease -q
export EMBER_BUILD=release EMBER_DEMO=demo-wilds EMBER_PACKAGE=dev.ember3d.demo.wilds EMBER_LATE=2 EMBER_LOOKS=80
run=${1:-drive}
[ $# -gt 0 ] && shift
"$(dirname "$0")/phone-fps.sh" "$run" "$@"
held=$?
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
MSYS_NO_PATHCONV=1 "$sdk/platform-tools/adb.exe" ${1:+-s "$1"} shell \
    cat /sdcard/Android/data/$EMBER_PACKAGE/files/results.txt < /dev/null | grep -v "^window\|^done\|median"
exit $held
