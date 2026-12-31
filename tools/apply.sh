#!/usr/bin/env bash
# Applies the patches to a clean android-11.0.0_r48 tree and copies the device folder and the home app.
# Nothing is touched unless every patch applies.
set -euo pipefail
. "$(dirname "$0")/common.sh"
cd "$REPO_ROOT/patches"
mapfile -t patches < <(find . -name '*.patch' | sed 's|^\./||' | sort)
for f in "${patches[@]}"; do
  git -C "$AOSP_ROOT/${f%.patch}" apply --check "$PWD/$f" || die "$f does not apply: is the tree clean and at android-11.0.0_r48?"
done
for f in "${patches[@]}"; do
  git -C "$AOSP_ROOT/${f%.patch}" apply --whitespace=nowarn "$PWD/$f"
  echo "patched ${f%.patch}"
done
mkdir -p "$AOSP_ROOT/device/onyx" "$AOSP_ROOT/packages/apps"
cp -r "$REPO_ROOT/device/onyx/maxlumi2" "$AOSP_ROOT/device/onyx/"
cp -r "$REPO_ROOT/packages/apps/BooxHome" "$REPO_ROOT/packages/apps/BooxUi" "$AOSP_ROOT/packages/apps/"
# The keyboard writes with the same type
mkdir -p "$AOSP_ROOT/packages/inputmethods/LatinIME/java/res/font"
cp "$REPO_ROOT/packages/apps/BooxUi/res/font/atkinson.ttf" "$AOSP_ROOT/packages/inputmethods/LatinIME/java/res/font/sofia.ttf" # the name that its patch uses
echo "copied device/onyx/maxlumi2, packages/apps/BooxHome and BooxUi"
