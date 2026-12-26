#!/usr/bin/env bash
# Installs the copied image in the temporary DSU space, replacing a previous trial AND ITS DATA.
# Does NOT reboot. Usage: dsu-install.sh <SIZE printed by dsu-prepare.sh>
set -u
. "$(dirname "$0")/common.sh"
SIZE=${1:?usage: dsu-install.sh SIZE}
running_stock || exit 1
S=com.android.dynsystem/.DynamicSystemInstallationService
if adb shell gsi_tool status | grep installed >/dev/null; then
  adb shell am start-service -n $S -a com.android.dynsystem.ACTION_DISCARD_INSTALL >/dev/null
  for _ in $(seq 15); do sleep 1; adb shell gsi_tool status | grep normal >/dev/null && break; done
  adb shell gsi_tool status | grep normal >/dev/null || die "could not remove the previous trial"
  echo "previous trial removed"
fi
adb logcat -c
adb shell "am start-activity -n com.android.dynsystem/com.android.dynsystem.VerificationActivity \
  -a android.os.image.action.START_INSTALL -d file:///storage/emulated/0/Download/system.raw.gz \
  --el KEY_SYSTEM_SIZE $SIZE --el KEY_USERDATA_SIZE ${USERDATA_SIZE:-8589934592}" >/dev/null
for _ in $(seq 80); do
  sleep 3; L=$(adb logcat -d -s DynSystemInstallationService InstallationAsyncTask VerificationActivity)
  case "$L" in
    *INSTALL_COMPLETED*) echo ready; exit 0;;
    *aborted*|*xception*|*CANCELLED*) echo "$L" | tail -15; exit 1;;
  esac
done
die "timed out"
