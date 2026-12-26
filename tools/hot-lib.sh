#!/usr/bin/env bash
# Tries built native libraries on the running build, until the next reboot. Restarts the Android UI.
# Usage: hot-lib.sh libsurfaceflinger [libinputreader ...]
set -eu
. "$(dirname "$0")/common.sh"
running_aosp
for l in "$@"; do
  adb push "$PRODUCT_OUT/system/lib64/$l.so" "/data/local/tmp/$l.new" >/dev/null
  adb shell "F=/data/local/tmp/$l.\$(date +%s); mv /data/local/tmp/$l.new \$F; chmod 644 \$F; chown root:root \$F
    chcon u:object_r:system_lib_file:s0 \$F; nsenter -t 1 -m -- mount --bind \$F /system/lib64/$l.so"
done
# The vendor composer must restart too, or a phantom second display stays and the panel redraws forever.
adb shell 'setprop sys.boot_completed 0; stop; sleep 1; setprop ctl.restart vendor.qti.hardware.display.composer; sleep 3; start'
for _ in $(seq 20); do
  sleep 2; [ "$(timeout 3 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && { echo ready; exit 0; }
done
die "not ready"
