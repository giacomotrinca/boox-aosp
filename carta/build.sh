#!/usr/bin/env bash
# Builds Carta and signs it with the key of the system: only so it may read the pen by itself (see isPenReader in
# ProcessList) and write the ink while it moves. Needs a JDK, the Android SDK and the AOSP tree (AOSP_ROOT) for the key.
# usage: build.sh [--install]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); cd "$here"
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}; B=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
K=${PLATFORM_KEY:-${AOSP_ROOT:?set it to the Android 17 tree}/build/make/target/product/security/platform}
./gradlew -q :app:testDebugUnitTest :app:assembleRelease
mkdir -p build; out=$here/build/Carta.apk
"$B/zipalign" -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk "$out"
"$B/apksigner" sign --v4-signing-enabled false --key "$K.pk8" --cert "$K.x509.pem" "$out"
echo "$out"
if [ "${1:-}" = --install ]; then adb install -r "$out"; fi
