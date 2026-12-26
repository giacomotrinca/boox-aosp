#!/usr/bin/env bash
# Maintainers: writes the changes made in the AOSP tree back to this repository.
set -euo pipefail
. "$(dirname "$0")/common.sh"
for p in build/make build/soong frameworks/base frameworks/native packages/apps/Launcher3 packages/inputmethods/LatinIME \
         system/core system/sepolicy system/vold; do
  mkdir -p "$REPO_ROOT/patches/$(dirname "$p")"
  git -C "$AOSP_ROOT/$p" add -AN .                       # so that new files show up in the diff
  git -C "$AOSP_ROOT/$p" diff --no-ext-diff --binary -- . ':!java/res/font' > "$REPO_ROOT/patches/$p.patch"
  git -C "$AOSP_ROOT/$p" reset -q
done
rsync -a --delete --exclude private/ "$AOSP_ROOT/device/onyx/maxlumi2/" "$REPO_ROOT/device/onyx/maxlumi2/"
for a in BooxHome BooxUi; do rsync -a --delete "$AOSP_ROOT/packages/apps/$a/" "$REPO_ROOT/packages/apps/$a/"; done
