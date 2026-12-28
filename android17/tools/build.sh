#!/usr/bin/env bash
# Builds the image, or only the modules named. JOBS=16 changes how many jobs run together.
set -uo pipefail
. "$(dirname "$0")/common.sh"
cd "$AOSP_ROOT" || exit 1
set +u; source build/envsetup.sh >/dev/null 2>&1; lunch aosp_maxlumi2 cp4a userdebug >/dev/null || exit 2
export ALLOW_MISSING_DEPENDENCIES=true   # kernels and disks of virtual machines, not needed here
export SOONG_INCREMENTAL_ANALYSIS=false
export MKE2FS_CONFIG=$AOSP_ROOT/external/e2fsprogs/misc/mke2fs.conf
nice -n 10 build/soong/soong_ui.bash --make-mode -j"${JOBS:-12}" "$@"
