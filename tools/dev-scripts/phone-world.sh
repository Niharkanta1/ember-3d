#!/usr/bin/env bash
# Walks through the generated world of demo-world on a phone, three times, and prints F3-176's numbers of each round.
# Usage: tools/dev-scripts/phone-world.sh [rooms] [rounds]   (the device: $ANDROID_SERIAL, or the only one attached)
# The phone must be unlocked. Build the APK first: ./gradlew.bat :demos:demo-world:android:assembleProfile -q
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
package=dev.ember3d.demo.world
apk=demos/demo-world/android/build/outputs/apk/profile/android-profile.apk
"$adb" install -r "$(cygpath -wa "$apk")" < /dev/null | tail -1
mkdir -p build
for round in $(seq 1 "${2:-3}"); do
    "$adb" shell am force-stop $package < /dev/null
    "$adb" logcat -c < /dev/null
    "$adb" shell am start -n $package/.android.AndroidLauncher --ei walk "${1:-15}" --el seed 7 < /dev/null > /dev/null
    # when each picture reached the display: the game's own frame times vary by themselves (as in phone-budgets.sh)
    "$adb" shell "sleep 2; while pidof $package > /dev/null; do
        layer=\$(dumpsys SurfaceFlinger --list | grep 'SurfaceView.*$package.*BLAST' | tail -1)
        dumpsys SurfaceFlinger --latency \"\$layer\"; sleep 1; done" < /dev/null > build/phone-pictures.txt &
    for _ in $(seq 1 60); do
        sleep 3
        pid=$("$adb" shell pidof $package < /dev/null | tr -d '\r' || true)
        [ -n "$pid" ] || { echo "The demo has stopped."; exit 1; }
        "$adb" logcat -d --pid="$pid" < /dev/null | tr -d '\r' > build/phone-world-$round.txt
        grep -q "Room builds from" build/phone-world-$round.txt && break
        if ! "$adb" shell dumpsys window < /dev/null | grep mCurrentFocus | grep -q $package; then
            echo "The demo is not in front (phone locked, or it stopped)."
            exit 1
        fi
    done
    "$adb" shell am force-stop $package < /dev/null
    wait || true
    echo "round $round"
    python tools/dev-scripts/phone_world.py build/phone-pictures.txt build/phone-world-$round.txt || true
    grep -E "Walk done|Walk frames|Room builds" build/phone-world-$round.txt | sed 's/^.*\(Walk\|Room\) /  \1 /' || true
    grep -o "late: .*" build/phone-world-$round.txt | sort -t' ' -k2 -rn | head -8 | sed 's/^/    /' || true
done
