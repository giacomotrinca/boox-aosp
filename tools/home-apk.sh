#!/usr/bin/env bash
# Builds BooxHome without "m" (a few seconds) and installs it on the running build.
set -euo pipefail
. "$(dirname "$0")/common.sh"
running_aosp
T=$AOSP_ROOT; S=${BOOXHOME_SRC:-$REPO_ROOT/packages/apps/BooxHome}; W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
J=$T/prebuilts/jdk/jdk11/linux-x86/bin; A=$T/prebuilts/sdk/tools/linux/bin/aapt2
SDK=$T/prebuilts/sdk/30/public/android.jar; H=$T/out/soong/host/linux-x86
"$A" compile --dir "$S/res" -o "$W/res.zip"
"$A" link -I "$SDK" --manifest "$S/AndroidManifest.xml" --min-sdk-version 30 --target-sdk-version 30 \
  --java "$W/gen" -o "$W/a.apk" "$W/res.zip"
mkdir "$W/cls"
find "$S/src" "$W/gen" -name '*.java' -print0 | xargs -0 "$J/javac" -nowarn --release 8 -cp "$SDK" -d "$W/cls"
find "$W/cls" -name '*.class' -print0 | xargs -0 "$J/java" -cp "$T/prebuilts/r8/r8.jar" \
  com.android.tools.r8.D8 --min-api 30 --lib "$SDK" --output "$W"
(cd "$W" && zip -q a.apk classes.dex)
"$H/bin/zipalign" -f 4 "$W/a.apk" "$W/b.apk"
K=$T/build/make/target/product/security/platform   # the public AOSP test key, as in the image
"$J/java" -Djava.library.path="$H/lib64" -jar "$H/framework/apksigner.jar" sign \
  --key $K.pk8 --cert $K.x509.pem --out "$W/BooxHome.apk" "$W/b.apk"
adb install --no-incremental -r -g "$W/BooxHome.apk" | tail -1
adb shell cmd package set-home-activity org.booxaosp.home/.HomeActivity
