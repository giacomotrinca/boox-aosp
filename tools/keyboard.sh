#!/usr/bin/env bash
# Installs the keyboard of the tree ("m LatinIME" first) on the running build. The image keeps its native library
# apart, in lib64: as an update the application needs it inside.
# usage: keyboard.sh
set -euo pipefail
. "$(dirname "$0")/common.sh"
running_aosp
T=$AOSP_ROOT; P=$(ls -d "$T"/out/target/product/*/system/product | head -1); H=$T/out/soong/host/linux-x86
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
mkdir -p "$W/lib/arm64-v8a"
cp "$P/lib64/libjni_latinime.so" "$W/lib/arm64-v8a/"
cp "$P/app/LatinIME/LatinIME.apk" "$W/a.apk"
(cd "$W" && zip -q0r a.apk lib)
"$H/bin/zipalign" -f -p 4 "$W/a.apk" "$W/b.apk"
K=$T/build/make/target/product/security/shared   # the public AOSP test key, as in the image
"$T/prebuilts/jdk/jdk11/linux-x86/bin/java" -Djava.library.path="$H/lib64" -jar "$H/framework/apksigner.jar" sign \
  --key $K.pk8 --cert $K.x509.pem --out "$W/LatinIME.apk" "$W/b.apk"
adb install --no-incremental -r -g "$W/LatinIME.apk" | tail -1
