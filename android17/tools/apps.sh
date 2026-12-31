#!/usr/bin/env bash
# Puts our apps that are not built with the image where aosp_maxlumi2.mk looks for them, so that they are there from
# the first start. Build them first: carta/build.sh, mihon/build.sh and tools/app-apk.sh BooxVoice, which installs it
# on the tablet: from there it is taken.
set -euo pipefail
. "$(dirname "$0")/common.sh"
D=$HERE/device/onyx/maxlumi2/apps
cp "$REPO_ROOT/carta/build/Carta.apk" "$D/Carta.apk"
cp "$REPO_ROOT/mihon/out/src/app/build/outputs/apk/foss/app-arm64-v8a-foss.apk" "$D/BooxManga.apk"
[ -s "$D/BooxVoice.apk" ] || adb pull "$(adb shell pm path org.booxaosp.voice | tr -d '\r' | sed 's/package://')" "$D/BooxVoice.apk"
