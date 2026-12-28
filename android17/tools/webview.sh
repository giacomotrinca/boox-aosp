#!/usr/bin/env bash
# Takes only the arm64 WebView of this release: the whole project weighs more than 34 GB.
set -euo pipefail
. "$(dirname "$0")/common.sh"
V=${1:-149.0.7827.5}; B=android17-qpr2-release; D=$AOSP_ROOT/external/chromium-webview
[ -d "$D/.git" ] || git clone -q --depth=1 --filter=blob:none --no-checkout -b $B https://android.googlesource.com/platform/external/chromium-webview "$D"
cd "$D"
git sparse-checkout set --no-cone '/*' '!/*/*/' "/$V/arm64/" '/prebuilt/METADATA'
git checkout -q $B
ls -la "$V/arm64"
