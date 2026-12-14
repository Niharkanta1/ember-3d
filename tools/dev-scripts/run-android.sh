#!/usr/bin/env bash
# Installs a module's debug APK on a device, starts it, waits, and pulls a screenshot.
# Usage: tools/dev-scripts/run-android.sh <apk> <package/activity> <seconds> <out.png> [device] [am start extras...]
#   device: an adb serial (default: $ANDROID_SERIAL) or "emulator", which boots the ember-api23 AVD with
#   -no-snapshot for this run and shuts it down afterwards.
#   e.g. tools/dev-scripts/run-android.sh demos/spike-s3-08/android/build/outputs/apk/debug/android-debug.apk \
#        dev.ember3d.spike.s308/dev.ember3d.spike.s308.android.AndroidLauncher 16 build/phone.png "" --ez noCulling true
# Build the APK first: ./gradlew.bat :<module>:android:assembleDebug -q
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir -p build
apk=$1 activity=$2 seconds=$3 out=$4 device=${5:-}; shift $(( $# < 5 ? $# : 5 ))
export MSYS_NO_PATHCONV=1
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
emulator=""
if [ "$device" = emulator ]; then
    "$sdk/emulator/emulator.exe" -avd ember-api23 -gpu host -feature GLESDynamicVersion -no-snapshot -no-audio \
        -port 5554 > build/emulator.log 2>&1 &
    emulator=1
    export ANDROID_SERIAL=emulator-5554
    sleep 5
    for _ in $(seq 1 120); do
        [ "$("$adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
        sleep 2
    done
    sleep 8
elif [ -n "$device" ]; then
    export ANDROID_SERIAL=$device
fi
package=${activity%%/*}
if ! "$adb" install -r "$(cygpath -wa "$apk")" | tail -1 | grep -q Success; then
    "$adb" uninstall "$package" > /dev/null 2>&1 || true   # e.g. INSUFFICIENT_STORAGE on the emulator
    "$adb" install "$(cygpath -wa "$apk")" | tail -1
fi
"$adb" shell am force-stop "$package"
"$adb" shell am start -W "$@" -n "$activity" | tail -1
sleep "$seconds"
"$adb" shell screencap -p /sdcard/ember-shot.png
"$adb" pull /sdcard/ember-shot.png "$(cygpath -wa "$out")" | tail -1
"$adb" shell am force-stop "$package"
if [ -n "$emulator" ]; then "$adb" emu kill; fi
