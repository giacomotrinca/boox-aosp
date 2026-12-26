#!/usr/bin/env bash
# Tries built native libraries on the running build, until the next reboot. Restarts the Android UI.
# Usage: hot-lib.sh libsurfaceflinger [libinputreader ...] [services]
# "services" is the Java side of system_server, with its precompiled code.
set -eu
. "$(dirname "$0")/common.sh"
running_aosp
put() { # path under /system
  local n; n="$(basename "$1")"
  adb push "$PRODUCT_OUT/system/$1" "/data/local/tmp/$n.new" >/dev/null
  adb shell "F=/data/local/tmp/$n.\$(date +%s); mv /data/local/tmp/$n.new \$F; chmod 644 \$F; chown root:root \$F
    chcon \$(stat -c %C /system/$1) \$F; nsenter -t 1 -m -- mount --bind \$F /system/$1"
}
for l in "$@"; do
  if [ "$l" = services ]; then
    put framework/services.jar
    for e in odex vdex art; do put "framework/oat/arm64/services.$e"; done
  else
    put "lib64/$l.so"
  fi
done
# The vendor composer must restart too, or a phantom second display stays and the panel redraws forever.
adb shell 'setprop sys.boot_completed 0; stop; sleep 1; setprop ctl.restart vendor.qti.hardware.display.composer; sleep 3; start'
for _ in $(seq 20); do
  sleep 2; [ "$(timeout 3 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && { echo ready; exit 0; }
done
die "not ready"
