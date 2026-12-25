#!/usr/bin/env bash
# Measures on a phone what each part of the dark mood costs (I3-1730, F3-167 step 1): spike S3-14 draws a level by night
# seen from above, switches the parts on one by one, three rounds, and says what fits. About four minutes.
# The numbers go to build/phone-mood.txt, a picture of each part to build/phone-mood/.
# Usage: tools/dev-scripts/phone-mood.sh [device]   (default: $ANDROID_SERIAL, or the only one attached)
# The phone must be unlocked and cool. Build the release APK first:
# ./gradlew.bat :demos:spike-s3-14:android:assembleRelease -q
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1
[ $# -gt 0 ] && export ANDROID_SERIAL=$1
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties | sed 's/\\:/:/; s/\\\\/\//g')}
adb="$sdk/platform-tools/adb.exe"
package=dev.ember3d.spike.s314
files=/sdcard/Android/data/$package/files
apk=demos/spike-s3-14/android/build/outputs/apk/release/android-release.apk
"$adb" install -r "$(cygpath -wa "$apk")" < /dev/null | tail -1
"$adb" shell am force-stop $package < /dev/null
"$adb" shell rm -f $files/results.txt < /dev/null
"$adb" shell am start -n $package/.android.AndroidLauncher --ez shots true --ef seconds 6 < /dev/null > /dev/null
mkdir -p build/phone-mood
lines=""
for _ in $(seq 1 90); do
    sleep 5
    lines=$("$adb" shell cat $files/results.txt < /dev/null 2> /dev/null | tr -d '\r' || true)
    case "$lines" in *done*) break ;; esac
    if ! "$adb" shell dumpsys window < /dev/null | grep mCurrentFocus | grep -q $package; then
        echo "The spike is not in front (phone locked, or it stopped). What it wrote so far:"
        break
    fi
done
echo "$lines" | tee build/phone-mood.txt
for part in BASE TONE TABLE FOG FOG_STEPS BRIGHT LISTS LAMP_SHADOW SKY TOGETHER; do
    "$adb" pull $files/mood-$part.png "$(cygpath -wa build/phone-mood)" < /dev/null > /dev/null 2>&1 || true
done
"$adb" shell am force-stop $package < /dev/null
