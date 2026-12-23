#!/usr/bin/env bash
# Plays demo-fps's Depot on a phone by a script and holds its frame times against F3-131's limits: median at most
# 16.8 ms and at most 1 % of the frames over 20 ms.
# Usage: tools/dev-scripts/phone-fps.sh [range|fight|walk] [device]   (default: $ANDROID_SERIAL, or the only one attached)
# The phone must be unlocked. Build the APK first: ./gradlew.bat :demos:demo-fps:android:assembleDebug -q
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1
run=${1:-fight}
[ $# -gt 1 ] && export ANDROID_SERIAL=$2
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
package=${EMBER_PACKAGE:-dev.ember3d.demo.fps}   # phone-rpg.sh runs demo-rpg3d through here
results=/sdcard/Android/data/$package/files/results.txt
build=${EMBER_BUILD:-debug}   # or release, as players get it (demo-strategy)
apk=demos/${EMBER_DEMO:-demo-fps}/android/build/outputs/apk/$build/android-$build.apk
"$adb" install -r "$(cygpath -wa "$apk")" < /dev/null | tail -1
"$adb" shell am force-stop $package < /dev/null
"$adb" shell rm -f $results < /dev/null
"$adb" shell am start -n $package/.android.AndroidLauncher --es run $run < /dev/null > /dev/null
seen=build/phone-pictures.txt
mkdir -p build
# When each picture reached the display. The time between two frames of the game varies by itself: a frame of 20.8 ms
# and one of 12.5 ms after it show both pictures on time, so the limits are held against the display (as in F3-070).
sleep 4
"$adb" shell "while pidof $package > /dev/null; do
    layer=\$(dumpsys SurfaceFlinger --list | grep 'SurfaceView.*$package.*BLAST' | tail -1)
    dumpsys SurfaceFlinger --latency \"\$layer\"; sleep 1; done" < /dev/null > $seen &
lines=""
for _ in $(seq 1 "${EMBER_LOOKS:-60}"); do
    sleep 5
    lines=$("$adb" shell cat $results < /dev/null 2> /dev/null | tr -d '\r' || true)
    case "$lines" in *done*) break ;; esac
    if ! "$adb" shell dumpsys window < /dev/null | grep mCurrentFocus | grep -q $package; then
        # It closes itself when it is done, maybe between the two looks.
        lines=$("$adb" shell cat $results < /dev/null 2> /dev/null | tr -d '\r' || true)
        case "$lines" in *done*) break ;; esac
        echo "The demo is not in front (phone locked, or it stopped)."
        break
    fi
done
"$adb" shell am force-stop $package < /dev/null
wait || true
python tools/dev-scripts/phone_budgets.py $seen one <<< "$lines"
