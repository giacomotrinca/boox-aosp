#!/usr/bin/env bash
# Boots the installed image ONCE (the next reboot returns to the stock system) and records logcat and dmesg
# on the PC from the first moment, for ten minutes or until the cable goes.
# Usage: dsu-boot.sh <log folder>
D=${1:?usage: dsu-boot.sh <log folder>}; mkdir -p "$D"
adb shell am start-service -n com.android.dynsystem/.DynamicSystemInstallationService \
  -a com.android.dynsystem.ACTION_REBOOT_TO_DYN_SYSTEM
echo "$(date +%T) rebooting" | tee "$D/events.txt"; sleep 12
end=$((SECONDS+600)); n=0
while [ $SECONDS -lt $end ]; do
  if [ "$(timeout 3 adb get-state 2>/dev/null)" = device ]; then
    f=$(timeout 3 adb shell getprop ro.build.flavor | tr -d '\r'); n=$((n+1))
    echo "$(date +%T) adb: $f boot=$(timeout 3 adb shell getprop sys.boot_completed | tr -d '\r')" | tee -a "$D/events.txt"
    case "$f" in
      aosp*) ;;
      "") sleep 1; continue;;
      *) [ $SECONDS -lt 60 ] && { sleep 1; continue; }; echo "back to the stock system" | tee -a "$D/events.txt"; exit 0;;
    esac
    left=$((end-SECONDS)); [ $left -gt 5 ] || break
    timeout $left adb shell 'dmesg -w' > "$D/dmesg-$n.txt" 2>&1 &
    timeout $left adb logcat -b all > "$D/logcat-$n.txt" 2>&1; wait
    echo "$(date +%T) disconnected" | tee -a "$D/events.txt"
  fi
  sleep 1
done
