#!/usr/bin/env bash
# Tries the built SystemUI and resource overlays on the running build, until the next reboot;
# if SystemUI crashes the previous one is put back.
# Restarts the Android UI. Usage: hot-ui.sh
set -eu
. "$(dirname "$0")/common.sh"
running_aosp
S=$PRODUCT_OUT/system
D=/data/local/tmp/ui.$(date +%s)
adb shell "mkdir -p $D/overlay"
adb push "$S/system_ext/priv-app/SystemUI" "$D/" >/dev/null
adb push "$S/product/overlay/." "$D/overlay/" >/dev/null
adb shell "chown -R root:root $D; find $D -type d -exec chmod 755 {} +; find $D -type f -exec chmod 644 {} +
  chcon -R u:object_r:system_file:s0 $D/SystemUI; chcon -R \$(ls -dZ /system/product/overlay | cut -d' ' -f1) $D/overlay
  nsenter -t 1 -m -- mount --bind $D/SystemUI /system/system_ext/priv-app/SystemUI
  nsenter -t 1 -m -- mount --bind $D/overlay /system/product/overlay"
# As in hot-lib.sh: without the composer a phantom display stays.
adb shell 'setprop sys.boot_completed 0; stop; sleep 1; setprop ctl.restart vendor.qti.hardware.display.composer; sleep 3; start'
for _ in $(seq 25); do
  sleep 2; [ "$(timeout 3 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
done
# A SystemUI that crashes leaves the tablet unusable: back to the previous one at once.
A=$(adb shell pidof com.android.systemui || true); sleep 6; B=$(adb shell pidof com.android.systemui || true)
if [ -z "$A" ] || [ "$A" != "$B" ]; then
  adb shell 'nsenter -t 1 -m -- umount -l /system/system_ext/priv-app/SystemUI
    nsenter -t 1 -m -- umount -l /system/product/overlay; am force-stop com.android.systemui
    kill $(pidof com.android.systemui) 2>/dev/null; true'
  adb logcat -b crash -d | grep -E 'Caused by|FATAL|at com.android.systemui' | tail -8 >&2
  die "SystemUI crashes: previous one restored"
fi
echo ready
