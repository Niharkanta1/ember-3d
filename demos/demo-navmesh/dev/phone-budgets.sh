#!/usr/bin/env bash
# F3-101's phone budget runs of demo-navmesh (I3-1060): installs the profile build (release code with the overlay),
# plays the scripted runs and keeps each round's lines in documents/specs/F3-101-runs/.
#   rounds (3 by default) of: tower, crowd of 24, crowd of 50 (2 minutes each), ground.
# Usage (Git Bash, phone unlocked with the screen on, connected by USB):
#   ./gradlew.bat -q :demos:demo-navmesh:android:assembleProfile
#   & "C:\Program Files\Git\bin\bash.exe" demos/demo-navmesh/dev/phone-budgets.sh
# The second is for PowerShell, whose bash is WSL's; in Git Bash:
#   demos/demo-navmesh/dev/phone-budgets.sh [rounds] [adb serial]
#   ONLY="crowd-50 ground" demos/demo-navmesh/dev/phone-budgets.sh 1   # some runs only
#   OUT=documents/specs/F3-174-runs/before APK=build/before.apk ...   # another folder for the lines, another APK
#   PLAN_EVERY=1 ...   # in how many steps an agent of a crowd plans once (F3-174); the app's own is 3
# A run's lines are read from the app's own files folder (budget-runs.txt), or from logcat when that is empty.
set -euo pipefail
cd "$(dirname "$0")/../../.."
rounds=${1:-3}
[ -n "${2:-}" ] && export ANDROID_SERIAL=$2
export MSYS_NO_PATHCONV=1
sdk=${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}
adb="$sdk/platform-tools/adb.exe"
apk=${APK:-demos/demo-navmesh/android/build/outputs/apk/profile/android-profile.apk}
pkg=dev.ember3d.demo.navmesh
activity=$pkg/.android.AndroidLauncher
remote=/sdcard/Android/data/$pkg/files/budget-runs.txt
out=${OUT:-documents/specs/F3-101-runs}
mkdir -p "$out" build
[ -f "$apk" ] || { echo "Build the profile APK first (see above)"; exit 1; }
"$adb" install -r "$(cygpath -wa "$apk")" | tail -1

run_one() {   # name (scene, or crowd-<agents>) round
    local scene=${1%%-*} agents=50 name="$1-r$2" wait=210 waited=0
    case $1 in *-*) agents=${1##*-} ;; esac
    echo "== $name (at most ${wait} s)"
    "$adb" shell am force-stop $pkg
    "$adb" shell rm -f "$remote" > /dev/null 2>&1 || true
    "$adb" logcat -c
    "$adb" shell am start -W --es run "$scene" --ei agents "$agents" ${PLAN_EVERY:+--ei planEvery $PLAN_EVERY} --ez exit true -n $activity | tail -1
    while [ $waited -lt $wait ]; do
        sleep 10; waited=$(( waited + 10 ))
        if "$adb" shell cat "$remote" 2>/dev/null | grep -q "budgets (the phone's)"; then break; fi
        if ! "$adb" shell pidof $pkg > /dev/null 2>&1; then break; fi
    done
    "$adb" shell cat "$remote" 2>/dev/null | tr -d '\r' > "$out/$name.txt" || true
    if [ ! -s "$out/$name.txt" ]; then
        "$adb" logcat -d | tr -d '\r' | grep -E "budget" > "$out/$name.txt" || true
    fi
    if [ ! -s "$out/$name.txt" ]; then
        echo "no lines from $name (screenshot in build/$name.png)"
        rm -f "$out/$name.txt"
        "$adb" shell screencap -p /sdcard/ember-shot.png
        "$adb" pull /sdcard/ember-shot.png "$(cygpath -wa "build/$name.png")" | tail -1
    else
        cat "$out/$name.txt"
    fi
    "$adb" shell am force-stop $pkg
}

for round in $(seq 1 "$rounds"); do
    for name in ${ONLY:-tower crowd-24 crowd-50 ground}; do run_one "$name" "$round"; done
done
echo "Lines in $out/"
