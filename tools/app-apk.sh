#!/usr/bin/env bash
# Builds one of our Java apps without "m" (a few seconds) and installs it on the running build.
# Needs a JDK and the Android SDK; the AOSP tree (AOSP_ROOT) only for the platform key.
# usage: app-apk.sh [BooxHome|BooxVoice|BooxWeb]
set -euo pipefail
. "$(dirname "$0")/common.sh"
running_aosp
N=${1:-BooxHome}; S=$REPO_ROOT/packages/apps/$N; U=$REPO_ROOT/packages/apps/BooxUi
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
B=$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1); P=$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)
[ -x "$B/aapt2" ] && [ -f "$P" ] || die "no build-tools or platform in $SDK, set ANDROID_HOME"
K=$AOSP_ROOT/build/make/target/product/security/platform   # the public AOSP test key, as in the image
[ "$N" != BooxWeb ] || K=$AOSP_ROOT/build/make/target/product/security/testkey   # opens pages of strangers: no right of the system
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
"$B/aapt2" compile --dir "$U/res" -o "$W/ui.zip"
"$B/aapt2" compile --dir "$S/res" -o "$W/res.zip"
"$B/aapt2" link -I "$P" --manifest "$S/AndroidManifest.xml" --min-sdk-version 30 --target-sdk-version 30 \
  --auto-add-overlay --extra-packages org.booxaosp.ui --java "$W/gen" -o "$W/a.apk" "$W/ui.zip" "$W/res.zip"
mkdir "$W/cls"
find "$S/src" "$U/src" "$W/gen" -name '*.java' -print0 | xargs -0 javac -nowarn -Xlint:-options -source 8 -target 8 -cp "$P" -d "$W/cls" 2> >(grep -v '^Note:' >&2)
find "$W/cls" -name '*.class' -print0 | xargs -0 "$B/d8" --min-api 30 --lib "$P" --output "$W"
(cd "$W" && zip -q a.apk classes.dex)
# Native libraries and speech models, if the app has them (see its build.sh); not compressed
if [ -d "$S/out/apk" ]; then (cd "$S/out/apk" && zip -q0r "$W/a.apk" .); fi
"$B/zipalign" -f -p 4 "$W/a.apk" "$W/b.apk"
"$B/apksigner" sign --key "$K.pk8" --cert "$K.x509.pem" --out "$W/$N.apk" "$W/b.apk"
adb install --no-incremental -r -g "$W/$N.apk" | tail -1
if [ "$N" = BooxHome ]; then adb shell cmd package set-home-activity org.booxaosp.home/.HomeActivity; fi
