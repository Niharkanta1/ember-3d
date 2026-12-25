#!/usr/bin/env bash
# The finished parts of the dark mood on a phone (F3-167): what each costs in a level by night, about two minutes; or,
# with a second argument, all of them for so many minutes against the budget (median 16.8 ms, at most 1 % over 20 ms).
# With -1 minutes each part is drawn at the display's own pace, for EMBER_SECONDS each.
# Usage: tools/dev-scripts/phone-mood-engine.sh [device] [minutes]
# EMBER_ONLY=NONE,ALL runs only these; EMBER_SECONDS=5 for longer ones.
# The phone must be unlocked. Build the APK first, with the assets of runMoodChecks:
# ./gradlew.bat :tools:asset-tools:bakeMoodCheck :demos:demo-shaders:desktop:runMoodChecks -q
# cp -r demos/demo-shaders/desktop/build/mood-check/* demos/spike-s3-14/core/assets/, with the pictures of models/temple beside
# them: Android opens no path with ../
# ./gradlew.bat :demos:spike-s3-14:android:assembleRelease -q
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1
[ $# -gt 0 ] && export ANDROID_SERIAL=$1
minutes=${2:-0}
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
package=dev.ember3d.spike.s314
files=/sdcard/Android/data/$package/files
"$adb" install -r "$(cygpath -wa demos/spike-s3-14/android/build/outputs/apk/release/android-release.apk)" < /dev/null | tail -1
"$adb" shell am force-stop $package < /dev/null
"$adb" shell rm -f $files/results.txt < /dev/null
"$adb" shell am start -n $package/.android.AndroidLauncher --ez engine true --ez shots $([ "$minutes" = 0 ] && echo true || echo false) \
    --ef seconds "${EMBER_SECONDS:-2}" --ei minutes "$minutes" ${EMBER_ONLY:+--es only "'$EMBER_ONLY'"} < /dev/null > /dev/null
mkdir -p build/phone-mood
seen=build/phone-mood-pictures.txt
if [ "$minutes" != 0 ]; then   # when each picture reached the display
    sleep 4
    "$adb" shell "while pidof $package > /dev/null; do
        layer=\$(dumpsys SurfaceFlinger --list | grep 'SurfaceView.*$package.*BLAST' | tail -1)
        dumpsys SurfaceFlinger --latency \"\$layer\"; sleep 1; done" < /dev/null > $seen &
fi
lines=""
for _ in $(seq 1 $((minutes > 0 ? 40 + minutes * 13 : 60))); do
    sleep 5
    lines=$("$adb" shell cat $files/results.txt < /dev/null 2> /dev/null | tr -d '\r' || true)
    case "$lines" in *done*) break ;; esac
    if ! "$adb" shell dumpsys window < /dev/null | grep mCurrentFocus | grep -q $package; then
        echo "The spike is not in front (phone locked, or it stopped). What it wrote so far:"
        break
    fi
done
echo "$lines" | tee build/phone-mood-engine$minutes.txt
"$adb" shell dumpsys battery < /dev/null | grep temperature
if [ "$minutes" = 0 ]; then
    for name in $("$adb" shell ls $files < /dev/null | tr -d '\r' | grep '^engine-'); do
        "$adb" pull $files/$name "$(cygpath -wa build/phone-mood)" < /dev/null > /dev/null 2>&1 || true
    done
fi
"$adb" shell am force-stop $package < /dev/null
wait || true
if [ "$minutes" != 0 ]; then
    python tools/dev-scripts/phone_budgets.py $seen one <<< "$lines"
fi
