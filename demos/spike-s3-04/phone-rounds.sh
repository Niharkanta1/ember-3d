#!/usr/bin/env bash
# Spike S3-04 on the phone (throwaway): installs the release build, runs the whole spike (about 3 minutes a round:
# building, queries, the tile cache, saving, then three crowd runs) and keeps each round's lines in
# documents/spikes/S3-04-runs/.
# Usage (Git Bash, phone unlocked with the screen on, connected by USB; the app must stay in front):
#   ./gradlew.bat -q :demos:spike-s3-04:android:assembleRelease
#   demos/spike-s3-04/phone-rounds.sh [rounds] [adb serial]
set -euo pipefail
cd "$(dirname "$0")/../.."
rounds=${1:-3}
[ -n "${2:-}" ] && export ANDROID_SERIAL=$2
export MSYS_NO_PATHCONV=1
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
apk=demos/spike-s3-04/android/build/outputs/apk/release/android-release.apk
pkg=dev.ember3d.spike.s304
remote=/sdcard/Android/data/$pkg/files/results.txt
out=documents/spikes/S3-04-runs
mkdir -p "$out"
[ -f "$apk" ] || { echo "Build the APK first: ./gradlew.bat -q :demos:spike-s3-04:android:assembleRelease"; exit 1; }
"$adb" install -r "$(cygpath -wa "$apk")" | tail -1
for round in $(seq 1 "$rounds"); do
    echo "== round $round (at most 8 minutes)"
    "$adb" shell am force-stop $pkg
    "$adb" shell rm -f "$remote" > /dev/null 2>&1 || true
    "$adb" shell am start -W -n $pkg/.android.AndroidLauncher | tail -1
    waited=0
    while [ $waited -lt 480 ]; do
        sleep 10; waited=$(( waited + 10 ))
        if "$adb" shell cat "$remote" 2>/dev/null | grep -q "^Done"; then break; fi
        if ! "$adb" shell pidof $pkg > /dev/null 2>&1; then echo "the app stopped"; break; fi
    done
    "$adb" shell cat "$remote" 2>/dev/null | tr -d '\r' > "$out/round-$round.txt" || true
    head -1 "$out/round-$round.txt" || true
    grep -q "^Done" "$out/round-$round.txt" || echo "(round $round did not finish; see $out/round-$round.txt)"
    "$adb" shell am force-stop $pkg
done
