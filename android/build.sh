#!/usr/bin/env bash
# Build Keren's Android app in WSL (the same way as yossishani/android-app/build.sh).
#   ./android/build.sh                debug APK   → android/dist/keren-debug.apk   (its own app: com.kerenarbel.app.debug)
#   ./android/build.sh install        debug build + install on the phone (Windows adb.exe, phone paired over Wi-Fi)
#   ./android/build.sh release        release APK (needs keystore.properties) → android/dist/keren-release.apk
#   ./android/build.sh test           the JVM tests
# KEREN_API_URL=http://10.0.2.2:8095/api/v1/ ./android/build.sh   → the local Docker API, for the emulator.
# Gradle runs on WSL's own disk (~/build/keren-android): on /mnt/c it is several times slower.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${KEREN_WORK:-$HOME/build/keren-android}"
# one Gradle at a time on this PC (shared with the ICS app's build): two compiles at once run out of memory
mkdir -p "$HOME/build"; exec 9>"$HOME/build/.ics-build.lock"; flock 9
export JAVA_HOME="$(ls -d "$HOME"/opt/jdk-21* | head -1)"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$PATH"
ADB="${ADB:-/mnt/c/Users/yossi/AppData/Local/Android/Sdk/platform-tools/adb.exe}"

mode="${1:-debug}"
mkdir -p "$WORK" "$HERE/dist"
rsync -a --delete --exclude=build/ --exclude=.gradle/ --exclude=dist/ --exclude=local.properties "$HERE/" "$WORK/"
echo "sdk.dir=$ANDROID_HOME" > "$WORK/local.properties"
cd "$WORK"
if [[ ! -f ./gradlew ]]; then
  "$(ls -d "$HOME"/opt/gradle-*/ | tail -1)bin/gradle" --no-daemon -q wrapper --gradle-version 9.9.3
fi
chmod +x ./gradlew

case "$mode" in
  test)
    ./gradlew --no-daemon -q testDebugUnitTest || { echo "tests failed: $WORK/app/build/reports/tests/testDebugUnitTest/index.html"; exit 1; }
    echo "tests passed"; exit 0 ;;
  release)
    ./gradlew --no-daemon -q assembleRelease
    cp app/build/outputs/apk/release/app-release.apk "$HERE/dist/keren-release.apk"
    APK="$HERE/dist/keren-release.apk" ;;
  *)
    ./gradlew --no-daemon -q assembleDebug
    cp app/build/outputs/apk/debug/app-debug.apk "$HERE/dist/keren-debug.apk"
    APK="$HERE/dist/keren-debug.apk" ;;
esac
echo "$APK"
if [[ "$mode" == install ]]; then
  "$ADB" install -r "$(wslpath -w "$APK")"
fi
