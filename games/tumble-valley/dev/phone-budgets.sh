#!/usr/bin/env bash
# F3-094's phone budget runs of Tumble Valley (I3-980): installs the profile build (release code with the overlay),
# runs each scripted run with seed 7 and keeps each round's lines in documents/specs/F3-094-runs/.
#   rounds of walk, fights, boss and still at MEDIUM (3 by default), then each once at LOW and HIGH, then the fights
#   for 10 minutes at MEDIUM for the memory budget.
# Usage (Git Bash, phone unlocked with the screen on, connected by USB):
#   ./gradlew.bat -q :games:tumble-valley:android:assembleProfile
#   & "C:\Program Files\Git\bin\bash.exe" games/tumble-valley/dev/phone-budgets.sh   # from PowerShell, whose bash is WSL's
#   games/tumble-valley/dev/phone-budgets.sh [rounds] [adb serial]
#   ONLY="walk boss" games/tumble-valley/dev/phone-budgets.sh 1   # some runs only, no LOW/HIGH or soak
# A run's lines are read from the app's own files folder (budget-runs.txt), or from logcat when that is empty.
set -euo pipefail
cd "$(dirname "$0")/../../.."
rounds=${1:-3}
[ -n "${2:-}" ] && export ANDROID_SERIAL=$2
export MSYS_NO_PATHCONV=1
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
apk=games/tumble-valley/android/build/outputs/apk/profile/android-profile.apk
pkg=dev.ember3d.games.tumble
activity=$pkg/.android.AndroidLauncher
remote=/sdcard/Android/data/$pkg/files/budget-runs.txt
out=documents/specs/F3-094-runs
mkdir -p "$out" build
[ -f "$apk" ] || { echo "Build the profile APK first: ./gradlew.bat -q :games:tumble-valley:android:assembleProfile"; exit 1; }
"$adb" install -r "$(cygpath -wa "$apk")" | tail -1

limit() {   # seconds a run may take, loading included
    case $1 in walk) echo 300 ;; fights) echo 420 ;; boss) echo 420 ;; still) echo 240 ;; esac
}

run_one() {   # kind level round [minutes]
    local kind=$1 level=$2 round=$3 minutes=${4:-0}
    local name="$kind-$level-r$round"
    [ "$minutes" != 0 ] && name="$kind-$level-${minutes}min"
    local wait=$(( $(limit "$kind") + minutes * 60 ))
    echo "== $name (at most ${wait} s)"
    "$adb" shell am force-stop $pkg
    "$adb" shell rm -f "$remote" > /dev/null 2>&1 || true
    "$adb" logcat -c
    "$adb" shell am start -W --el seed 7 --es run "$kind" --es level "$level" --ef minutes "$minutes" --ez exit true \
        -n $activity | tail -1
    local waited=0
    while [ $waited -lt $wait ]; do
        sleep 10; waited=$(( waited + 10 ))
        if "$adb" shell cat "$remote" 2>/dev/null | grep -q "budgets (MEDIUM"; then break; fi
        if ! "$adb" shell pidof $pkg > /dev/null 2>&1; then break; fi
    done
    "$adb" shell cat "$remote" 2>/dev/null | tr -d '\r' > "$out/$name.txt" || true
    if [ ! -s "$out/$name.txt" ]; then
        "$adb" logcat -d | tr -d '\r' | grep -E "\[(budget|valley|walk)\]|budget|Valley of seed" > "$out/$name.txt" || true
    fi
    if [ ! -s "$out/$name.txt" ]; then
        echo "no lines from $name (screenshot in build/$name.png)"
        "$adb" shell screencap -p /sdcard/ember-shot.png
        "$adb" pull /sdcard/ember-shot.png "$(cygpath -wa "build/$name.png")" | tail -1
    else
        head -1 "$out/$name.txt"; grep "budgets (MEDIUM" "$out/$name.txt" || echo "(the run did not end in ${wait} s)"
    fi
    "$adb" shell am force-stop $pkg
}

kinds=${ONLY:-"walk fights boss still"}
for round in $(seq 1 "$rounds"); do
    for kind in $kinds; do run_one "$kind" MEDIUM "$round"; done
done
if [ -z "${ONLY:-}" ]; then
    for level in LOW HIGH; do
        for kind in $kinds; do run_one "$kind" "$level" 1; done
    done
    run_one fights MEDIUM 1 10
fi
echo "Lines in $out/"
