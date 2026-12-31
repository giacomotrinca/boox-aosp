#!/usr/bin/env bash
# Mihon for paper: takes the sources of Mihon, applies our changes, builds and, if asked, installs.
# It needs JDK 21 (JAVA_HOME) and the Android SDK (ANDROID_HOME).
# usage: build.sh [--install]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); src=$here/out/src; tag=v0.21.3
if [ ! -d "$src" ]; then
  git clone --depth 1 --branch "$tag" https://github.com/mihonapp/mihon "$src"
  git -C "$src" apply --whitespace=nowarn "$here/mihon.patch"
  # The reader: its files are only named, so that the patch does not carry all their lines
  (cd "$src" && xargs -d '\n' rm -- < "$here/removed.txt")
  mkdir -p "$src/presentation-core/src/main/res/font"
  cp "$here"/../packages/apps/BooxUi/res/font/atkinson.ttf "$src/presentation-core/src/main/res/font/"
fi
cd "$src"
./gradlew --console=plain :app:assembleFoss
apk=$src/app/build/outputs/apk/foss/app-arm64-v8a-foss.apk
echo "$apk"
if [ "${1:-}" = --install ]; then adb install -r "$apk"; fi
