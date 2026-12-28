#!/usr/bin/env bash
# Checks the built image and copies it to the tablet, which must be running the stock system.
# Does NOT install it and does NOT reboot. Then: ../../tools/dsu-install.sh SIZE
set -euo pipefail
. "$(dirname "$0")/common.sh"
I=$PRODUCT_OUT/system.img; W=${WORK_DIR:-$AOSP_ROOT/out/dsu}; mkdir -p "$W"; GZ=$W/system.raw.gz; DST=/sdcard/Download/system.raw.gz
if adb shell getprop ro.build.flavor | grep -q aosp; then die "the tablet is running this build, reboot it to the stock system first"; fi
q() { debugfs -R "$1" "$I" 2>/dev/null; }
q 'cat /waveform/eink_waveform.wbf' | cmp - "$AOSP_ROOT/device/onyx/maxlumi2/private/eink_waveform.wbf"
q 'ea_get /waveform/eink_waveform.wbf security.selinux' | grep -a rootfs >/dev/null
# With this folder in the image the vendor fstab would mount, writable, a real partition of the tablet.
if q 'ls -p /' | grep '/onyxconfig/' >/dev/null; then die "/onyxconfig is in the image"; fi
e2fsck -fn "$I" >/dev/null
echo "image content: ok"
gzip -1 -c "$I" > "$GZ"
adb push "$GZ" "$DST" >/dev/null
a=$(sha256sum <"$GZ"); b=$(adb shell "sha256sum <$DST" | tr -d '\r')
[ "${a%% *}" = "${b%% *}" ] || die "the copy on the tablet differs"
echo "copy on the tablet: identical"
echo "SIZE=$(stat -c %s "$I")"
