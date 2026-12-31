#!/usr/bin/env bash
# Builds the image, or only the modules named. JOBS=16 changes how many jobs run together.
# RELEASE=1 leaves out what is of who builds: adb keys and private/local.mk.
set -uo pipefail
. "$(dirname "$0")/common.sh"
cd "$AOSP_ROOT" || exit 1
[ "${RELEASE:-}" = 1 ] && export MAXLUMI2_RELEASE=true
set +u; source build/envsetup.sh >/dev/null 2>&1; lunch aosp_maxlumi2 cp4a userdebug >/dev/null || exit 2
export BUILD_USERNAME=boox BUILD_HOSTNAME=localhost   # they are written in the image
export ALLOW_MISSING_DEPENDENCIES=true   # kernels and disks of virtual machines, not needed here
export SOONG_INCREMENTAL_ANALYSIS=false
export MKE2FS_CONFIG=$AOSP_ROOT/external/e2fsprogs/misc/mke2fs.conf
nice -n 10 build/soong/soong_ui.bash --make-mode -j"${JOBS:-12}" "$@"
