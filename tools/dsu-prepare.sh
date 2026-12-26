#!/usr/bin/env bash
# Checks the built image and copies it to the tablet. Does NOT install it and does NOT reboot.
set -euo pipefail
. "$(dirname "$0")/common.sh"
running_stock
IMG=${1:-$PRODUCT_OUT/system.img}
W=${WORK_DIR:-$AOSP_ROOT/out/dsu}; mkdir -p "$W"
RAW=$W/system.raw GZ=$W/system.raw.gz DST=/sdcard/Download/system.raw.gz
"$AOSP_ROOT/out/host/linux-x86/bin/simg2img" "$IMG" "$RAW"
q() { debugfs -R "$1" "$RAW" 2>/dev/null; }
q 'cat /waveform/eink_waveform.wbf' | cmp - "$AOSP_ROOT/device/onyx/maxlumi2/private/eink_waveform.wbf"
q 'ea_get /waveform/eink_waveform.wbf security.selinux' | grep -a rootfs >/dev/null
q 'cat /system/lib64/libsurfaceflinger.so' | strings | grep debug.boox.epdc.mode >/dev/null
# With this folder in the image the vendor fstab would mount, writable, a real partition of the tablet.
if q 'ls -p /' | grep '/onyxconfig/' >/dev/null; then die "/onyxconfig is in the image"; fi
e2fsck -fn "$RAW" >/dev/null
echo "image content: ok"
pigz -kf "$RAW" 2>/dev/null || gzip -1kf "$RAW"
adb push "$GZ" "$DST" >/dev/null
a=$(sha256sum <"$GZ"); b=$(adb shell "sha256sum <$DST" | tr -d '\r')
[ "${a%% *}" = "${b%% *}" ] || die "the copy on the tablet differs"
echo "copy on the tablet: identical"
echo "SIZE=$(stat -c %s "$RAW")"
